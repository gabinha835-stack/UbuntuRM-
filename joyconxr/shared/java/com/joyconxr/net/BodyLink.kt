package com.joyconxr.net

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pose do corpo inteiro (33 pontos do MediaPipe Pose), já no espaço do avatar do Dayly:
 * metros, origem no centro dos quadris, X para a direita DA PESSOA, Y para cima, frente = -Z.
 */
class BodyFrame {
    val p = FloatArray(33 * 3)
    val vis = FloatArray(33)
    @Volatile var timeMs = 0L

    companion object {
        const val N = 33
        // índices do MediaPipe Pose
        const val L_SHOULDER = 11; const val R_SHOULDER = 12
        const val L_ELBOW = 13; const val R_ELBOW = 14
        const val L_WRIST = 15; const val R_WRIST = 16
        const val L_HIP = 23; const val R_HIP = 24
        const val L_KNEE = 25; const val R_KNEE = 26
        const val L_ANKLE = 27; const val R_ANKLE = 28
        const val L_FOOT = 31; const val R_FOOT = 32
    }
}

/**
 * Canal entre o Dayly Body (câmera do celular 2, remetente) e o Dayly (celular 1, receptor).
 * Mesmo esquema do modo online: broker MQTT público, tópico = hash do código, conteúdo AES-GCM com chave do código.
 * Os brokers veem apenas o tópico (hash) e o tamanho dos pacotes. Latência típica: dezenas de ms a ~150 ms.
 */
class BodyLink(private val sender: Boolean) {
    enum class State { IDLE, CONNECTING, ONLINE, ERROR }

    @Volatile var state = State.IDLE; private set
    @Volatile var status = "Desconectado"; private set
    @Volatile var onFrame: ((BodyFrame) -> Unit)? = null

    private val hosts = listOf("broker.hivemq.com" to 1883, "test.mosquitto.org" to 1883, "broker.emqx.io" to 1883)
    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "body-send").apply { isDaemon = true } }
    private val rng = SecureRandom()
    private val myId = ByteArray(4).also { rng.nextBytes(it) }.joinToString("") { "%02x".format(it) }
    @Volatile private var client: MqttLite? = null
    @Volatile private var running = false
    @Volatile private var generation = 0
    private var key: SecretKeySpec? = null
    private var topic = ""
    @Volatile private var sending = false
    @Volatile var framesIn = 0; private set
    @Volatile var lastFrameMs = 0L; private set

    fun start(code: String) {
        stop()
        val c = code.trim().uppercase()
        key = SecretKeySpec(sha("dayly-body-key|$c"), "AES")
        topic = "dayly/v1/body/" + hex(sha("dayly-body-topic|$c")).take(20)
        running = true
        val gen = ++generation
        state = State.CONNECTING; status = "Conectando…"
        Thread({ loop(gen) }, "body-connect").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false; generation++
        client?.close(); client = null
        state = State.IDLE; status = "Desconectado"
    }

    private fun loop(gen: Int) {
        var i = 0
        while (running && gen == generation) {
            val (host, port) = hosts[i % hosts.size]; i++
            val sig = Object(); var dropped = false
            try {
                state = State.CONNECTING; status = "Conectando a $host…"
                val c = MqttLite(host, port, "daylybody-$myId-${rng.nextInt(9999)}", { _, pl -> if (!sender) onMsg(pl) }) { why ->
                    synchronized(sig) { dropped = true; sig.notifyAll() }
                    if (running && gen == generation) { state = State.ERROR; status = "Caiu: $why. Reconectando…" }
                }
                c.connect()
                if (!sender) c.subscribe(topic)
                if (gen != generation) { c.close(); return }
                client = c
                state = State.ONLINE; status = "Online via $host"
                synchronized(sig) { while (!dropped && running && gen == generation) sig.wait(1000) }
                c.close()
            } catch (e: Exception) {
                state = State.ERROR; status = "Falha em $host: ${e.message ?: e.javaClass.simpleName}"
            }
            if (running && gen == generation) try { Thread.sleep(2500) } catch (_: InterruptedException) { return }
        }
    }

    /** Remetente: envia um quadro (descarta se o anterior ainda está saindo). */
    fun send(f: BodyFrame) {
        val c = client ?: return
        if (state != State.ONLINE || sending) return
        sending = true
        val snapshot = BodyFrame().also { System.arraycopy(f.p, 0, it.p, 0, f.p.size); System.arraycopy(f.vis, 0, it.vis, 0, f.vis.size) }
        exec.execute {
            try {
                val bo = ByteArrayOutputStream(); val d = DataOutputStream(bo)
                d.writeByte(1); d.writeLong(System.currentTimeMillis())
                for (k in 0 until BodyFrame.N) {
                    d.writeShort((snapshot.p[k * 3] * 1000f).toInt().coerceIn(-32000, 32000))
                    d.writeShort((snapshot.p[k * 3 + 1] * 1000f).toInt().coerceIn(-32000, 32000))
                    d.writeShort((snapshot.p[k * 3 + 2] * 1000f).toInt().coerceIn(-32000, 32000))
                    d.writeByte((snapshot.vis[k].coerceIn(0f, 1f) * 255f).toInt())
                }
                c.publish(topic, encrypt(bo.toByteArray()))
            } catch (_: Exception) {
            } finally { sending = false }
        }
    }

    private fun onMsg(payload: ByteArray) {
        val plain = try { decrypt(payload) } catch (_: Exception) { return }
        try {
            val d = DataInputStream(ByteArrayInputStream(plain))
            if (d.readUnsignedByte() != 1) return
            val t = d.readLong()
            val f = BodyFrame()
            for (k in 0 until BodyFrame.N) {
                f.p[k * 3] = d.readShort() / 1000f; f.p[k * 3 + 1] = d.readShort() / 1000f; f.p[k * 3 + 2] = d.readShort() / 1000f
                f.vis[k] = d.readUnsignedByte() / 255f
            }
            f.timeMs = t
            framesIn++; lastFrameMs = System.currentTimeMillis()
            onFrame?.invoke(f)
        } catch (_: Exception) {}
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        return iv + c.doFinal(plain)
    }
    private fun decrypt(data: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, 12))
        return c.doFinal(data, 12, data.size - 12)
    }
    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    companion object {
        private const val ALPHA = "ABCDEFGHJKMNPQRSTVWXYZ23456789"
        fun newCode(): String { val r = SecureRandom(); return (1..8).map { ALPHA[r.nextInt(ALPHA.length)] }.joinToString("") }
    }
}
