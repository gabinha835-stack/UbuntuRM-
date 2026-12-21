package com.joyconxr.render

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore

/**
 * Grava a cena em 16:9 (1280x720, 30 fps, H.264, sem áudio) renderizando uma segunda vez, em mono, a partir da cabeça.
 * Tudo roda na thread do GL: [start] precisa ser chamado com o contexto do GLSurfaceView atual, porque o contexto de
 * gravação é criado compartilhando texturas e programas com ele. O arquivo vai para Filmes/Dayly.
 */
class SceneRecorder(private val ctx: Context, val width: Int = 1280, val height: Int = 720, private val fps: Int = 30) {

    private var dpy: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglCtx: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurf: EGLSurface = EGL14.EGL_NO_SURFACE
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var pfd: ParcelFileDescriptor? = null
    private var uri: android.net.Uri? = null
    private var track = -1
    private var muxStarted = false
    private var startNs = 0L
    private var lastNs = 0L
    private val info = MediaCodec.BufferInfo()
    var frames = 0; private set
    var error: String? = null; private set
    val active get() = codec != null && error == null

    fun elapsedMs(): Long = if (startNs == 0L) 0 else (System.nanoTime() - startNs) / 1_000_000L

    fun start(): Boolean {
        try {
            val share = EGL14.eglGetCurrentContext()
            dpy = EGL14.eglGetCurrentDisplay()
            if (share == EGL14.EGL_NO_CONTEXT || dpy == EGL14.EGL_NO_DISPLAY) { error = "Sem contexto GL."; return false }

            val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val input = enc.createInputSurface()
            codec = enc

            val attribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 16, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE
            )
            val cfgs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
            if (!EGL14.eglChooseConfig(dpy, attribs, 0, cfgs, 0, 1, n, 0) || n[0] == 0) { error = "Sem EGLConfig gravável."; release(); return false }
            eglCtx = EGL14.eglCreateContext(dpy, cfgs[0], share, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            if (eglCtx == EGL14.EGL_NO_CONTEXT) { error = "Falha ao criar contexto de gravação."; release(); return false }
            eglSurf = EGL14.eglCreateWindowSurface(dpy, cfgs[0], input, intArrayOf(EGL14.EGL_NONE), 0)
            if (eglSurf == EGL14.EGL_NO_SURFACE) { error = "Falha ao criar a superfície do codificador."; release(); return false }

            val name = "Dayly_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date()) + ".mp4"
            val cv = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Dayly")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val u = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv)
            if (u == null) { error = "Não consegui criar o arquivo em Filmes."; release(); return false }
            uri = u
            val p = ctx.contentResolver.openFileDescriptor(u, "w")
            if (p == null) { error = "Não consegui abrir o arquivo."; release(); return false }
            pfd = p
            muxer = MediaMuxer(p.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            enc.start()
            startNs = System.nanoTime()
            return true
        } catch (e: Throwable) {
            error = e.javaClass.simpleName + ": " + (e.message ?: "")
            release(); return false
        }
    }

    /** true se já passou tempo para o próximo quadro. */
    fun due(): Boolean = active && System.nanoTime() - lastNs >= 1_000_000_000L / fps

    /**
     * Torna o contexto de gravação corrente, chama [draw] (que deve configurar viewport, limpar e desenhar),
     * envia o quadro ao codificador e devolve o contexto original.
     */
    fun frame(draw: () -> Unit) {
        if (!active) return
        val oldDpy = EGL14.eglGetCurrentDisplay()
        val oldCtx = EGL14.eglGetCurrentContext()
        val oldDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
        val oldRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
        try {
            if (!EGL14.eglMakeCurrent(dpy, eglSurf, eglSurf, eglCtx)) { error = "eglMakeCurrent falhou."; return }
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            draw()
            val now = System.nanoTime()
            lastNs = now
            EGLExt.eglPresentationTimeANDROID(dpy, eglSurf, now - startNs)
            EGL14.eglSwapBuffers(dpy, eglSurf)
            frames++
        } catch (e: Throwable) {
            error = e.javaClass.simpleName
        } finally {
            EGL14.eglMakeCurrent(oldDpy, oldDraw, oldRead, oldCtx)
        }
        drain(false)
    }

    private fun drain(end: Boolean) {
        val enc = codec ?: return
        val mux = muxer ?: return
        if (end) try { enc.signalEndOfInputStream() } catch (_: Throwable) {}
        var tries = 0
        while (true) {
            if (end && ++tries > 300) break
            val i = try { enc.dequeueOutputBuffer(info, if (end) 10_000L else 0L) } catch (_: Throwable) { break }
            when {
                i == MediaCodec.INFO_TRY_AGAIN_LATER -> { if (!end) break }
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxStarted) { track = mux.addTrack(enc.outputFormat); mux.start(); muxStarted = true }
                }
                i >= 0 -> {
                    val buf = enc.getOutputBuffer(i)
                    if (buf != null && info.size > 0 && muxStarted && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        mux.writeSampleData(track, buf, info)
                    }
                    enc.releaseOutputBuffer(i, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
            }
        }
    }

    /** Finaliza o MP4 e o publica em Filmes/Dayly. Devolve true se há vídeo gravado. */
    fun stop(): Boolean {
        val ok = active && frames > 0
        try { drain(true) } catch (_: Throwable) {}
        try { if (muxStarted) muxer?.stop() } catch (_: Throwable) {}
        release()
        val u = uri
        if (u != null) {
            try {
                if (ok) ctx.contentResolver.update(u, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                else ctx.contentResolver.delete(u, null, null)
            } catch (_: Throwable) {}
        }
        return ok
    }

    private fun release() {
        try { codec?.stop() } catch (_: Throwable) {}
        try { codec?.release() } catch (_: Throwable) {}
        codec = null
        try { muxer?.release() } catch (_: Throwable) {}
        muxer = null
        try { pfd?.close() } catch (_: Throwable) {}
        pfd = null
        if (eglSurf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, eglSurf)
        if (eglCtx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, eglCtx)
        eglSurf = EGL14.EGL_NO_SURFACE; eglCtx = EGL14.EGL_NO_CONTEXT
    }

    companion object { private const val EGL_RECORDABLE_ANDROID = 0x3142 }
}
