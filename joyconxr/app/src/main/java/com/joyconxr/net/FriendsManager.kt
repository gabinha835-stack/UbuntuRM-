package com.joyconxr.net

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

enum class PresenceStatus(val label: String, val color: Int) {
    ONLINE("Online", 0xFF22C55E.toInt()),
    AWAY("Ausente", 0xFFFACC15.toInt()),
    SLEEPING("Dormindo", 0xFF818CF8.toInt()),
    BUSY("Não perturbe", 0xFFEF4444.toInt()),
    INVISIBLE("Invisível", 0xFF94A3B8.toInt()),
    OFFLINE("Offline", 0xFF64748B.toInt())
}

class Friend(val id: String, val key: String, var name: String, var state: Int) {
    var status = PresenceStatus.OFFLINE
    var activity = ""
    var lastSeen = 0L          // relógio do amigo, do último sinal recebido
    var wasOnline = false

    val code get() = FriendsManager.format(id + key)

    /** Online de verdade = sinal recente e status diferente de offline/invisível. */
    fun effective(now: Long = System.currentTimeMillis()): PresenceStatus =
        if (state != STATE_FRIEND || lastSeen == 0L || now - lastSeen > 45_000L || status == PresenceStatus.INVISIBLE) PresenceStatus.OFFLINE
        else status

    companion object {
        const val STATE_OUT = 0     // eu mandei o pedido, esperando aceitar
        const val STATE_IN = 1      // pedido recebido, esperando eu aceitar
        const val STATE_FRIEND = 2
    }
}

/**
 * Amizades sem servidor próprio. Cada pessoa tem um código de amigo (id + chave). Quem tem o código
 * pode mandar um pedido; a presença (status) só é publicada para quem foi ACEITO, cifrada com uma
 * chave por par. Transporte: o mesmo tipo de broker MQTT público do modo online.
 * Limite honesto: sem servidor central não há como impedir que alguém que conheça o seu código
 * mande pedidos; você pode recusar.
 */
