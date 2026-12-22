package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp

/** Sobre: créditos e licenças (mesmo conteúdo de CREDITS.md) e um diagnóstico que dá para copiar e mandar. */
class AboutApp(
    private val version: String,
    private val diagnostics: () -> List<String>,
    private val onCopy: (String) -> Unit
) : PanelApp("about", "Sobre", 0xFF06B6D4.toInt(), "i") {

    private class Page(val title: String, val lines: List<String>)

    private val pages = listOf(
        Page("Dayly", listOf(
            "Criado por Gabinha. Versão $version.",
            "Modelo 3D do controle e jogo de sabres: criados por Gabinha.",
            "Sala 360°: imagem de uso livre (fonte e licença em CREDITS.md).",
            "Modelos de mãos e de pose: Google MediaPipe (Apache 2.0).",
            "",
            "Sem vínculo com Nintendo, Beat Games, VRChat ou Google/YouTube.",
            "Joy-Con é marca da Nintendo; Beat Saber, da Beat Games; VRChat, da VRChat Inc.",
            "Esses nomes aparecem só para indicar compatibilidade.")),
        Page("Bibliotecas", listOf(
            "AndroidX: Core, AppCompat e CameraX (Google) — Apache 2.0",
            "Kotlin e coroutines (JetBrains) — Apache 2.0",
            "MediaPipe Tasks Vision (Google) — Apache 2.0",
            "OpenCV 4.9 (OpenCV team) — Apache 2.0",
            "Shizuku API (RikkaApps) — Apache 2.0",
            "UVCAndroid (shiyinghan), no Dayly Body — Apache 2.0",
            "Madgwick (S. O. H. Madgwick); glTF (Khronos); VRM (VRM Consortium)")),
        Page("Rede e privacidade", listOf(
            "Modo online e Dayly Body usam MQTT em brokers públicos",
            "(HiveMQ, Eclipse Mosquitto, EMQX) com conteúdo criptografado (AES-GCM).",
            "O Dayly Body também envia pela rede local (UDP), criptografado.",
            "Câmera: rastreio. Microfone: só se ligado na gravação. Bluetooth: controles.",
            "Contas são locais; não existe servidor do Dayly. Backup é um arquivo seu.",
            "Vídeos gravados ficam em Filmes/Dayly no aparelho."))
    )
    private val diagPage = pages.size      // última página = diagnóstico

    override val renderIntervalMs: Long = 250L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hits = LinkedHashMap<String, RectF>()
    private var page = 0
    private var hover = ""
    private var note = ""

    override fun onStart() { page = 0; note = "" }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt()); hits.clear()
        p.textAlign = Paint.Align.LEFT; p.isFakeBoldText = true; p.textSize = 40f; p.color = Color.WHITE
        val title = if (page == diagPage) "Diagnóstico" else pages[page].title
        c.drawText(title, 28f, 62f, p); p.isFakeBoldText = false
        p.textSize = 23f; p.color = 0xFFD5DEF5.toInt()
        val lines = if (page == diagPage) diagnostics() else pages[page].lines
        var y = 108f
        for (l in lines.take(11)) { c.drawText(l.take(84), 28f, y, p); y += 34f }
        if (page == diagPage) btn(c, "copy", w - 318f, 22f, w - 28f, 82f, 0xFF4F46E5.toInt(), "COPIAR DIAGNÓSTICO")
        if (note.isNotEmpty()) { p.color = 0xFF86EFAC.toInt(); p.textSize = 22f; c.drawText(note, 28f, h - 100f, p) }
        p.color = 0xFF64748B.toInt(); p.textSize = 20f
        c.drawText("${page + 1} / ${pages.size + 1}", w / 2f - 24f, h - 26f, p)
        if (page > 0) btn(c, "prev", 28f, h - 84f, 218f, h - 14f, 0xFF334155.toInt(), "◀ VOLTAR")
        if (page < diagPage) btn(c, "next", w - 218f, h - 84f, w - 28f, h - 14f, 0xFF15803D.toInt(), "PRÓXIMO ▶")
    }

    private fun btn(c: Canvas, id: String, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, text: String) {
        val rr = RectF(x0, y0, x1, y1)
        p.color = color; c.drawRoundRect(rr, 16f, 16f, p)
        if (id == hover) { p.color = 0x33FFFFFF; c.drawRoundRect(rr, 16f, 16f, p) }
        p.color = Color.WHITE; p.textSize = 22f; p.isFakeBoldText = true
        centerText(c, text, rr.centerX(), rr.centerY(), p); p.isFakeBoldText = false
        hits[id] = rr
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        hover = hits.entries.firstOrNull { it.value.contains(x, y) }?.key ?: ""
        if (action != DOWN || hover.isEmpty()) return
        when (hover) {
            "prev" -> { page = (page - 1).coerceAtLeast(0); note = "" }
            "next" -> { page = (page + 1).coerceAtMost(diagPage); note = "" }
            "copy" -> { onCopy(diagnostics().joinToString("\n")); note = "Diagnóstico copiado." }
        }
    }
}
