package com.joyconxr.bluetooth

import java.io.InputStream

/**
 * Lê/escreve reports HID crus em /dev/hidrawN usando `su`. Exige ROOT e um kernel
 * com CONFIG_HIDRAW (nem todo celular tem; não testado no Moto G20).
 *
 * Cada leitura de hidraw devolve exatamente um report (49 bytes no modo 0x30);
 * `dd bs=49` repassa um report por bloco.
 */
class HidrawTransport(
    override val side: JoyConSide,
    private val devPath: String
) : JoyConTransport {

    @Volatile private var listener: ((ByteArray) -> Unit)? = null
    @Volatile private var running = false
    private var process: Process? = null
    private var thread: Thread? = null

    override val isConnected: Boolean get() = running

    override fun setListener(listener: (ByteArray) -> Unit) { this.listener = listener }

    override fun start() {
        if (running) return
        running = true
        thread = Thread({
            try {
                val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "dd if=$devPath bs=$REPORT_LEN 2>/dev/null"))
                process = p
                val input = p.inputStream
                val buf = ByteArray(REPORT_LEN)
                while (running) {
                    if (!readFully(input, buf)) break
                    listener?.invoke(buf.copyOf())
                }
            } catch (_: Exception) {
            } finally {
                running = false
            }
        }, "hidraw-$side").also { it.isDaemon = true; it.start() }
    }

    override fun write(report: ByteArray): Boolean = try {
        val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "dd of=$devPath bs=${report.size} 2>/dev/null"))
        p.outputStream.use { it.write(report); it.flush() }
        p.waitFor() == 0
    } catch (_: Exception) {
        false
    }

    override fun stop() {
        running = false
        process?.destroy()
        process = null
    }

    private fun readFully(input: InputStream, buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) return false
            off += n
        }
        return true
    }

    companion object {
        const val REPORT_LEN = 49

        /** Descobre os Joy-Cons em /sys/class/hidraw (requer root). Lista vazia se falhar. */
        fun discover(): List<HidrawTransport> {
            val cmd = "for f in /sys/class/hidraw/hidraw*; do echo \"\$f \$(grep HID_NAME \$f/device/uevent)\"; done"
            val out = try {
                val p = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
                val text = p.inputStream.bufferedReader().readText()
                p.waitFor()
                text
            } catch (_: Exception) {
                return emptyList()
            }
            val result = ArrayList<HidrawTransport>()
            for (line in out.lines()) {
                if (!line.contains("Joy-Con")) continue
                val node = line.substringBefore(' ').substringAfterLast('/')
                val side = when {
                    line.contains("(L)") -> JoyConSide.LEFT
                    line.contains("(R)") -> JoyConSide.RIGHT
                    else -> JoyConSide.UNKNOWN
                }
                if (side != JoyConSide.UNKNOWN) result += HidrawTransport(side, "/dev/$node")
            }
            return result
        }
    }
}
