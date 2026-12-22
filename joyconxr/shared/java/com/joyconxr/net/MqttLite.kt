package com.joyconxr.net

import java.io.DataInputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Cliente MQTT 3.1.1 mínimo (CONNECT, SUBSCRIBE, PUBLISH QoS 0, PINGREQ) sem dependências.
 * Uma instância = uma conexão; quando cai, [onClosed] é chamado e o dono cria outra.
 */
class MqttLite(
    private val host: String,
    private val port: Int,
    private val clientId: String,
    private val onMessage: (topic: String, payload: ByteArray) -> Unit,
    private val onClosed: (reason: String) -> Unit
) {
    @Volatile private var socket: Socket? = null
    private var out: OutputStream? = null
    @Volatile private var closed = false
    private val writeLock = Any()

    /** Conecta de forma síncrona (chamar fora da thread principal). Lança exceção se falhar. */
    fun connect(): Unit {
        // Resolve todos os endereços e tenta IPv4 primeiro: redes com IPv6 quebrado recusam a conexão no primeiro endereço
        val addrs = java.net.InetAddress.getAllByName(host).sortedBy { if (it is java.net.Inet4Address) 0 else 1 }
        var s: Socket? = null
        var lastErr: Exception? = null
        for (a in addrs) {
            val t = Socket()
            try { t.connect(InetSocketAddress(a, port), 5000); s = t; break }
            catch (e: Exception) { lastErr = e; try { t.close() } catch (_: Exception) {} }
        }
        if (s == null) throw lastErr ?: java.io.IOException("sem endereço para $host")
        s.tcpNoDelay = true
        s.soTimeout = 45000
        socket = s
        out = s.getOutputStream()
        val inp = DataInputStream(s.getInputStream())

        val body = java.io.ByteArrayOutputStream()
        body.write(str("MQTT")); body.write(4); body.write(0x02)
        body.write(0); body.write(30)               // keep-alive 30 s
        body.write(str(clientId))
        send(0x10, body.toByteArray())

        val type = inp.readUnsignedByte()
        val len = readLen(inp)
        val ack = ByteArray(len); inp.readFully(ack)
        if (type shr 4 != 2 || len < 2 || ack[1].toInt() != 0) throw IllegalStateException("CONNACK recusado")

        Thread({ readLoop(inp) }, "mqtt-read").apply { isDaemon = true; start() }
        Thread({
            while (!closed) {
                try { Thread.sleep(15000) } catch (_: InterruptedException) { return@Thread }
                if (!closed) try { send(0xC0, ByteArray(0)) } catch (_: Exception) { shutdown("ping falhou") }
            }
        }, "mqtt-ping").apply { isDaemon = true; start() }
    }

    fun subscribe(filter: String) {
        val b = java.io.ByteArrayOutputStream()
        b.write(0); b.write(1)
        b.write(str(filter)); b.write(0)
        send(0x82, b.toByteArray())
    }

    /** [retain]: o broker guarda a última mensagem do tópico (payload vazio + retain apaga). */
    fun publish(topic: String, payload: ByteArray, retain: Boolean = false) {
        val b = java.io.ByteArrayOutputStream()
        b.write(str(topic)); b.write(payload)
        send(if (retain) 0x31 else 0x30, b.toByteArray())
    }

    fun close() = shutdown(null)

    private fun shutdown(reason: String?) {
        if (closed) return
        closed = true
        try { socket?.close() } catch (_: Exception) {}
        if (reason != null) onClosed(reason)
    }

    private fun readLoop(inp: DataInputStream) {
        try {
            while (!closed) {
                val h = inp.readUnsignedByte()
                val len = readLen(inp)
                val data = ByteArray(len); inp.readFully(data)
                if (h shr 4 == 3) {                       // PUBLISH
                    val tl = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
                    val topic = String(data, 2, tl, Charsets.UTF_8)
                    var off = 2 + tl
                    if ((h shr 1) and 3 > 0) off += 2
                    onMessage(topic, data.copyOfRange(off, data.size))
                }
            }
        } catch (e: EOFException) {
            shutdown("servidor fechou a conexão")
        } catch (e: Exception) {
            shutdown(e.message ?: "erro de rede")
        }
    }

    private fun send(header: Int, body: ByteArray) {
        synchronized(writeLock) {
            val o = out ?: throw IllegalStateException("sem conexão")
            val hdr = java.io.ByteArrayOutputStream()
            hdr.write(header)
            var n = body.size
            do {
                var d = n % 128; n /= 128
                if (n > 0) d = d or 0x80
                hdr.write(d)
            } while (n > 0)
            hdr.write(body)
            o.write(hdr.toByteArray()); o.flush()
        }
    }

    private fun str(s: String): ByteArray {
        val b = s.toByteArray(Charsets.UTF_8)
        return byteArrayOf((b.size shr 8).toByte(), b.size.toByte()) + b
    }

    private fun readLen(inp: DataInputStream): Int {
        var mul = 1; var v = 0
        while (true) {
            val d = inp.readUnsignedByte()
            v += (d and 127) * mul
            if (d and 128 == 0) return v
            mul *= 128
            if (mul > 128 * 128 * 128) throw IllegalStateException("tamanho inválido")
        }
    }
}
