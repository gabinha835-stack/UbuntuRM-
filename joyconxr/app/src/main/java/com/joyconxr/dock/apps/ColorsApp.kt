package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp
import com.joyconxr.vision.JoyConColors

/**
 * Escolha de cor dos Joy-Cons dentro do dock. [selected] devolve o índice do preset atual
 * do lado (0 = esquerdo, 1 = direito, -1 = personalizado); [onPick] aplica o preset.
 */
class ColorsApp(
    private val selected: (side: Int) -> Int,
    private val onPick: (side: Int, index: Int) -> Unit
) : PanelApp("colors", "Cores", 0xFF8B5CF6.toInt(), "C") {

    override val renderIntervalMs: Long = 100L

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var hover = Pair(-1, -1)   // (lado, índice)

    private fun tile(side: Int, i: Int): RectF {
        val col = i % 2
        val row = i / 2
        val left = side * 512f + 16f + col * 240f
        val top = 84f + row * 72f
        return RectF(left, top, left + 232f, top + 64f)
    }

    private fun hit(x: Float, y: Float): Pair<Int, Int> {
        for (side in 0..1) for (i in JoyConColors.all.indices) {
            if (tile(side, i).contains(x, y)) return Pair(side, i)
        }
        return Pair(-1, -1)
    }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0F172A.toInt())
        p.color = Color.WHITE
        p.textSize = 34f
        p.isFakeBoldText = true
        centerText(c, "Joy-Con ESQUERDO", 256f, 44f, p)
        centerText(c, "Joy-Con DIREITO", 768f, 44f, p)
        p.isFakeBoldText = false
        p.color = 0xFF475569.toInt()
        c.drawRect(510f, 20f, 514f, h - 20f, p)

        for (side in 0..1) {
            val sel = selected(side)
            for ((i, col) in JoyConColors.all.withIndex()) {
                val t = tile(side, i)
                p.style = Paint.Style.FILL
                p.color = if (hover == Pair(side, i)) 0xFF334155.toInt() else 0xFF1E293B.toInt()
                c.drawRoundRect(t, 14f, 14f, p)

                p.color = col.argb
                c.drawCircle(t.left + 34f, t.centerY(), 22f, p)

                p.color = Color.WHITE
                p.textSize = 24f
                c.drawText(col.name, t.left + 70f, t.centerY() + 8f, p)
                if (!col.reliable) {
                    p.color = 0xFFFBBF24.toInt()
                    p.textSize = 16f
                    c.drawText("rastreio difícil", t.left + 70f, t.centerY() + 28f, p)
                }

                if (i == sel) {
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 4f
                    p.color = Color.WHITE
                    c.drawRoundRect(t, 14f, 14f, p)
                    p.style = Paint.Style.FILL
                }
            }
        }
        p.color = 0xFF94A3B8.toInt()
        p.textSize = 22f
        centerText(c, "Aparência aproximada; use COR ESQ/DIR na tela do celular para refinar pela câmera.", w / 2f, h - 28f, p)
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        val h = hit(x, y)
        if (action == HOVER || action == MOVE) hover = h
        if (action == DOWN && h.first >= 0) onPick(h.first, h.second)
    }
}
