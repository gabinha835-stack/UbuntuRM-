package com.joyconxr.dock

/** Geometria dos painéis no mundo (metros, convenção GL: X direita, Y cima, -Z à frente) e em pixels. */
object DockLayout {
    class Plane(
        var cx: Float, var cy: Float, var cz: Float,
        val w: Float, val h: Float,
        val pxW: Int, val pxH: Int
    ) {
        private val x0 = cx; private val y0 = cy; private val z0 = cz
        fun reset() { cx = x0; cy = y0; cz = z0 }
    }

    const val WIN_PX_W = 1024
    const val WIN_PX_H = 576
    const val BAR_PX_W = 1024
    const val BAR_PX_H = 192

    val WINDOW = Plane(0f, 0.20f, -1.70f, 1.70f, 0.956f, WIN_PX_W, WIN_PX_H)
    val BAR = Plane(0f, -0.55f, -1.45f, 1.10f, 0.206f, BAR_PX_W, BAR_PX_H)

    /** Devolve janela e barra do dock para a posição original (usado ao recentralizar). */
    fun reset() { WINDOW.reset(); BAR.reset() }
}
