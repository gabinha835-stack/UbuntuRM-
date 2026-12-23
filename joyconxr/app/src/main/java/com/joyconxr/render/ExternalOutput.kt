package com.joyconxr.render

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.view.Surface

/**
 * Saída 16:9 para uma tela externa (TV por HDMI/USB-C ou espelhamento sem fio que aparece como segunda tela).
 * Usa um contexto EGL compartilhado com o renderer; chamar sempre na thread do GL.
 */
class ExternalOutput(private val surface: Surface, val width: Int, val height: Int) {
    private var dpy: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var ctx: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surf: EGLSurface = EGL14.EGL_NO_SURFACE
    private var lastNs = 0L
    var error: String? = null; private set

    /** Maior retângulo 16:9 que cabe na tela (o resto fica preto). */
    val vx: Int; val vy: Int; val vw: Int; val vh: Int
    init {
        var w = width; var h = w * 9 / 16
        if (h > height) { h = height; w = h * 16 / 9 }
        vw = w; vh = h; vx = (width - w) / 2; vy = (height - h) / 2
    }

    fun start(): Boolean {
        try {
            val share = EGL14.eglGetCurrentContext()
            dpy = EGL14.eglGetCurrentDisplay()
            if (share == EGL14.EGL_NO_CONTEXT || dpy == EGL14.EGL_NO_DISPLAY) { error = "Sem contexto GL."; return false }
            val attribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 16, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE
            )
            val cfgs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
            if (!EGL14.eglChooseConfig(dpy, attribs, 0, cfgs, 0, 1, n, 0) || n[0] == 0) { error = "Sem EGLConfig."; return false }
            ctx = EGL14.eglCreateContext(dpy, cfgs[0], share, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            if (ctx == EGL14.EGL_NO_CONTEXT) { error = "Falha ao criar contexto."; return false }
            surf = EGL14.eglCreateWindowSurface(dpy, cfgs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
            if (surf == EGL14.EGL_NO_SURFACE) { error = "Falha ao criar a superfície da TV."; release(); return false }
            return true
        } catch (e: Throwable) { error = e.javaClass.simpleName; release(); return false }
    }

    fun due(fps: Int = 30): Boolean = error == null && System.nanoTime() - lastNs >= 1_000_000_000L / fps

    fun frame(draw: (vx: Int, vy: Int, vw: Int, vh: Int) -> Unit) {
        if (error != null) return
        val oDpy = EGL14.eglGetCurrentDisplay(); val oCtx = EGL14.eglGetCurrentContext()
        val oDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW); val oRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
        try {
            if (!EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) { error = "eglMakeCurrent falhou."; return }
            EGL14.eglSwapInterval(dpy, 0)
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glViewport(0, 0, width, height)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            draw(vx, vy, vw, vh)
            lastNs = System.nanoTime()
            EGL14.eglSwapBuffers(dpy, surf)
        } catch (e: Throwable) { error = e.javaClass.simpleName }
        finally { EGL14.eglMakeCurrent(oDpy, oDraw, oRead, oCtx) }
    }

    fun release() {
        try {
            if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf)
            if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx)
        } catch (_: Throwable) {}
        surf = EGL14.EGL_NO_SURFACE; ctx = EGL14.EGL_NO_CONTEXT
    }
}
