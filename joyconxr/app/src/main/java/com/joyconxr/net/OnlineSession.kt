package com.joyconxr.net

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Configuração do avatar/sala, guardada em SharedPreferences pelo MainActivity. */
class OnlineConfig {
    @Volatile var room = ""
    @Volatile var name = "Jogador"
    @Volatile var colorIdx = 0
    @Volatile var shape = 0
    @Volatile var passthrough = true
    /** true = mundo virtual compartilhado (andar com o analógico); false = realidade mista. */
    @Volatile var world = false

    companion object {
        val COLORS = intArrayOf(0xFF38BDF8.toInt(), 0xFFF472B6.toInt(), 0xFF4ADE80.toInt(),
            0xFFFACC15.toInt(), 0xFFA78BFA.toInt(), 0xFFFB923C.toInt())
        val SHAPES = arrayOf("Robô", "Gato", "Alien")
    }
}

/** Estado recebido de um jogador remoto, já no referencial DELE (origem = cabeça no CENTRO). */
class RemotePeer(val id: String) {
    @Volatile var name = "?"
    @Volatile var color = 0xFFFFFFFF.toInt()
    @Volatile var shape = 0
    @Volatile var legs: FloatArray? = null
    @Volatile var leftValid = false
    @Volatile var rightValid = false
    @Volatile var wx = 0f
    @Volatile var wz = 0f
    @Volatile var wyaw = 0f
    @Volatile var world = false
    val head = FloatArray(16)
    val left = FloatArray(16)
    val right = FloatArray(16)
    @Volatile var lastSeen = 0L
    @Volatile var seq = 0
}

/**
 * Sessão online: troca poses entre jogadores que digitaram o mesmo código de sala.
 * Transporte: broker MQTT público (porta 1883). O conteúdo vai cifrado com AES-GCM, chave derivada do código.
 * Os brokers públicos veem apenas o tópico (hash do código) e o tamanho dos pacotes.
 */
class OnlineSession {
    enum class State { IDLE, CONNECTING, ONLINE, ERROR }

    @Volatile var state = State.IDLE; private set
    @Volatile var status = "Desconectado"; private set
    val peers = ConcurrentHashMap<String, RemotePeer>()
    val myId: String = ByteArray(4).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private val hosts = listOf("broker.hivemq.com" to 1883, "test.mosquitto.org" to 1883, "broker.emqx.io" to 1883)
    private val sendExec = Executors.newSingleThreadExecutor { r -> Thread(r, "online-send").apply { isDaemon = true } }
    @Volatile private var client: MqttLite? = null
    @Volatile private var running = false
    @Volatile private var generation = 0
    private var key: SecretKeySpec? = null
    private var topicBase = ""
    @Volatile private var lastSendNs = 0L
    @Volatile private var sending = false
    private val rng = SecureRandom()
    private val CHUNK = 2048

    // posição do jogador no mundo virtual (preenchida pelo renderer)
    @Volatile var rigX = 0f
    @Volatile var rigZ = 0f
    @Volatile var rigYaw = 0f
    @Volatile var worldMode = false
    /** pernas do rastreio de corpo (12 floats) ou null */
    @Volatile var legs: FloatArray? = null

    // ---- mapa compartilhado com a sala (só vale enquanto o dono do mapa está na sala)
    /** Mapa que EU estou compartilhando (bytes de MapData.encode) ou null. */
    @Volatile private var sharedMap: ByteArray? = null
    @Volatile private var sharedSeq = 0
    private var lastAnnounceMs = 0L
    private var lastServeMs = 0L
    /** Chamado (em thread de rede) quando chegou um mapa completo do dono da sala. */
    @Volatile var onMapReceived: ((ByteArray) -> Unit)? = null
    /** Chamado quando o dono tirou o mapa, saiu da sala ou parou de responder. */
    @Volatile var onMapCleared: (() -> Unit)? = null
    private var rxOwner: String? = null
    private var rxOwnerSeenMs = 0L
    private var rxSeq = 0
    private var rxChunks: Array<ByteArray?>? = null
    private var rxDoneSeq = 0
    private var rxLastRequestMs = 0L

