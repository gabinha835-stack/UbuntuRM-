package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp

/** Um botão de configuração. [text] pode mudar quando clicado (ex.: "MÃO: OFF" -> "MÃO: ON"). */
class CfgItem(val group: String, var text: String, val onClick: (CfgItem) -> Unit)

/**
 * Configurações: reúne no dock os botões que ficavam na barra de baixo, em abas.
 * A lista de [items] é lida a cada desenho, então rótulos novos aparecem sozinhos.
 */
class SettingsApp(
    private val items: List<CfgItem>,
    private val groups: List<String>
) : PanelApp("settings", "Config", 0xFF64748B.toInt(), "C") {

    override val renderIntervalMs: Long = 100L

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var tab = 0
    private var hoverTab = -1
    private var hoverItem = -1
    private var flashItem = -1
    private var flashAt = 0L

    private fun tabRect(i: Int) = RectF(16f, 84f + i * 92f, 216f, 84f + i * 92f + 80f)

    private fun current(): List<CfgItem> = items.filter { it.group == groups.getOrNull(tab) }

    private fun itemRect(i: Int): RectF {
        val col = i % 2
        val row = i / 2
        val left = 240f + col * 388f
        val top = 80f + row * 80f
        return RectF(left, top, left + 372f, top + 72f)
    }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0F172A.toInt())
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.LEFT
        p.color = Color.WHITE
        p.textSize = 40f
        p.isFakeBoldText = true
        c.drawText("Configurações", 24f, 54f, p)
        p.isFakeBoldText = false

        for ((i, g) in groups.withIndex()) {
            val r = tabRect(i)
            p.style = Paint.Style.FILL
            p.color = when {
                i == tab -> 0xFF2563EB.toInt()
                i == hoverTab -> 0xFF334155.toInt()
                else -> 0xFF1E293B.toInt()
            }
            c.drawRoundRect(r, 16f, 16f, p)
            p.color = Color.WHITE
            p.textSize = 26f
            centerText(c, g, r.centerX(), r.centerY(), p)
        }

        val now = System.currentTimeMillis()
        for ((i, it) in current().withIndex()) {
            val r = itemRect(i)
            p.style = Paint.Style.FILL
            p.color = when {
                i == flashItem && now - flashAt < 250 -> 0xFF2563EB.toInt()
                i == hoverItem -> 0xFF334155.toInt()
                else -> 0xFF1E293B.toInt()
            }
            c.drawRoundRect(r, 16f, 16f, p)
            p.color = Color.WHITE
            p.textSize = if (it.text.length > 18) 24f else 28f
            centerText(c, it.text, r.centerX(), r.centerY(), p)
        }
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        hoverTab = (groups.indices).firstOrNull { tabRect(it).contains(x, y) } ?: -1
        val cur = current()
        hoverItem = cur.indices.firstOrNull { itemRect(it).contains(x, y) } ?: -1
        if (action != DOWN) return
        if (hoverTab >= 0) { tab = hoverTab; return }
        if (hoverItem >= 0) {
            flashItem = hoverItem; flashAt = System.currentTimeMillis()
            val it = cur[hoverItem]
            it.onClick(it)
        }
    }
}
