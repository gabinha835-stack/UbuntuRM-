package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp

/**
 * Menu de modelos do controle digital. Três colunas: ESQUERDO, DIREITO e AMBOS.
 * [side]: 0 = esquerdo, 1 = direito, 2 = ambos. [selected] devolve o índice do modelo atual do lado 0 ou 1.
 */
class ModelsApp(
    private val names: List<String>,
    private val selected: (side: Int) -> Int,
    private val onPick: (side: Int, index: Int) -> Unit
) : PanelApp("models", "Modelos", 0xFF14B8A6.toInt(), "M") {

    override val renderIntervalMs: Long = 100L

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var hover = Pair(-1, -1)
    private var lastMsg = ""
    private var lastMsgAt = 0L

    private fun tile(col: Int, i: Int): RectF {
        val left = 16f + col * 336f
        val top = 110f + i * 96f
        return RectF(left, top, left + 320f, top + 84f)
    }

    private fun hit(x: Float, y: Float): Pair<Int, Int> {
        for (col in 0..2) for (i in names.indices) {
            if (tile(col, i).contains(x, y)) return Pair(col, i)
        }
        return Pair(-1, -1)
    }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0F172A.toInt())
        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        p.textSize = 40f
        p.isFakeBoldText = true
        c.drawText("Modelo do controle", 24f, 52f, p)
        p.isFakeBoldText = false
        p.textSize = 22f
        p.color = 0xFF94A3B8.toInt()
        c.drawText("Aponte e use o gatilho. A cor escolhida em Cores tinge o modelo.", 24f, 88f, p)

        p.textSize = 26f
        p.isFakeBoldText = true
        val titles = listOf("ESQUERDO", "DIREITO", "AMBOS")
        for (col in 0..2) {
            p.color = Color.WHITE
            centerText(c, titles[col], tile(col, 0).centerX(), 134f - 24f, p)
        }
        p.isFakeBoldText = false

        for (col in 0..2) {
            for ((i, name) in names.withIndex()) {
                val t = tile(col, i)
                p.style = Paint.Style.FILL
                p.color = if (hover == Pair(col, i)) 0xFF334155.toInt() else 0xFF1E293B.toInt()
                c.drawRoundRect(t, 16f, 16f, p)

                p.color = Color.WHITE
                p.textSize = 26f
                centerText(c, name, t.centerX(), t.centerY(), p)

                val isSel = when (col) {
                    0 -> selected(0) == i
                    1 -> selected(1) == i
                    else -> selected(0) == i && selected(1) == i
                }
                if (isSel) {
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 5f
                    p.color = 0xFF14B8A6.toInt()
                    c.drawRoundRect(t, 16f, 16f, p)
                    p.style = Paint.Style.FILL
                }
            }
        }

        if (lastMsg.isNotEmpty() && System.currentTimeMillis() - lastMsgAt < 4000) {
            p.color = 0xFFFBBF24.toInt()
            p.textSize = 22f
            centerText(c, lastMsg, w / 2f, h - 30f, p)
        }
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        val hh = hit(x, y)
        if (action == HOVER || action == MOVE) hover = hh
        if (action == DOWN && hh.first >= 0) {
            onPick(hh.first, hh.second)
            lastMsg = "Aplicado: ${names[hh.second]} (${listOf("esquerdo", "direito", "ambos")[hh.first]})"
            lastMsgAt = System.currentTimeMillis()
        }
    }
}
