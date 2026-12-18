package com.joyconxr.dock

import android.graphics.Canvas
import android.graphics.Paint

/**
 * App que desenha numa janela 2D (1024x576) mostrada no dock 3D.
 * Tudo roda na thread de UI: [render], [onPointer] e [onScroll] nunca são concorrentes.
 */
abstract class PanelApp(
    val id: String,
    val name: String,
    val iconColor: Int,
    /** Letra/símbolo curto do ícone (sem emoji: nem toda fonte tem). */
    val glyph: String
) {
    open val renderIntervalMs: Long = 66L

    open fun onStart() {}
    open fun onStop() {}
    /** Chamado ao fechar o app inteiro (Activity destruída). */
    open fun release() {}

    abstract fun render(c: Canvas, w: Int, h: Int, dtMs: Long)

    /** [x], [y] em pixels da janela; [action] = DOWN/UP/MOVE (botão pressionado) ou HOVER (sem botão). */
    open fun onPointer(x: Float, y: Float, action: Int) {}

    /** Rolagem pelo analógico; positivo = conteúdo sobe. */
    open fun onScroll(dy: Float) {}

    companion object {
        const val DOWN = 0
        const val UP = 1
        const val MOVE = 2
        const val HOVER = 3

        fun centerText(c: Canvas, text: String, cx: Float, cy: Float, p: Paint) {
            val old = p.textAlign
            p.textAlign = Paint.Align.CENTER
            c.drawText(text, cx, cy - (p.ascent() + p.descent()) / 2f, p)
            p.textAlign = old
        }
    }
}
