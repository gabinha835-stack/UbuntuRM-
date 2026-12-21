package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp

/**
 * Seus avatares .vrm. O escolhido aparece para você no espelho do VR Chat e nas gravações.
 * Os outros jogadores continuam vendo o avatar de blocos: o arquivo não é enviado pela rede.
 */
class AvatarsApp(
    private val files: () -> List<String>,
    private val selected: () -> String,
    private val status: () -> String,
    private val onAdd: () -> Unit,
    private val onSelect: (String) -> Unit,   // "" = padrão
    private val onRemove: (String) -> Unit
) : PanelApp("avatars", "Avatares", 0xFFA855F7.toInt(), "V") {

    override val renderIntervalMs: Long = 150L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hits = LinkedHashMap<String, RectF>()
    private var hover = ""
    private var scroll = 0f
    private var confirm = ""
    private var confirmAt = 0L
    private val rowH = 84f
    private val top = 150f

    override fun onStart() { scroll = 0f }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt()); hits.clear()
        p.textAlign = Paint.Align.LEFT; p.isFakeBoldText = true; p.textSize = 38f; p.color = Color.WHITE
        c.drawText("Avatares .vrm", 24f, 52f, p); p.isFakeBoldText = false
        btn(c, "add", 640f, 14f, 1004f, 72f, 0xFF7C3AED.toInt(), "+ ADICIONAR .VRM", 24f)
        p.textSize = 19f; p.color = 0xFF94A3B8.toInt()
        c.drawText("Aparece para você no espelho do VR Chat e nas gravações. Os outros veem o avatar de blocos.", 24f, 100f, p)
        c.drawText("Sem expressões, sem cabelo/roupa com física. VRM 0.x e 1.0 (sem compressão Draco).", 24f, 126f, p)
        val st = status()
        if (st.isNotEmpty()) { p.color = 0xFF86EFAC.toInt(); c.drawText(st.take(90), 24f, 146f, p) }
        val rows = listOf("") + files()
        val viewH = h - top
        scroll = scroll.coerceIn(0f, (rows.size * rowH - viewH).coerceAtLeast(0f))
        c.save(); c.clipRect(0f, top, w.toFloat(), h.toFloat())
        var y = top - scroll
        val sel = selected()
        for (name in rows) {
            if (y + rowH > top && y < h) {
                p.color = 0xFF111A33.toInt(); val r = RectF(16f, y + 4f, 1008f, y + rowH - 4f); c.drawRoundRect(r, 14f, 14f, p)
                p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 26f
                c.drawText((if (name.isEmpty()) "Padrão (blocos)" else name.removeSuffix(".vrm")).take(34), 36f, y + 50f, p); p.isFakeBoldText = false
                val inUse = name == sel
                btn(c, "use:$name", 700f, y + 14f, if (name.isEmpty()) 996f else 850f, y + rowH - 14f,
                    if (inUse) 0xFF15803D.toInt() else 0xFF4F46E5.toInt(), if (inUse) "EM USO" else "USAR", 20f, y > top - rowH)
                if (name.isNotEmpty()) btn(c, "del:$name", 860f, y + 14f, 996f, y + rowH - 14f, 0xFFB91C1C.toInt(),
                    if (confirm == name && System.currentTimeMillis() - confirmAt < 3000) "CONFIRMAR?" else "REMOVER", 17f, y > top - rowH)
            }
            y += rowH
        }
        c.restore()
    }

    private fun btn(c: Canvas, id: String, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, text: String, size: Float, active: Boolean = true) {
        val rr = RectF(x0, y0, x1, y1)
        p.color = color; c.drawRoundRect(rr, 14f, 14f, p)
        if (id == hover) { p.color = 0x33FFFFFF; c.drawRoundRect(rr, 14f, 14f, p) }
        p.color = Color.WHITE; p.textSize = size; p.isFakeBoldText = true
        centerText(c, text, rr.centerX(), rr.centerY(), p); p.isFakeBoldText = false
        if (active) hits[id] = rr
    }

    override fun onScroll(dy: Float) { scroll += dy * 40f }

    override fun onPointer(x: Float, y: Float, action: Int) {
        hover = hits.entries.firstOrNull { it.value.contains(x, y) && (it.key == "add" || y >= top) }?.key ?: ""
        if (action != DOWN || hover.isEmpty()) return
        when {
            hover == "add" -> onAdd()
            hover.startsWith("use:") -> onSelect(hover.substring(4))
            hover.startsWith("del:") -> {
                val n = hover.substring(4)
                if (confirm == n && System.currentTimeMillis() - confirmAt < 3000) { confirm = ""; onRemove(n) }
                else { confirm = n; confirmAt = System.currentTimeMillis() }
            }
        }
    }
}
