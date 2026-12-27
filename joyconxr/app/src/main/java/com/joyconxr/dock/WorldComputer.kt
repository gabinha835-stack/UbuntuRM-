package com.joyconxr.dock

import android.os.Handler
import android.os.SystemClock

/**
 * Tela do computador que fica no meio da praça do VR Chat. Mostra um [PanelApp] (o painel de salas/códigos)
 * num bitmap 1024x576 desenhado na thread de UI; o renderer só lê a textura e envia o ponteiro.
 */
class WorldComputer(val app: PanelApp, private val ui: Handler) {
    val surface = PanelSurface(DockLayout.WIN_PX_W, DockLayout.WIN_PX_H)

    /** Ligado pelo renderer enquanto o mundo virtual está aberto (fora dele não gasta nada). */
    @Volatile var enabled = false

    private var running = false
    private var last = 0L

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            if (enabled) {
                val now = SystemClock.uptimeMillis()
                val dt = if (last == 0L) 100L else now - last
                last = now
                surface.produce { c -> app.render(c, DockLayout.WIN_PX_W, DockLayout.WIN_PX_H, dt) }
            } else last = 0L
            ui.postDelayed(this, 100)
        }
    }

    fun start() { if (!running) { running = true; ui.post(tick) } }
    fun stop() { running = false; ui.removeCallbacks(tick) }

    fun postPointer(x: Float, y: Float, action: Int) { ui.post { app.onPointer(x, y, action) } }
}
