package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp

/** Gravador próprio: grava o que você vê, em 16:9, como MP4 em Filmes/Dayly (sem áudio). */
class RecorderApp(
    private val isRecording: () -> Boolean,
    private val elapsedMs: () -> Long,
    private val lastMessage: () -> String,
    private val onToggle: () -> Unit
) : PanelApp("recorder", "Gravar", 0xFFEF4444.toInt(), "●") {

    override val renderIntervalMs: Long = 200L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val btn = RectF(312f, 300f, 712f, 420f)
    private var hover = false

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt())
        p.textAlign = Paint.Align.LEFT; p.isFakeBoldText = true; p.textSize = 40f; p.color = Color.WHITE
        c.drawText("Gravador 16:9", 28f, 56f, p); p.isFakeBoldText = false
        p.textSize = 22f; p.color = 0xFFB8C4E0.toInt()
        c.drawText("Grava a cena como você vê (inclui dock, mãos, avatares e câmera) em 1280x720, 30 fps.", 28f, 100f, p)
        c.drawText("Sem áudio. O vídeo vai para a galeria, pasta Filmes/Dayly.", 28f, 132f, p)
        val rec = isRecording()
        if (rec) {
            val s = elapsedMs() / 1000
            p.color = 0xFFEF4444.toInt(); p.textSize = 72f; p.isFakeBoldText = true
            centerText(c, "● %02d:%02d".format(s / 60, s % 60), w / 2f, 220f, p); p.isFakeBoldText = false
        }
        p.color = if (rec) 0xFF334155.toInt() else 0xFFDC2626.toInt()
        c.drawRoundRect(btn, 28f, 28f, p)
        if (hover) { p.color = 0x33FFFFFF; c.drawRoundRect(btn, 28f, 28f, p) }
        p.color = Color.WHITE; p.textSize = 36f; p.isFakeBoldText = true
        centerText(c, if (rec) "■  PARAR" else "●  GRAVAR", btn.centerX(), btn.centerY(), p); p.isFakeBoldText = false
        val m = lastMessage()
        if (m.isNotEmpty()) { p.textSize = 22f; p.color = 0xFF86EFAC.toInt(); centerText(c, m.take(80), w / 2f, 480f, p) }
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        hover = btn.contains(x, y)
        if (action == DOWN && hover) onToggle()
    }
}