    fun shareMap(blob: ByteArray) {
        synchronized(this) { sharedMap = blob; sharedSeq = rng.nextInt(Int.MAX_VALUE - 1) + 1; lastAnnounceMs = 0L }
        // se eu virei dono, largo qualquer mapa que estava recebendo
        synchronized(this) { rxOwner = null; rxChunks = null }
        announceNow()
    }

    fun unshareMap() {
        val had = synchronized(this) { val h = sharedMap != null; sharedMap = null; h }
        if (had) repeat(3) { sendMapMsg(byteArrayOf(3, 4)) }
    }

    val isSharingMap get() = sharedMap != null

    private fun announceNow() {
        val blob = sharedMap ?: return
        if (state != State.ONLINE) return
        val bo = ByteArrayOutputStream(); val d = DataOutputStream(bo)
        d.writeByte(3); d.writeByte(1); d.writeInt(sharedSeq); d.writeInt(blob.size)
        d.writeShort((blob.size + CHUNK - 1) / CHUNK)
        sendMapMsg(bo.toByteArray())
    }

    private fun sendMapMsg(plain: ByteArray) {
        val c = client ?: return
        if (state != State.ONLINE) return
        sendExec.execute {
            try { c.publish("$topicBase/m$myId", encrypt(plain)) } catch (_: Exception) {}
        }
    }

    private fun handleMapMsg(sender: String, plain: ByteArray) {
        val d = DataInputStream(ByteArrayInputStream(plain))
        d.readUnsignedByte()
        val kind = d.readUnsignedByte()
        val now = System.currentTimeMillis()
        when (kind) {
            1 -> {                                           // anúncio do dono
                if (sharedMap != null) return
                val seq = d.readInt(); val size = d.readInt(); val n = d.readUnsignedShort()
                if (size <= 0 || size > 64 * 1024 || n <= 0 || n > 40 || n != (size + CHUNK - 1) / CHUNK) return
                var request = false
                synchronized(this) {
                    if (rxOwner != null && rxOwner != sender && now - rxOwnerSeenMs < 12000) return
                    rxOwner = sender; rxOwnerSeenMs = now
                    if (seq == rxDoneSeq) return
                    if (seq != rxSeq || rxChunks == null) { rxSeq = seq; rxChunks = arrayOfNulls(n) }
                    if (now - rxLastRequestMs > 2000) { rxLastRequestMs = now; request = true }
                }
                if (request) {
                    val bo = ByteArrayOutputStream(); val o = DataOutputStream(bo)
                    o.writeByte(3); o.writeByte(2); o.writeInt(seq)
                    sendMapMsg(bo.toByteArray())
                }
            }
            2 -> {                                           // pedido de um colega: só o dono responde
                val seq = d.readInt()
                val blob = sharedMap ?: return
                if (seq != sharedSeq || now - lastServeMs < 1500) return
                lastServeMs = now
                val n = (blob.size + CHUNK - 1) / CHUNK
                for (i in 0 until n) {
                    val len = minOf(CHUNK, blob.size - i * CHUNK)
                    val bo = ByteArrayOutputStream(); val o = DataOutputStream(bo)
                    o.writeByte(3); o.writeByte(3); o.writeInt(seq); o.writeShort(i); o.writeShort(n); o.writeShort(len)
                    o.write(blob, i * CHUNK, len)
                    sendMapMsg(bo.toByteArray())
                }
            }
            3 -> {                                           // pedaço
                val seq = d.readInt(); val idx = d.readUnsignedShort(); val n = d.readUnsignedShort(); val len = d.readUnsignedShort()
                if (len > CHUNK || idx >= n || d.available() < len) return
                val part = ByteArray(len); d.readFully(part)
                var whole: ByteArray? = null
                synchronized(this) {
                    if (sharedMap != null || sender != rxOwner || seq != rxSeq) return
                    val arr = rxChunks ?: return
                    if (arr.size != n) return
                    arr[idx] = part
                    if (arr.all { it != null }) {
                        val bo = ByteArrayOutputStream()
                        for (a in arr) bo.write(a!!)
                        whole = bo.toByteArray(); rxDoneSeq = seq; rxChunks = null
                    }
                }
                whole?.let { onMapReceived?.invoke(it) }
            }
            4 -> {                                           // dono tirou o mapa
                val was = synchronized(this) { val w = rxOwner == sender; if (w) { rxOwner = null; rxChunks = null; rxDoneSeq = 0 }; w }
                if (was) onMapCleared?.invoke()
            }
        }
    }