class FriendsManager(
    private val prefs: SharedPreferences,
    private val nameProvider: () -> String,
    private val activityProvider: () -> String
) {
    val friends = CopyOnWriteArrayList<Friend>()
    @Volatile var myId = ""; private set
    @Volatile var myKey = ""; private set
    @Volatile var myStatus = PresenceStatus.ONLINE
    @Volatile var connected = false; private set
    @Volatile var onEvent: ((String) -> Unit)? = null

    private val hosts = listOf("broker.hivemq.com" to 1883, "test.mosquitto.org" to 1883, "broker.emqx.io" to 1883)
    private val rng = SecureRandom()
    @Volatile private var client: MqttLite? = null
    @Volatile private var running = false
    @Volatile private var gen = 0

    val myCode get() = format(myId + myKey)

    init { load() }

    // ------------------------------------------------------------ persistência

    private fun load() {
        val raw = prefs.getString("friendsJson", null)
        try {
            val j = if (raw != null) JSONObject(raw) else JSONObject()
            myId = j.optString("id").ifEmpty { randomCode(10) }
            myKey = j.optString("key").ifEmpty { randomCode(10) }
            myStatus = try { PresenceStatus.valueOf(j.optString("status", "ONLINE")) } catch (_: Exception) { PresenceStatus.ONLINE }
            if (myStatus == PresenceStatus.OFFLINE) myStatus = PresenceStatus.ONLINE
            val a = j.optJSONArray("friends") ?: JSONArray()
            for (i in 0 until a.length()) {
                val f = a.getJSONObject(i)
                friends += Friend(f.getString("id"), f.getString("key"), f.optString("name", "?"), f.optInt("state", 0))
                    .also { it.lastSeen = f.optLong("seen", 0L) }
            }
        } catch (_: Exception) {
            myId = randomCode(10); myKey = randomCode(10)
        }
        save()
    }

    @Synchronized private fun save() {
        val j = JSONObject().put("id", myId).put("key", myKey).put("status", myStatus.name)
        val a = JSONArray()
        for (f in friends) a.put(JSONObject().put("id", f.id).put("key", f.key).put("name", f.name)
            .put("state", f.state).put("seen", f.lastSeen))
        j.put("friends", a)
        prefs.edit().putString("friendsJson", j.toString()).apply()
    }

    // ------------------------------------------------------------ ações do usuário

    fun setStatus(s: PresenceStatus) { myStatus = s; save(); beat() }

    /** Devolve mensagem de erro, ou null se o pedido foi enviado. */
    fun addByCode(text: String): String? {
        val c = normalize(text) ?: return "Código inválido: são 20 letras/números."
        val id = c.substring(0, 10); val key = c.substring(10)
        if (id == myId) return "Esse é o seu próprio código."
        val ex = friends.find { it.id == id }
        if (ex != null) {
            if (ex.state == Friend.STATE_IN) { accept(ex); return null }
            return if (ex.state == Friend.STATE_FRIEND) "Vocês já são amigos." else "Pedido já enviado."
        }
        val f = Friend(id, key, "Amigo ${id.take(4)}", Friend.STATE_OUT)
        friends += f; save()
        subscribeFriend(f)
        sendInbox(f, 1)
        beat()
        return null
    }

    fun accept(f: Friend) {
        if (f.state != Friend.STATE_IN) return
        f.state = Friend.STATE_FRIEND; save()
        subscribeFriend(f)
        clearInbox(f)
        beat()
    }

    fun decline(f: Friend) {
        friends.remove(f); save(); clearInbox(f)
    }

    /** Remove o amigo (ou cancela o pedido) e avisa o outro lado. */
    fun remove(f: Friend) {
        friends.remove(f); save()
        if (f.state != Friend.STATE_IN) sendInbox(f, 2)
        publishPresence(f, PresenceStatus.OFFLINE)
        clearInbox(f)
    }

    // ------------------------------------------------------------ ciclo de vida

    fun start() {
        if (running) return
        running = true
        val g = ++gen
        Thread({ loop(g) }, "friends-conn").apply { isDaemon = true; start() }
        Thread({
            while (running && g == gen) {
                try { Thread.sleep(15_000) } catch (_: InterruptedException) { return@Thread }
                if (running && g == gen) beat()
            }
        }, "friends-beat").apply { isDaemon = true; start() }
    }

    fun stop() {
        if (!running) return
        for (f in friends) if (f.state != Friend.STATE_IN) publishPresence(f, PresenceStatus.OFFLINE)
        running = false; gen++
        // dá um instante para a mensagem de "offline" sair
        Thread({ try { Thread.sleep(400) } catch (_: Exception) {}; client?.close(); client = null; connected = false }).start()
    }

    private fun loop(g: Int) {
        var i = 0
        while (running && g == gen) {
            val (host, port) = hosts[i++ % hosts.size]
            val sig = Object(); var dropped = false
            try {
                val c = MqttLite(host, port, "dayly-f-$myId-${rng.nextInt(9999)}", { t, p -> onMsg(t, p) }) {
                    synchronized(sig) { dropped = true; sig.notifyAll() }
                }
                c.connect()
                if (g != gen) { c.close(); return }
                client = c; connected = true
                c.subscribe("dayly/v1/i/${h(myId)}/+")
                for (f in friends) subscribeFriend(f)
                beat()
                synchronized(sig) { while (!dropped && running && g == gen) sig.wait(1000) }
                c.close()
            } catch (_: Exception) {
            }
            connected = false
            if (running && g == gen) try { Thread.sleep(3000) } catch (_: InterruptedException) { return }
        }
    }

    // ------------------------------------------------------------ rede

    private fun subscribeFriend(f: Friend) {
        try { client?.subscribe("dayly/v1/p/${h(f.id)}/${h(myId)}") } catch (_: Exception) {}
    }

    /** Publica minha presença para cada amigo aceito (e para quem eu convidei). */
    fun beat() {
        if (!running) return
        for (f in friends) if (f.state != Friend.STATE_IN) publishPresence(f, if (myStatus == PresenceStatus.INVISIBLE) PresenceStatus.OFFLINE else myStatus)
    }

    private fun publishPresence(f: Friend, s: PresenceStatus) {
        val c = client ?: return
        try {
            val bo = ByteArrayOutputStream(); val d = DataOutputStream(bo)
            d.writeByte(1); d.writeByte(s.ordinal)
            d.writeUTF(nameProvider().take(20)); d.writeUTF(if (s == PresenceStatus.OFFLINE) "" else activityProvider().take(30))
            d.writeLong(System.currentTimeMillis())
            c.publish("dayly/v1/p/${h(myId)}/${h(f.id)}", enc(bo.toByteArray(), aes("dayly-pres|$myKey|${f.id}")), retain = true)
        } catch (_: Exception) {}
    }

    private fun sendInbox(f: Friend, type: Int) {
        val c = client ?: return
        try {
            val bo = ByteArrayOutputStream(); val d = DataOutputStream(bo)
            d.writeByte(type); d.writeUTF(myId + myKey); d.writeUTF(nameProvider().take(20))
            c.publish("dayly/v1/i/${h(f.id)}/${h(myId)}", enc(bo.toByteArray(), aes("dayly-inbox|${f.key}")), retain = true)
        } catch (_: Exception) {}
    }

    private fun clearInbox(f: Friend) {
        try { client?.publish("dayly/v1/i/${h(myId)}/${h(f.id)}", ByteArray(0), retain = true) } catch (_: Exception) {}
    }

    private fun onMsg(topic: String, payload: ByteArray) {
        if (payload.isEmpty()) return
        val parts = topic.split('/')
        if (parts.size < 5) return
        if (parts[2] == "i") handleInbox(parts[4], payload) else if (parts[2] == "p") handlePresence(parts[3], payload)
    }

    private fun handleInbox(fromHash: String, payload: ByteArray) {
        val plain = try { dec(payload, aes("dayly-inbox|$myKey")) } catch (_: Exception) { return }
        try {
            val d = DataInputStream(ByteArrayInputStream(plain))
            val type = d.readUnsignedByte()
            val code = normalize(d.readUTF()) ?: return
            val name = d.readUTF()
            val id = code.substring(0, 10); val key = code.substring(10)
            if (h(id) != fromHash || id == myId) return
            val ex = friends.find { it.id == id }
            if (type == 1) {
                when {
                    ex == null -> {
                        friends += Friend(id, key, name, Friend.STATE_IN); save()
                        onEvent?.invoke("$name quer ser seu amigo (app Amigos)")
                    }
                    ex.state == Friend.STATE_OUT -> {   // nos adicionamos ao mesmo tempo: já vale
                        ex.name = name; ex.state = Friend.STATE_FRIEND; save(); subscribeFriend(ex); beat()
                        onEvent?.invoke("$name aceitou: vocês são amigos")
                    }
                    else -> ex.name = name
                }
            } else if (type == 2 && ex != null) {
                friends.remove(ex); save()
                onEvent?.invoke("${ex.name} removeu a amizade")
            }
        } catch (_: Exception) {}
    }

    private fun handlePresence(senderHash: String, payload: ByteArray) {
        val f = friends.find { h(it.id) == senderHash && it.state != Friend.STATE_IN } ?: return
        val plain = try { dec(payload, aes("dayly-pres|${f.key}|$myId")) } catch (_: Exception) { return }
        try {
            val d = DataInputStream(ByteArrayInputStream(plain))
            if (d.readUnsignedByte() != 1) return
            val st = PresenceStatus.values().getOrElse(d.readUnsignedByte()) { PresenceStatus.OFFLINE }
            val name = d.readUTF(); val act = d.readUTF(); val ts = d.readLong()
            if (ts > f.lastSeen) {
                f.status = st; f.activity = act; f.lastSeen = ts; f.name = name
            }
            if (f.state == Friend.STATE_OUT && System.currentTimeMillis() - ts < 60_000L && st != PresenceStatus.OFFLINE) {
                f.state = Friend.STATE_FRIEND; save()
                onEvent?.invoke("$name aceitou seu pedido")
            }
            val on = f.effective() != PresenceStatus.OFFLINE
            if (on && !f.wasOnline && System.currentTimeMillis() - ts < 20_000L) onEvent?.invoke("${f.name} ficou online")
            f.wasOnline = on
        } catch (_: Exception) {}
    }

    // ------------------------------------------------------------ util

    private fun aes(secret: String) = SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()), "AES")

    private fun enc(plain: ByteArray, k: SecretKeySpec): ByteArray {
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv))
        return iv + c.doFinal(plain)
    }

    private fun dec(data: ByteArray, k: SecretKeySpec): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, data, 0, 12))
        return c.doFinal(data, 12, data.size - 12)
    }

    private fun h(s: String) = MessageDigest.getInstance("SHA-256").digest(("dayly-id|$s").toByteArray())
        .joinToString("") { "%02x".format(it) }.take(20)

    private fun randomCode(n: Int) = String(CharArray(n) { ALPHABET[rng.nextInt(ALPHABET.length)] })

    companion object {
        private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

        fun format(c: String) = c.chunked(4).joinToString("-")

        /** Aceita com ou sem hífens/espaços; O vira 0, I e L viram 1. Devolve 20 caracteres ou null. */
        fun normalize(t: String): String? {
            val s = t.uppercase().filter { it.isLetterOrDigit() }.map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }.joinToString("")
            return if (s.length == 20 && s.all { ALPHABET.indexOf(it) >= 0 }) s else null
        }

        fun ago(ms: Long): String {
            val m = ms / 60_000
            return when {
                m < 1 -> "agora há pouco"
                m < 60 -> "há $m min"
                m < 60 * 24 -> "há ${m / 60} h"
                else -> "há ${m / 1440} d"
            }
        }
    }
}
