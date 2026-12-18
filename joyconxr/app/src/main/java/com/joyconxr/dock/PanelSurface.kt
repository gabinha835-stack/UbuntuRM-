package com.joyconxr.dock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PorterDuff

/**
 * Bitmap com buffer duplo: a thread de UI desenha ([produce]) e a thread do OpenGL
 * envia para a textura ([consume]) sem se pisarem.
 */
class PanelSurface(val width: Int, val height: Int) {
    private val bmps = arrayOf(
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888),
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    )
    private val canvases = arrayOf(Canvas(bmps[0]), Canvas(bmps[1]))
    private val lock = Any()
    private var drawIdx = 0
    private var readyIdx = -1
    private var dirty = false

    fun produce(block: (Canvas) -> Unit) {
        val c = canvases[drawIdx]
        c.drawColor(0, PorterDuff.Mode.CLEAR)
        block(c)
        synchronized(lock) {
            readyIdx = drawIdx
            drawIdx = 1 - drawIdx
            dirty = true
        }
    }

    fun consume(upload: (Bitmap) -> Unit) {
        synchronized(lock) {
            if (!dirty || readyIdx < 0) return
            dirty = false
            upload(bmps[readyIdx])
        }
    }
}