    // dados do avatar local (lidos ao publicar)
    @Volatile var cfg: OnlineConfig = OnlineConfig()

    fun start(config: OnlineConfig) {
        stop()
        cfg = config
        val room = config.room
        key = SecretKeySpec(sha("dayly-key|$room"), "AES")
        topicBase = "dayly/v1/" + hex(sha("dayly-topic|$room")).take(20)
        running = true
        val gen = ++generation
        state = State.CONNECTING; status = "Conectando…"
        Thread({ connectLoop(gen) }, "online-connect").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        generation++
        if (sharedMap != null) try { client?.publish("$topicBase/m$myId", encrypt(byteArrayOf(3, 4))) } catch (_: Exception) {}
        synchronized(this) { rxOwner = null; rxChunks = null; rxDoneSeq = 0 }
        client?.close(); client = null
        peers.clear()
        state = State.IDLE; status = "Desconectado"
    }

    private fun connectLoop(gen: Int) {
        var i = 0
        while (running && gen == generation) {
            val (host, port) = hosts[i % hosts.size]
            i++
            val closedSignal = Object()
            var dropped = false
            try {
                state = State.CONNECTING; status = "Conectando a $host…"
                val c = MqttLite(host, port, "dayly-$myId-${rng.nextInt(9999)}", { t, p -> onMsg(t, p) }) { why ->
                    synchronized(closedSignal) { dropped = true; closedSignal.notifyAll() }
                    if (running && gen == generation) { state = State.ERROR; status = "Caiu: $why. Reconectando…" }
                }
                c.connect()
                c.subscribe("$topicBase/+")
                if (gen != generation) { c.close(); return }
                client = c
                state = State.ONLINE; status = "Online via $host"
                synchronized(closedSignal) { while (!dropped && running && gen == generation) closedSignal.wait(1000) }
                c.close()
            } catch (e: Exception) {
                state = State.ERROR; status = "Falha em $host: ${e.message ?: e.javaClass.simpleName}"
            }
            if (running && gen == generation) try { Thread.sleep(2500) } catch (_: InterruptedException) { return }
        }
    }

    /** Publica a pose local (~15 Hz). Chamável da thread GL; a rede roda em outra thread. */
    fun publish(head: FloatArray, left: FloatArray, lv: Boolean, right: FloatArray, rv: Boolean) {
        val c = client ?: return
        if (state != State.ONLINE) return
        val now = System.nanoTime()
        if (now - lastSendNs < 66_000_000L || sending) return
        lastSendNs = now
        sending = true
        val h = head.copyOf(); val l = left.copyOf(); val r = right.copyOf()
        val conf = cfg
        val rx = rigX; val rz = rigZ; val ry = rigYaw; val wm = worldMode
        val lg = legs?.copyOf()
        sendExec.execute {
            try {
                val bo = ByteArrayOutputStream()
                val d = DataOutputStream(bo)
                d.writeByte(2)
                d.writeUTF(conf.name.take(20))
                d.writeInt(OnlineConfig.COLORS[conf.colorIdx.coerceIn(0, OnlineConfig.COLORS.lastIndex)])
                d.writeByte(conf.shape)
                d.writeByte((if (lv) 1 else 0) or (if (rv) 2 else 0))
                for (m in arrayOf(h, l, r)) for (f in m) d.writeFloat(f)
                d.writeFloat(rx); d.writeFloat(rz); d.writeFloat(ry); d.writeByte(if (wm) 1 else 0)
                // opcional (clientes antigos ignoram o restante): pernas do rastreio de corpo
                if (lg != null && lg.size == 12) { d.writeByte(1); for (x in lg) d.writeFloat(x) } else d.writeByte(0)
                c.publish("$topicBase/$myId", encrypt(bo.toByteArray()))
            } catch (_: Exception) {
            } finally { sending = false }
        }
    }

