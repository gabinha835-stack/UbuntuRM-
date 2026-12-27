package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp
import com.joyconxr.world.MapController
import com.joyconxr.world.MapEditor
import com.joyconxr.world.MapPalette
import com.joyconxr.world.MapTemplates

/** Mapas do VR Chat: escolher, criar a partir de modelo, editar bloco a bloco e compartilhar com a sala. */
class MapsApp(private val ctl: MapController) :
    PanelApp("maps", "Mapas", 0xFF14B8A6.toInt(), "M") {

    /** Quando o painel está dentro de outro app (computador do lobby), mostra VOLTAR. */
    var onClose: (() -> Unit)? = null

    private class Btn(val r: RectF, val label: String, val color: Int, val size: Float = 28f, val act: () -> Unit)

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var hover = -1
    private var tSize = 2           // 1 pequeno, 2 médio, 3 grande
    private var tTheme = 0
    private var top = 0
    private var confirm = ""        // ação que pede segundo toque
    private val sizeNames = arrayOf("", "Pequeno", "Médio", "Grande")

    private fun rr(l: Float, t: Float, r: Float, b: Float) = RectF(l, t, r, b)
    private fun ask(key: String, run: () -> Unit): () -> Unit = { if (confirm == key) { confirm = ""; run() } else confirm = key }

    private fun layout(): List<Btn> {
        val out = ArrayList<Btn>()
        val ed = ctl.editor
        val map = ctl.active
        if (ed.active && map != null && !ctl.fromHost) {
            for (i in 0 until 16) {
                val x = 40f + (i % 8) * 58f; val y = 110f + (i / 8) * 58f
                out.add(Btn(rr(x, y, x + 50f, y + 50f), "", 0xFF000000.toInt() or MapPalette.COLORS[i]) { ed.color = i })
            }
            val names = arrayOf("Largura", "Altura", "Profund.")
            for (k in 0..2) {
                val y = 100f + k * 58f
                out.add(Btn(rr(800f, y, 860f, y + 50f), "-", 0xFF334155.toInt(), 34f) { ed.sizeIdx[k] = (ed.sizeIdx[k] - 1).coerceAtLeast(0) })
                out.add(Btn(rr(920f, y, 980f, y + 50f), "+", 0xFF334155.toInt(), 34f) { ed.sizeIdx[k] = (ed.sizeIdx[k] + 1).coerceAtMost(MapEditor.SIZES.lastIndex) })
            }
            out.add(Btn(rr(540f, 278f, 980f, 334f), "GRADE: ${MapEditor.GRIDS[ed.gridIdx]} m", 0xFF1E293B.toInt()) { ed.gridIdx = (ed.gridIdx + 1) % MapEditor.GRIDS.size })
            out.add(Btn(rr(40f, 360f, 260f, 430f), "DESFAZER", 0xFF1E293B.toInt()) {
                val b = ed.undo.removeLastOrNull(); if (b != null) map.blocks.remove(b) })
            out.add(Btn(rr(280f, 360f, 500f, 430f), if (confirm == "clear") "CERTEZA?" else "LIMPAR", 0xFF7F1D1D.toInt(),
                act = ask("clear") { map.blocks.clear(); ed.undo.clear() }))
            out.add(Btn(rr(520f, 360f, 740f, 430f), "SALVAR", 0xFF15803D.toInt()) { ctl.save() })
            out.add(Btn(rr(760f, 360f, 984f, 430f), "COMPARTILHAR", 0xFF7C3AED.toInt(), 26f) { ctl.shareCurrent() })
            out.add(Btn(rr(40f, 450f, 500f, 520f), "RENOMEAR", 0xFF1E293B.toInt()) { ctl.rename() })
            out.add(Btn(rr(520f, 450f, 984f, 520f), "FECHAR EDITOR", 0xFF2563EB.toInt()) { ctl.closeEditor() })
            return out
        }
        // lista
        val tpl = MapTemplates.NAMES
        for ((i, n) in tpl.withIndex()) out.add(Btn(rr(40f, 150f + i * 54f, 300f, 198f + i * 54f), n, 0xFF1E293B.toInt(), 26f) { ctl.create(i, tSize, tTheme) })
        out.add(Btn(rr(40f, 366f, 300f, 414f), "EM BRANCO", 0xFF1E293B.toInt(), 26f) { ctl.create(-1, tSize, tTheme) })
        out.add(Btn(rr(40f, 426f, 168f, 474f), sizeNames[tSize], 0xFF334155.toInt(), 22f) { tSize = tSize % 3 + 1 })
        out.add(Btn(rr(172f, 426f, 300f, 474f), MapTemplates.THEME_NAMES[tTheme], 0xFF334155.toInt(), 22f) { tTheme = (tTheme + 1) % 4 })
        val saved = ctl.store.list()
        top = top.coerceIn(0, maxOf(0, saved.size - 3))
        for (k in 0 until 3) {
            val e = saved.getOrNull(top + k) ?: break
            val y = 150f + k * 92f
            out.add(Btn(rr(330f, y + 44f, 480f, y + 84f), "USAR", 0xFF15803D.toInt(), 22f) { ctl.use(e.id) })
            out.add(Btn(rr(490f, y + 44f, 640f, y + 84f), "EDITAR", 0xFF2563EB.toInt(), 22f) { ctl.edit(e.id) })
            out.add(Btn(rr(650f, y + 44f, 800f, y + 84f), if (confirm == "del" + e.id) "CERTEZA?" else "APAGAR", 0xFF7F1D1D.toInt(), 22f,
                ask("del" + e.id) { ctl.delete(e.id) }))
        }
        out.add(Btn(rr(840f, 150f, 984f, 220f), "▲", 0xFF334155.toInt(), 30f) { top = (top - 1).coerceAtLeast(0) })
        out.add(Btn(rr(840f, 380f, 984f, 450f), "▼", 0xFF334155.toInt(), 30f) { top = top + 1 })
        if (map != null) out.add(Btn(rr(330f, 480f, 700f, 540f), "SAIR DO MAPA", 0xFFB91C1C.toInt()) { ctl.exit() })
        if (map != null && ctl.fromHost.not() && !ed.active) out.add(Btn(rr(710f, 480f, 984f, 540f), "EDITAR ESTE", 0xFF2563EB.toInt(), 24f) { ctl.activeId?.let { ctl.edit(it) } })
        val oc = onClose
        if (oc != null) out.add(Btn(rr(40f, 500f, 300f, 548f), "VOLTAR", 0xFF475569.toInt(), 26f) { oc() })
        return out
    }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt())
        val ed = ctl.editor; val map = ctl.active
        val editing = ed.active && map != null && !ctl.fromHost
        p.textAlign = Paint.Align.LEFT; p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 44f
        c.drawText(if (editing) "EDITOR: ${map!!.name.take(18)}" else "MAPAS", 40f, 64f, p)
        p.isFakeBoldText = false; p.textSize = 22f; p.color = 0xFFB8C4E0.toInt()
        val list = layout()
        if (editing) {
            c.drawText("Cor do bloco", 40f, 98f, p)
            val names = arrayOf("Largura", "Altura", "Profund.")
            for (k in 0..2) {
                p.color = Color.WHITE; p.textSize = 26f; p.textAlign = Paint.Align.LEFT
                c.drawText(names[k], 540f, 136f + k * 58f, p)
                p.textAlign = Paint.Align.CENTER
                c.drawText("${ed.size(k)} m", 890f, 136f + k * 58f, p)
            }
            p.textAlign = Paint.Align.LEFT
            // contorno da cor escolhida
            val i = ed.color; val x = 40f + (i % 8) * 58f; val y = 110f + (i / 8) * 58f
            p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = Color.WHITE
            c.drawRoundRect(rr(x - 4f, y - 4f, x + 54f, y + 54f), 10f, 10f, p)
            p.style = Paint.Style.FILL
            p.textSize = 21f; p.color = 0xFF94A3B8.toInt()
            c.drawText("Feche o dock para construir: ZR/R/A (ou toque) coloca, ZL/L apaga. ${map!!.blocks.size}/${com.joyconxr.world.MapData.MAX_BLOCKS} blocos.", 40f, 560f, p)
            if (ed.message.isNotEmpty()) { p.color = 0xFF4ADE80.toInt(); c.drawText(ed.message, 540f, 98f, p) }
        } else {
            p.textSize = 22f
            c.drawText(when {
                map == null -> "Nenhum mapa ativo: você está no lobby."
                ctl.fromHost -> "Mapa do dono da sala: ${map.name}"
                ctl.sharing -> "Mapa ativo e compartilhado: ${map.name}"
                else -> "Mapa ativo (só você): ${map.name}"
            }, 40f, 98f, p)
            p.color = 0xFFFFFFFF.toInt(); p.textSize = 26f; p.isFakeBoldText = true
            c.drawText("CRIAR (modelo)", 40f, 134f, p); c.drawText("SEUS MAPAS", 330f, 134f, p)
            p.isFakeBoldText = false
            val saved = ctl.store.list()
            if (saved.isEmpty()) { p.textSize = 22f; p.color = 0xFF94A3B8.toInt(); c.drawText("Nenhum ainda. Crie um ao lado.", 330f, 190f, p) }
            for (k in 0 until 3) {
                val e = saved.getOrNull(top + k) ?: break
                val y = 150f + k * 92f
                p.color = 0xFF111A33.toInt(); c.drawRoundRect(rr(330f, y, 800f, y + 88f), 14f, 14f, p)
                p.color = Color.WHITE; p.textSize = 28f; c.drawText(e.name.take(22), 346f, y + 34f, p)
                p.textSize = 18f; p.color = 0xFF94A3B8.toInt(); c.drawText("${e.blocks} blocos", 700f, y + 30f, p)
            }
            p.textSize = 20f; p.color = 0xFF94A3B8.toInt()
            c.drawText("Compartilhar = o dono escolhe o mapa; quem entra na sala recebe sozinho.", 330f, 470f + 0f, p)
        }
        for ((i, b) in list.withIndex()) {
            p.color = b.color; p.style = Paint.Style.FILL
            c.drawRoundRect(b.r, 14f, 14f, p)
            if (hover == i) { p.color = 0x33FFFFFF; c.drawRoundRect(b.r, 14f, 14f, p) }
            if (b.label.isNotEmpty()) {
                p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = b.size
                centerText(c, b.label, b.r.centerX(), b.r.centerY(), p)
                p.isFakeBoldText = false
            }
        }
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        val list = layout()
        val i = list.indexOfFirst { it.r.contains(x, y) }
        hover = i
        if (action != DOWN || i < 0) return
        list[i].act()
    }

    override fun onScroll(dy: Float) { if (dy > 0.3f) top++ else if (dy < -0.3f) top = (top - 1).coerceAtLeast(0) }
}
