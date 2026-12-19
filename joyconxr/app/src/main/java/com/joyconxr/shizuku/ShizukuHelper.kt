package com.joyconxr.shizuku

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/**
 * Acesso ao Shizuku (shell do ADB, NÃO é root). Serve para ler o que o usuário "shell"
 * enxerga, como /dev/input/event* (getevent). Não dá acesso a /dev/hidraw*.
 */
object ShizukuHelper {

    enum class Status { NOT_RUNNING, NO_PERMISSION, READY }

    private const val REQ = 4242

    fun status(): Status = try {
        when {
            !Shizuku.pingBinder() -> Status.NOT_RUNNING
            Shizuku.isPreV11() -> Status.NOT_RUNNING
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> Status.NO_PERMISSION
            else -> Status.READY
        }
    } catch (_: Throwable) {
        Status.NOT_RUNNING
    }

    /** Pede a permissão (abre o diálogo do app Shizuku). [onResult] roda quando o usuário responde. */
    fun requestPermission(onResult: (Boolean) -> Unit) {
        try {
            val l = object : Shizuku.OnRequestPermissionResultListener {
                override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                    if (requestCode != REQ) return
                    Shizuku.removeRequestPermissionResultListener(this)
                    onResult(grantResult == PackageManager.PERMISSION_GRANTED)
                }
            }
            Shizuku.addRequestPermissionResultListener(l)
            Shizuku.requestPermission(REQ)
        } catch (_: Throwable) {
            onResult(false)
        }
    }

    /** Executa um comando no shell do Shizuku. Bloqueante: chame fora da thread de UI. */
    fun exec(vararg cmd: String, timeoutMs: Long = 8000): String {
        if (status() != Status.READY) return "Shizuku indisponível."
        return try {
            // newProcess é privado nas versões recentes da API; o próprio Shizuku recomenda reflexão
            val m = Shizuku::class.java.getDeclaredMethod(
                "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
            )
            m.isAccessible = true
            val p = m.invoke(null, arrayOf(*cmd), null, null) as Process
            val out = StringBuilder()
            val reader = Thread { try { p.inputStream.bufferedReader().forEachLine { out.appendLine(it) } } catch (_: Throwable) {} }
            reader.start()
            val err = StringBuilder()
            val reader2 = Thread { try { p.errorStream.bufferedReader().forEachLine { err.appendLine(it) } } catch (_: Throwable) {} }
            reader2.start()
            val t0 = System.currentTimeMillis()
            while (System.currentTimeMillis() - t0 < timeoutMs) {
                try { p.exitValue(); break } catch (_: IllegalThreadStateException) { Thread.sleep(50) }
            }
            try { p.exitValue() } catch (_: IllegalThreadStateException) { p.destroy() }
            reader.join(500); reader2.join(500)
            out.toString() + (if (err.isNotEmpty()) "\n[stderr]\n$err" else "")
        } catch (e: Throwable) {
            "Falha ao executar: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    /** Dispositivo de entrada lido de `getevent -p`. */
    data class EvDev(val path: String, val name: String, val abs: List<String>, val text: String) {
        val isImu: Boolean get() =
            abs.containsAll(listOf("ABS_X", "ABS_Y", "ABS_Z")) && (abs.contains("ABS_RX") || name.contains("IMU", true))
    }

    fun parseGetevent(text: String): List<EvDev> {
        val res = ArrayList<EvDev>()
        var path = ""; var name = ""
        val abs = ArrayList<String>()
        val buf = StringBuilder()
        fun flush() { if (path.isNotEmpty()) res += EvDev(path, name, abs.toList(), buf.toString()) }
        for (line in text.lines()) {
            if (line.startsWith("add device")) {
                flush()
                path = line.substringAfter(": ").trim(); name = ""; abs.clear(); buf.clear()
            }
            buf.appendLine(line)
            val t = line.trim()
            if (t.startsWith("name:")) name = t.substringAfter("name:").trim().trim('"')
            val m = Regex("^(ABS_[A-Z0-9_]+)\\s*:").find(t)
            if (m != null) abs += m.groupValues[1]
        }
        flush()
        return res
    }

    /** Roda `getevent -p` e devolve só os dispositivos de Joy-Con/Nintendo (texto bruto) + resumo. */
    fun diagnose(): Pair<String, String> {
        val raw = exec("getevent", "-p")
        val devs = parseGetevent(raw).filter {
            it.name.contains("Joy", true) || it.name.contains("Nintendo", true) || it.name.contains("IMU", true)
        }
        val summary = when {
            raw.startsWith("Shizuku") || raw.startsWith("Falha") -> raw.trim()
            devs.isEmpty() -> "Nenhum dispositivo Joy-Con em getevent. Ele está conectado agora?"
            devs.any { it.isImu } -> "IMU encontrado: " + devs.filter { it.isImu }.joinToString { "${it.name} (${it.path})" }
            else -> "Joy-Con visto (" + devs.joinToString { it.name } + "), mas sem dispositivo de IMU."
        }
        val text = if (devs.isEmpty()) raw.take(1500) else devs.joinToString("\n") { it.text }
        return summary to text
    }
}
