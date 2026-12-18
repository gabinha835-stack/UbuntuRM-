package com.joyconxr.bluetooth

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketAddress

/**
 * Recebe reports HID dos Joy-Cons enviados por uma ponte externa (PC/Raspberry Pi)
 * por UDP. Formato de cada datagrama:
 *
 *   byte 0      : 0 = Joy-Con esquerdo, 1 = direito
 *   bytes 1..n  : report HID cru (byte 1 = id do report, 0x30 para o modo padrão)
 *
 * A ponte é responsável por parear os Joy-Cons e colocá-los em modo 0x30 com IMU
 * ligado (ver tools/bridge/joycon_udp_bridge.py). Respostas (output reports) são
 * devolvidas ao último remetente com o mesmo prefixo de lado.
 */
class UdpBridgeHub(private val port: Int = 9876) {

    val left = SideTransport(JoyConSide.LEFT, 0)
    val right = SideTransport(JoyConSide.RIGHT, 1)

    @Volatile private var socket: DatagramSocket? = null
    @Volatile private var running = false
    @Volatile private var lastSender: SocketAddress? = null
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread({
            try {
                val s = DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
                socket = s
                val buf = ByteArray(256)
                while (running) {
                    val p = DatagramPacket(buf, buf.size)
                    s.receive(p)
                    if (p.length < 2) continue
                    lastSender = p.socketAddress
                    val payload = buf.copyOfRange(1, p.length)
                    when (buf[0].toInt()) {
                        0 -> left.deliver(payload)
                        1 -> right.deliver(payload)
                    }
                }
            } catch (_: Exception) {
                // socket fechado em stop() ou porta ocupada
            }
        }, "udp-bridge").also { it.isDaemon = true; it.start() }
    }

    fun stop() {
        running = false
        socket?.close()
        socket = null
    }

    private fun send(sideByte: Int, report: ByteArray): Boolean {
        val dest = lastSender ?: return false
        val s = socket ?: return false
        return try {
            val data = ByteArray(report.size + 1)
            data[0] = sideByte.toByte()
            report.copyInto(data, 1)
            s.send(DatagramPacket(data, data.size, dest))
            true
        } catch (_: Exception) {
            false
        }
    }

    inner class SideTransport(override val side: JoyConSide, private val sideByte: Int) : JoyConTransport {
        @Volatile private var listener: ((ByteArray) -> Unit)? = null
        @Volatile private var lastRxMs = 0L

        override val isConnected: Boolean
            get() = running && (System.currentTimeMillis() - lastRxMs) < 500

        internal fun deliver(report: ByteArray) {
            lastRxMs = System.currentTimeMillis()
            listener?.invoke(report)
        }

        override fun setListener(listener: (ByteArray) -> Unit) { this.listener = listener }
        override fun write(report: ByteArray) = send(sideByte, report)
        override fun start() = this@UdpBridgeHub.start()
        override fun stop() = this@UdpBridgeHub.stop()
    }
}
