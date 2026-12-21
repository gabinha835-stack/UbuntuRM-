package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.joyconxr.dock.PanelApp
import com.joyconxr.vision.AuraFrame

/** Câmera com a aura neon ciano nas mãos. Liga o rastreio de mãos enquanto está aberto. */
class HandsApp(
    private val frame: AuraFrame,
    private val status: () -> String,
    private val onOpen: () -> Unit,
    private val onClose: () -> Unit
) : PanelApp("hands", "Mãos", 0xFF00E5FF.toInt(), "M") {

    override val renderIntervalMs: Long = 50L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()
    private val dst = Rect()

    override fun onStart() = onOpen()
    override fun onStop() = onClose()

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(Color.BLACK)
        var drawn = false
        synchronized(frame.lock) {
            val b = frame.bmp
            if (b != null) {
                // preenche a janela cortando o excesso (como object-fit: cover)
                val sa = b.width.toFloat() / b.height; val da = w.toFloat() / h
                if (sa > da) { val nw = (b.height * da).toInt(); src.set((b.width - nw) / 2, 0, (b.width + nw) / 2, b.height) }
                else { val nh = (b.width / da).toInt(); src.set(0, (b.height - nh) / 2, b.width, (b.height + nh) / 2) }
                dst.set(0, 0, w, h)
                c.drawBitmap(b, src, dst, p)
                drawn = true
            }
        }
        p.color = if (drawn) 0xFF00E5FF.toInt() else 0xFFB8C4E0.toInt()
        p.textAlign = Paint.Align.LEFT; p.textSize = 26f; p.isFakeBoldText = true
        c.drawText(status(), 24f, h - 24f, p)
        p.isFakeBoldText = false
    }
}
