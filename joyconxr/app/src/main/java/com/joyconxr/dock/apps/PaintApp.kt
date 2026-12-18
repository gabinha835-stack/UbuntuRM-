package com.joyconxr.dock.apps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp

/** Quadro de desenho: aponte e segure o gatilho para pintar. */
class PaintApp : PanelApp("paint", "Quadro", 0xFFF59E0B.toInt(), "Q") {

    override val renderIntervalMs: Long = 50L

    private var bmp: Bitmap? = null
    private var cv: Canvas? = null

    private val colors = intArrayOf(
        Color.WHITE, 0xFFEF4444.toInt(), 0xFFF97316.toInt(), 0xFFEAB308.toInt(),
        0xFF22C55E.toInt(), 0xFF06B6D4.toInt(), 0xFF3B82F6.toInt(), 0xFFD946EF.toInt()
    )
    private var cur = 1
    private var size = 8f
    private var lastX = -1f
    private var lastY = -1f
    private var drawing = false

    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    private fun ensure(w: Int, h: Int) {
        if (bmp == null) {
            val b = Bitmap.createBitmap(w, h - TB.toInt(), Bitmap.Config.ARGB_8888)
            b.eraseColor(0xFF0B1220.toInt())
            bmp = b
            cv = Canvas(b)
        }
    }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        ensure(w, h)
        c.drawColor(0xFF111827.toInt())
        c.drawBitmap(bmp!!, 0f, TB, null)

        // paleta
        for (i in colors.indices) {
            p.color = colors[i]
            r.set(16f + i * 72f, 8f, 16f + i * 72f + 56f, 56f)
            c.drawRoundRect(r, 10f, 10f, p)
            if (i == cur) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 4f
                p.color = Color.WHITE
                c.drawRoundRect(r, 10f, 10f, p)
                p.style = Paint.Style.FILL
            }
        }
        // tamanhos
        for ((i, s) in listOf(5f, 10f, 20f).withIndex()) {
            val cx = 650f + i * 70f
            p.color = if (size == s) Color.WHITE else 0xFF6B7280.toInt()
            c.drawCircle(cx, 32f, s / 2f + 4f, p)
        }
        // limpar
        p.color = 0xFF7F1D1D.toInt()
        r.set(880f, 8f, 1008f, 56f)
        c.drawRoundRect(r, 10f, 10f, p)
        p.color = Color.WHITE
        p.textSize = 24f
        centerText(c, "LIMPAR", r.centerX(), r.centerY(), p)
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        if (action == HOVER) return
        if (y < TB) {
            if (action == DOWN) toolbar(x)
            drawing = false
            return
        }
        val c = cv ?: return
        val by = y - TB
        when (action) {
            DOWN -> {
                drawing = true; lastX = x; lastY = by
                pen.color = colors[cur]; pen.strokeWidth = size
                c.drawPoint(x, by, pen)
            }
            MOVE -> if (drawing) {
                pen.color = colors[cur]; pen.strokeWidth = size
                c.drawLine(lastX, lastY, x, by, pen)
                lastX = x; lastY = by
            }
            UP -> drawing = false
        }
    }

    private fun toolbar(x: Float) {
        for (i in colors.indices) {
            val left = 16f + i * 72f
            if (x in left..(left + 56f)) { cur = i; return }
        }
        for ((i, s) in listOf(5f, 10f, 20f).withIndex()) {
            val cx = 650f + i * 70f
            if (x in (cx - 30f)..(cx + 30f)) { size = s; return }
        }
        if (x in 880f..1008f) bmp?.eraseColor(0xFF0B1220.toInt())
    }

    companion object { private const val TB = 64f }
}
