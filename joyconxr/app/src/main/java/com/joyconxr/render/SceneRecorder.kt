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
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.nio.ByteBuffer

/**
 * Grava a cena em 16:9 (1280x720, 30 fps, H.264, sem áudio) renderizando uma segunda vez, em mono, a partir da cabeça.
 * Tudo roda na thread do GL: [start] precisa ser chamado com o contexto do GLSurfaceView atual, porque o contexto de
 * gravação é criado compartilhando texturas e programas com ele. O arquivo vai para Filmes/Dayly.
 */
class SceneRecorder(private val ctx: Context, private val wantAudio: Boolean = false, val width: Int = 1280, val height: Int = 720, private val fps: Int = 30) {

    private var dpy: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglCtx: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurf: EGLSurface = EGL14.EGL_NO_SURFACE
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var pfd: ParcelFileDescriptor? = null
    private var uri: android.net.Uri? = null
    private var track = -1
    private var audioTrack = -1
    private var muxStarted = false
    private val muxLock = Any()
    private class Pending(val audio: Boolean, val data: ByteBuffer, val info: MediaCodec.BufferInfo)
    private val pending = ArrayList<Pending>()
    /** Há faixa de áudio neste vídeo? (microfone liberado e iniciado) */
    @Volatile var hasAudio = false; private set
    /** Microfone mudo: continua gravando a faixa, mas com silêncio. */
    @Volatile var muted = false
    private var audioRec: AudioRecord? = null
    private var audioEnc: MediaCodec? = null
    private var audioThread: Thread? = null
    @Volatile private var audioRun = false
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
            if (wantAudio) hasAudio = setupAudio()
            enc.start()
            startNs = System.nanoTime()
            if (hasAudio) startAudioThread()
            return true
        } catch (e: Throwable) {
            error = e.javaClass.simpleName + ": " + (e.message ?: "")
            release(); return false
        }
    }

    // ------------------------------------------------------------------ áudio (microfone -> AAC)
    private val SR = 44100

    private fun setupAudio(): Boolean {
        return try {
            val min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0) return false
            val rec = AudioRecord(MediaRecorder.AudioSource.MIC, SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 4)
            if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
            val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SR, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val e = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            e.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            audioRec = rec; audioEnc = e
            true
        } catch (_: Throwable) { try { audioRec?.release() } catch (_: Throwable) {}; audioRec = null; audioEnc = null; false }
    }

    private fun startAudioThread() {
        val rec = audioRec ?: return; val enc = audioEnc ?: return
        audioRun = true
        audioThread = Thread({
            val ainfo = MediaCodec.BufferInfo()
            val buf = ByteArray(2048)
            var samples = 0L
            try {
                enc.start(); rec.startRecording()
                var eosSent = false
                while (true) {
                    val running = audioRun
                    if (running || !eosSent) {
                        val ii = enc.dequeueInputBuffer(10_000L)
                        if (ii >= 0) {
                            val ib = enc.getInputBuffer(ii)!!
                            ib.clear()
                            val ptsUs = samples * 1_000_000L / SR
                            if (running) {
                                val n = rec.read(buf, 0, buf.size)
                                if (n > 0) {
                                    if (muted) java.util.Arrays.fill(buf, 0, n, 0)
                                    ib.put(buf, 0, n)
                                    enc.queueInputBuffer(ii, 0, n, ptsUs, 0)
                                    samples += n / 2
                                } else enc.queueInputBuffer(ii, 0, 0, ptsUs, 0)
                            } else {
                                enc.queueInputBuffer(ii, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM); eosSent = true
                            }
                        }
                    }
                    var out = true
                    while (out) {
                        val oi = enc.dequeueOutputBuffer(ainfo, 0L)
                        when {
                            oi == MediaCodec.INFO_TRY_AGAIN_LATER -> out = false
                            oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> synchronized(muxLock) {
                                if (audioTrack < 0) { audioTrack = muxer!!.addTrack(enc.outputFormat); maybeStartMux() }
                            }
                            oi >= 0 -> {
                                val ob = enc.getOutputBuffer(oi)
                                if (ob != null && ainfo.size > 0 && (ainfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                    ob.position(ainfo.offset); ob.limit(ainfo.offset + ainfo.size)
                                    writeSample(true, ob, ainfo)
                                }
                                enc.releaseOutputBuffer(oi, false)
                                if ((ainfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return@Thread
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }, "rec-audio").apply { isDaemon = true; start() }
    }

    private fun stopAudio() {
        audioRun = false
        try { audioThread?.join(2500) } catch (_: Throwable) {}
        audioThread = null
        try { audioRec?.stop() } catch (_: Throwable) {}
        try { audioRec?.release() } catch (_: Throwable) {}
        try { audioEnc?.stop() } catch (_: Throwable) {}
        try { audioEnc?.release() } catch (_: Throwable) {}
        audioRec = null; audioEnc = null
    }

    /** Inicia o muxer quando todas as faixas esperadas já existem e descarrega o que ficou esperando. */
    private fun maybeStartMux() {
        if (muxStarted || track < 0 || (hasAudio && audioTrack < 0)) return
        muxer!!.start(); muxStarted = true
        for (p in pending) muxer!!.writeSampleData(if (p.audio) audioTrack else track, p.data, p.info)
        pending.clear()
    }

    private fun writeSample(audio: Boolean, buf: ByteBuffer, info: MediaCodec.BufferInfo) {
        synchronized(muxLock) {
            val mux = muxer ?: return
            if (muxStarted) { mux.writeSampleData(if (audio) audioTrack else track, buf, info); return }
            if (pending.size > 900) return
            val copy = ByteBuffer.allocate(info.size).also { it.put(buf); it.flip() }
            val bi = MediaCodec.BufferInfo().also { it.set(0, info.size, info.presentationTimeUs, info.flags) }
            pending.add(Pending(audio, copy, bi))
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
                    synchronized(muxLock) { if (track < 0) { track = mux.addTrack(enc.outputFormat); maybeStartMux() } }
                }
                i >= 0 -> {
                    val buf = enc.getOutputBuffer(i)
                    if (buf != null && info.size > 0 && track >= 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        writeSample(false, buf, info)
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
        stopAudio()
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
        stopAudio()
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
