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
class BodyLink(private val sender: Boolean, private val ctx: android.content.Context? = null) {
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
    // ---- caminho direto pela rede local (UDP broadcast): sem internet no meio, atraso de poucos ms
    private val udpExec = Executors.newSingleThreadExecutor { r -> Thread(r, "body-udp").apply { isDaemon = true } }
    @Volatile private var udpOut: java.net.DatagramSocket? = null
    @Volatile private var udpIn: java.net.DatagramSocket? = null
    private var udpTargets: List<java.net.InetAddress> = emptyList()
    @Volatile private var lastUdpMs = 0L
    @Volatile private var lastTs = 0L
    private var mcLock: android.net.wifi.WifiManager.MulticastLock? = null
    /** Os quadros estão chegando pela rede local agora? */
    fun lanActive() = System.currentTimeMillis() - lastUdpMs < 1500

    fun start(code: String) {
        stop()
        val c = code.trim().uppercase()
        key = SecretKeySpec(sha("dayly-body-key|$c"), "AES")
        topic = "dayly/v1/body/" + hex(sha("dayly-body-topic|$c")).take(20)
        running = true
        lastTs = 0L
        val gen = ++generation
        startUdp(gen)
        state = State.CONNECTING; status = "Conectando…"
        Thread({ loop(gen) }, "body-connect").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false; generation++
        client?.close(); client = null
        try { udpOut?.close() } catch (_: Exception) {}; udpOut = null
        try { udpIn?.close() } catch (_: Exception) {}; udpIn = null
        try { mcLock?.release() } catch (_: Exception) {}; mcLock = null
        state = State.IDLE; status = "Desconectado"
    }

    private fun startUdp(gen: Int) {
        try {
            if (sender) {
                val so = java.net.DatagramSocket().apply { broadcast = true }
                val t = ArrayList<java.net.InetAddress>()
                try { t += java.net.InetAddress.getByName("255.255.255.255") } catch (_: Exception) {}
                try {
                    for (ni in java.net.NetworkInterface.getNetworkInterfaces()) {
                        if (!ni.isUp || ni.isLoopback) continue
                        for (ia in ni.interfaceAddresses) ia.broadcast?.let { b -> if (b !in t) t += b }
                    }
                } catch (_: Exception) {}
                udpTargets = t; udpOut = so
            } else {
                try {
                    val wm = ctx?.applicationContext?.getSystemService(android.content.Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                    mcLock = wm?.createMulticastLock("dayly-body")?.apply { setReferenceCounted(false); acquire() }
                } catch (_: Throwable) {}
                val so = java.net.DatagramSocket(null).apply { reuseAddress = true; bind(java.net.InetSocketAddress(UDP_PORT)); soTimeout = 1000 }
                udpIn = so
                Thread({
                    val buf = ByteArray(2048)
                    while (running && gen == generation) {
                        try {
                            val pk = java.net.DatagramPacket(buf, buf.size)
                            so.receive(pk)
                            if (onMsg(buf.copyOf(pk.length))) lastUdpMs = System.currentTimeMillis()
                        } catch (_: java.net.SocketTimeoutException) {
                        } catch (_: Exception) { if (!(running && gen == generation)) return@Thread }
                    }
                }, "body-udp-in").apply { isDaemon = true; start() }
            }
        } catch (_: Throwable) {}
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

    /** Remetente: envia um quadro pela rede local (UDP) e, em paralelo, pelo broker (descarta se o anterior ainda está saindo). */
    fun send(f: BodyFrame) {
        if (!running) return
        val payload = try {
            val bo = ByteArrayOutputStream(); val d = DataOutputStream(bo)
            d.writeByte(1); d.writeLong(System.currentTimeMillis())
            for (k in 0 until BodyFrame.N) {
                d.writeShort((f.p[k * 3] * 1000f).toInt().coerceIn(-32000, 32000))
                d.writeShort((f.p[k * 3 + 1] * 1000f).toInt().coerceIn(-32000, 32000))
                d.writeShort((f.p[k * 3 + 2] * 1000f).toInt().coerceIn(-32000, 32000))
                d.writeByte((f.vis[k].coerceIn(0f, 1f) * 255f).toInt())
            }
            encrypt(bo.toByteArray())
        } catch (_: Exception) { return }
        val u = udpOut
        if (u != null) {
            val targets = udpTargets
            udpExec.execute { for (a in targets) try { u.send(java.net.DatagramPacket(payload, payload.size, a, UDP_PORT)) } catch (_: Exception) {} }
        }
        val c = client
        if (c != null && state == State.ONLINE && !sending) {
            sending = true
            exec.execute { try { c.publish(topic, payload) } catch (_: Exception) {} finally { sending = false } }
        }
    }

    /** Devolve true se o quadro era novo e foi entregue (descarta cópias e quadros atrasados que chegam depois). */
    private fun onMsg(payload: ByteArray): Boolean {
        val plain = try { decrypt(payload) } catch (_: Exception) { return false }
        try {
            val d = DataInputStream(ByteArrayInputStream(plain))
            if (d.readUnsignedByte() != 1) return false
            val t = d.readLong()
            val f = BodyFrame()
            for (k in 0 until BodyFrame.N) {
                f.p[k * 3] = d.readShort() / 1000f; f.p[k * 3 + 1] = d.readShort() / 1000f; f.p[k * 3 + 2] = d.readShort() / 1000f
                f.vis[k] = d.readUnsignedByte() / 255f
            }
            f.timeMs = t
            synchronized(this) {
                if (t <= lastTs && lastTs - t < 5000) return false     // mais velho (ou repetido) que o último entregue
                lastTs = t
            }
            framesIn++; lastFrameMs = System.currentTimeMillis()
            onFrame?.invoke(f)
            return true
        } catch (_: Exception) {}
        return false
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
        const val UDP_PORT = 47811
        private const val ALPHA = "ABCDEFGHJKMNPQRSTVWXYZ23456789"
        fun newCode(): String { val r = SecureRandom(); return (1..8).map { ALPHA[r.nextInt(ALPHA.length)] }.joinToString("") }
    }
}