    private fun onMsg(topic: String, payload: ByteArray) {
        val id = topic.substringAfterLast('/')
        if (id == myId || id == "m$myId" || !topic.startsWith(topicBase)) return
        val plain = try { decrypt(payload) } catch (_: Exception) { return }   // sala errada ou lixo
        if (id.startsWith("m")) {                                            // mensagens de mapa (versão 3)
            if (plain.size >= 2 && plain[0].toInt() == 3) try { handleMapMsg(id.substring(1), plain) } catch (_: Exception) {}
            return
        }
        try {
            val d = DataInputStream(ByteArrayInputStream(plain))
            val ver = d.readUnsignedByte()
            if (ver != 1 && ver != 2) return
            val p = peers.getOrPut(id) { RemotePeer(id) }
            p.name = d.readUTF()
            p.color = d.readInt()
            p.shape = d.readUnsignedByte()
            val fl = d.readUnsignedByte()
            val tmp = FloatArray(48) { d.readFloat() }
            for (v in tmp) if (v.isNaN() || v.isInfinite()) return
            if (ver == 2) {
                val x = d.readFloat(); val z = d.readFloat(); val yw = d.readFloat(); val wf = d.readUnsignedByte()
                if (x.isNaN() || z.isNaN() || yw.isNaN() || kotlin.math.abs(x) > 1000f || kotlin.math.abs(z) > 1000f) return
                p.wx = x; p.wz = z; p.wyaw = yw; p.world = wf == 1
                if (d.available() >= 1) {
                    if (d.readUnsignedByte() == 1 && d.available() >= 48) {
                        val a = FloatArray(12) { d.readFloat() }
                        p.legs = if (a.any { it.isNaN() || it.isInfinite() || Math.abs(it) > 1.01f }) null else a
                    } else p.legs = null
                }
            }
            System.arraycopy(tmp, 0, p.head, 0, 16)
            System.arraycopy(tmp, 16, p.left, 0, 16)
            System.arraycopy(tmp, 32, p.right, 0, 16)
            p.leftValid = fl and 1 != 0
            p.rightValid = fl and 2 != 0
            p.lastSeen = System.currentTimeMillis()
            p.seq++
        } catch (_: Exception) {}
    }

    /** Remove quem ficou 3 s sem mandar nada. Chamar de vez em quando. */
    fun expire() {
        val now = System.currentTimeMillis()
        for ((id, p) in peers) if (now - p.lastSeen > 3000) peers.remove(id)
        // dono do mapa: repete o anúncio a cada 3 s (quem entra depois recebe o mapa)
        if (sharedMap != null && now - lastAnnounceMs > 3000) { lastAnnounceMs = now; announceNow() }
        // quem recebeu: se o dono sumiu por 12 s, volta ao lobby
        val gone = synchronized(this) {
            val g = rxOwner != null && now - rxOwnerSeenMs > 12000
            if (g) { rxOwner = null; rxChunks = null; rxDoneSeq = 0 }
            g
        }
        if (gone) onMapCleared?.invoke()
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
}
