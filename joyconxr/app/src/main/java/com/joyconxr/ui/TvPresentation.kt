package com.joyconxr.ui

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager

/**
 * Janela na segunda tela (TV/monitor/cast que aparece como tela extra). O celular continua no modo VR Box;
 * só a TV recebe a imagem 16:9 renderizada pelo [com.joyconxr.render.ExternalOutput].
 */
class TvPresentation(ctx: Context, display: Display,
                     private val onSurface: (android.view.Surface?, Int, Int) -> Unit) : Presentation(ctx, display) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val sv = SurfaceView(context)
        sv.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) {}
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { onSurface(h.surface, w, hh) }
            override fun surfaceDestroyed(h: SurfaceHolder) { onSurface(null, 0, 0) }
        })
        setContentView(sv)
    }

    companion object {
        fun findDisplay(ctx: Context): Display? {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            return dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
        }
    }
}
