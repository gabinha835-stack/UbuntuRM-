package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp
import com.joyconxr.emrd.EmrdController
import com.joyconxr.emrd.EmrdManifest

/** Jogos EMRD: adiciona pacotes .emrd (Lua), inicia, para e remove. */
class EmrdApp(private val ctl: EmrdController) : PanelApp("emrd", "Jogos EMRD", 0xFFF59E0B.toInt(), "E") {
    private class Btn(val r: RectF, val label: String, val color: Int, val size: Float = 24f, val act: () -> Unit)

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var hover = -1
    private var top = 0
    private var sel = ""
    private var confirm = ""
    private var games: List<EmrdManifest> = emptyList()
    private var gamesVer = -1
    private var lastLoad = 0L

    private fun rr(l: Float, t: Float, r: Float, b: Float) = RectF(l, t, r, b)

    private fun refresh() {
        val now = System.currentTimeMillis()
        if (gamesVer != ctl.version || now - lastLoad > 3000) { games = ctl.games(); gamesVer = ctl.version; lastLoad = now }
    }

    private fun layout(): List<Btn> {
        refresh()
        val out = ArrayList<Btn>()
        out.add(Btn(rr(620f, 24f, 984f, 90f), "+ ADICIONAR JOGO (.emrd)", 0xFF15803D.toInt(), 26f) { ctl.pickFile() })
        top = top.coerceIn(0, maxOf(0, games.size - 3))
        for (k in 0 until 3) {
            val g = games.getOrNull(top + k) ?: break
            val y = 110f + k * 84f
            val running = ctl.current?.man?.id == g.id
            out.add(Btn(rr(40f, y, 540f, y + 76f), "", 0x00000000) { sel = g.id })
            out.add(Btn(rr(560f, y + 10f, 720f, y + 66f), if (running) "PARAR" else "JOGAR", if (running) 0xFFB91C1C.toInt() else 0xFF2563EB.toInt()) {
                if (running) ctl.stop() else { sel = g.id; ctl.play(g) } })
            out.add(Btn(rr(735f, y + 10f, 895f, y + 66f), if (confirm == g.id) "CERTEZA?" else "APAGAR", 0xFF7F1D1D.toInt(), 22f) {
                if (confirm == g.id) { confirm = ""; ctl.remove(g.id) } else confirm = g.id })
        }
        out.add(Btn(rr(920f, 110f, 984f, 160f), "▲", 0xFF334155.toInt(), 26f) { top = (top - 1).coerceAtLeast(0) })
        out.add(Btn(rr(920f, 320f, 984f, 370f), "▼", 0xFF334155.toInt(), 26f) { top += 1 })
        return out
    }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt())
        val list = layout()
        p.textAlign = Paint.Align.LEFT; p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 44f
        c.drawText("JOGOS EMRD", 40f, 64f, p)
        p.isFakeBoldText = false
        if (games.isEmpty()) { p.textSize = 24f; p.color = 0xFF94A3B8.toInt(); c.drawText("Nenhum jogo instalado. Toque em ADICIONAR e escolha um arquivo .emrd.", 40f, 150f, p) }
        for (k in 0 until 3) {
            val g = games.getOrNull(top + k) ?: break
            val y = 110f + k * 84f
            p.color = if (g.id == sel) 0xFF1B2547.toInt() else 0xFF111A33.toInt()
            c.drawRoundRect(rr(40f, y, 540f, y + 76f), 14f, 14f, p)
            p.color = Color.WHITE; p.textSize = 28f; p.isFakeBoldText = true; c.drawText(g.name.take(26), 56f, y + 34f, p); p.isFakeBoldText = false
            p.color = 0xFF94A3B8.toInt(); p.textSize = 19f
            c.drawText("${g.version} · ${g.author.ifBlank { "autor ?" }} · ${g.display}", 56f, y + 62f, p)
        }
        for ((i, b) in list.withIndex()) {
            if (b.label.isEmpty()) continue
            p.color = b.color; c.drawRoundRect(b.r, 14f, 14f, p)
            if (hover == i) { p.color = 0x33FFFFFF; c.drawRoundRect(b.r, 14f, 14f, p) }
            p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = b.size
            centerText(c, b.label, b.r.centerX(), b.r.centerY(), p); p.isFakeBoldText = false
        }
        // detalhes
        val shown = games.firstOrNull { it.id == sel } ?: ctl.current?.man
        p.color = 0xFF111A33.toInt(); c.drawRoundRect(rr(40f, 384f, 984f, 560f), 14f, 14f, p)
        p.textAlign = Paint.Align.LEFT
        var y = 412f
        if (shown == null) { p.color = 0xFF94A3B8.toInt(); p.textSize = 20f; c.drawText(ctl.message.ifBlank { "Escolha um jogo para ver os detalhes." }.take(110), 56f, y, p) }
        else {
            val rt = ctl.current?.takeIf { it.man.id == shown.id }
            p.color = Color.WHITE; p.textSize = 20f
            c.drawText(shown.description.take(100), 56f, y, p); y += 26f
            p.color = 0xFF94A3B8.toInt(); p.textSize = 18f
            c.drawText("Permissões declaradas: ${shown.permissions.joinToString(", ").ifBlank { "nenhuma" }}", 56f, y, p); y += 24f
            if (rt != null) {
                p.color = if (rt.error != null) 0xFFF87171.toInt() else 0xFF4ADE80.toInt()
                c.drawText("Estado: ${rt.state}" + (rt.error?.let { " — ${it.take(80)}" } ?: ""), 56f, y, p); y += 24f
                p.color = 0xFFFACC15.toInt()
                val u = rt.unsupportedList()
                if (u.isNotEmpty()) { c.drawText("Não suportado: " + u.joinToString("; ").take(95), 56f, y, p); y += 24f }
                p.color = 0xFFB8C4E0.toInt()
                for (l in rt.logLines().takeLast(2)) { c.drawText("› " + l.take(100), 56f, y, p); y += 22f }
            } else { p.color = 0xFF94A3B8.toInt(); c.drawText(ctl.message.take(110), 56f, y, p) }
        }
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        val list = layout()
        val i = list.indexOfFirst { it.r.contains(x, y) }
        hover = i
        if (action != DOWN || i < 0) return
        if (list[i].label != "APAGAR" && list[i].label != "CERTEZA?") confirm = ""
        list[i].act()
    }

    override fun onScroll(dy: Float) { if (dy > 0.3f) top++ else if (dy < -0.3f) top = (top - 1).coerceAtLeast(0) }
}
