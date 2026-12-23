package com.joyconxr.body

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.text.InputFilter
import android.util.Log
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import android.hardware.usb.UsbDevice
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.herohan.uvcapp.CameraHelper
import com.herohan.uvcapp.ICameraHelper
import com.serenegiant.usb.IFrameCallback
import com.serenegiant.usb.UVCCamera
import com.joyconxr.net.BodyFrame
import com.joyconxr.net.BodyLink
import java.util.concurrent.Executors

/**
 * Dayly Body: usa a câmera DESTE celular para rastrear o corpo inteiro (MediaPipe Pose) e envia a pose, criptografada,
 * para o Dayly em outro celular, pelo mesmo código de pareamento.
 */
class BodyActivity : AppCompatActivity() {

    private lateinit var preview: PreviewView
    private lateinit var overlay: SkeletonView
    private lateinit var status: TextView
    private lateinit var codeBox: EditText
    private lateinit var startBtn: Button
    private val link = BodyLink(sender = true)
    private var landmarker: PoseLandmarker? = null
    private val exec = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    /** 0 = traseira, 1 = frontal, 2 = câmera USB (UVC) */
    private var source = 0
    private val front get() = source == 1
    private lateinit var camBtn: Button
    private lateinit var usbView: SurfaceView
    private var usbHelper: ICameraHelper? = null
    private var usbOpen = false
    @Volatile private var usbMsg = ""
    private var lastUsbMs = 0L
    private var sending = false
    private val frame = BodyFrame()
    private var lastSendMs = 0L
    private var fpsCount = 0
    private var fpsT = 0L
    private var fps = 0
    @Volatile private var lastImgW = 480
    @Volatile private var lastImgH = 640
    @Volatile private var poseSeen = false
    /** Rotação extra (graus, horário) somada à que o CameraX informa; corrige telas/janelas em que ele erra 90°. */
    @Volatile private var extraRot = 0
    private var wrongCount = 0
    @Volatile private var lastValidMs = System.currentTimeMillis()
    private var okCount = 0
    private var locked = false
    private var rotCooldownMs = 0L
    private var useLite = true
    private var useGpu = false
    private lateinit var modelBtn: Button
    /** Rotação já definida (travada com o corpo em pé, ou escolhida no GIRAR): nunca mais gira sozinha. */
    private fun rotDone() = prefs.getBoolean(rotKey() + "_ok", false)
    private var autoSteps = 0
    private fun rotKey() = when (source) { 1 -> "rot_front"; 2 -> "rot_usb"; else -> "rot_back" }

    private lateinit var prefs: android.content.SharedPreferences
    private var firstFrameLogged = false
    private var firstResultLogged = false

    /** Grava a etapa atual em disco (commit síncrono): se o app morrer por falha nativa, sabemos onde. */
    private fun stage(s: String) { try { prefs.edit().putString("stage", s).commit() } catch (_: Throwable) {} }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = getSharedPreferences("body", Context.MODE_PRIVATE)
        val lastCrash = prefs.getString("crash", null)
        val lastStage = prefs.getString("stage", null)
        val diedSilently = prefs.getBoolean("open", false)
        prefs.edit().remove("crash").putBoolean("open", true).putString("stage", "onCreate").commit()
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { prefs.edit().putString("crash", (Log.getStackTraceString(e)).take(3000)).commit() } catch (_: Throwable) {}
            prevHandler?.uncaughtException(t, e)
        }

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FIT_CENTER }
        overlay = SkeletonView(this)
        usbView = SurfaceView(this).apply { visibility = View.GONE }
        root.addView(preview, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        root.addView(usbView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        usbView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) { if (usbOpen) try { usbHelper?.addSurface(h.surface, false) } catch (_: Throwable) {} }
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {}
            override fun surfaceDestroyed(h: SurfaceHolder) { try { usbHelper?.removeSurface(h.surface) } catch (_: Throwable) {} }
        })
        root.addView(overlay, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(0xCC0B1020.toInt()); setPadding(24, 24, 24, 24)
        }
        status = TextView(this).apply { setTextColor(Color.WHITE); textSize = 14f; text = "Digite o código que aparece no app Corpo do Dayly." }
        codeBox = EditText(this).apply {
            hint = "CÓDIGO (8 letras/números)"; setSingleLine(true); setTextColor(Color.WHITE); setHintTextColor(0xFF94A3B8.toInt())
            filters = arrayOf(InputFilter.AllCaps(), InputFilter.LengthFilter(8))
            setText(prefs.getString("code", ""))
        }
        startBtn = Button(this).apply { text = "INICIAR" }
        val flip = Button(this).apply { text = "CÂMERA: TRASEIRA" }
        camBtn = flip
        val rotBtn = Button(this).apply { text = "GIRAR 90°" }
        useLite = prefs.getBoolean("lite", true)
        useGpu = prefs.getBoolean("gpu", false)
        extraRot = prefs.getInt(rotKey(), 0)
        modelBtn = Button(this).apply { text = if (useLite) "MODELO: LEVE" else "MODELO: COMPLETO" }
        val gpuBtn = Button(this).apply { text = if (useGpu) "GPU" else "CPU" }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(startBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(flip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(rotBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(modelBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f))
        row2.addView(gpuBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.7f))
        val tip = TextView(this).apply {
            setTextColor(0xFFB8C4E0.toInt()); textSize = 12f
            text = "Apoie o celular parado a 2–3 m, em pé, mostrando o corpo todo de frente. Boa iluminação."
        }
        panel.addView(status); panel.addView(codeBox); panel.addView(row); panel.addView(row2); panel.addView(tip)
        root.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        setContentView(root)
        if (lastCrash != null || diedSilently) {
            val msg = if (lastCrash != null) "O app fechou com erro:\n$lastCrash" else
                "O app fechou sem mensagem (falha nativa). Última etapa: $lastStage"
            status.text = "Última vez: " + msg.take(700)
            AlertDialog.Builder(this).setTitle("Erro da última execução").setMessage(msg.take(1500))
                .setPositiveButton("Copiar") { _, _ ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("erro", msg))
                }.setNegativeButton("Fechar", null).show()
        }

        startBtn.setOnClickListener {
            if (sending) { stopSending(); return@setOnClickListener }
            val c = codeBox.text.toString().trim().uppercase()
            if (c.length != 8) { status.text = "O código tem 8 caracteres."; return@setOnClickListener }
            prefs.edit().putString("code", c).apply()
            link.start(c); sending = true; startBtn.text = "PARAR"
        }
        flip.setOnClickListener { source = (source + 1) % 3; flip.text = arrayOf("CÂMERA: TRASEIRA", "CÂMERA: FRONTAL", "CÂMERA: USB")[source]; extraRot = prefs.getInt(rotKey(), 0); autoSteps = 0; wrongCount = 0; okCount = 0; locked = false; bindCamera() }
        rotBtn.setOnClickListener {
            extraRot = (extraRot + 90) % 360; prefs.edit().putInt(rotKey(), extraRot).putBoolean(rotKey() + "_ok", true).apply(); wrongCount = 0; okCount = 0; locked = false
            status.text = "Rotação extra: $extraRot°"
        }
        gpuBtn.setOnClickListener {
            useGpu = !useGpu; prefs.edit().putBoolean("gpu", useGpu).apply()
            gpuBtn.text = if (useGpu) "GPU" else "CPU"
            try { landmarker?.close() } catch (_: Throwable) {}
            landmarker = null
            createLandmarker()
            if (landmarker == null && useGpu) { useGpu = false; prefs.edit().putBoolean("gpu", false).apply(); gpuBtn.text = "CPU"; createLandmarker(); status.text = "GPU indisponível neste aparelho; voltei para CPU." }
        }
        modelBtn.setOnClickListener {
            useLite = !useLite; prefs.edit().putBoolean("lite", useLite).apply()
            modelBtn.text = if (useLite) "MODELO: LEVE" else "MODELO: COMPLETO"
            try { landmarker?.close() } catch (_: Throwable) {}
            landmarker = null
            createLandmarker()
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startAll()
        else ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 1)

        overlay.postDelayed(object : Runnable {
            override fun run() {
                val s = if (!sending) "Parado." else "Rede: ${link.status}"
                val p = if (poseSeen) "corpo detectado" else "procurando corpo…"
                val nowT = System.currentTimeMillis()
                if (landmarker != null && !locked && !rotDone() && autoSteps < 4 && nowT - lastValidMs > 3000 && nowT > rotCooldownMs) {
                    // procura a rotação certa no máximo uma volta; depois para (não gira mais sozinho)
                    extraRot = (extraRot + 90) % 360; autoSteps++; rotCooldownMs = nowT + 3000; wrongCount = 0; okCount = 0
                }
                if (landmarker != null) status.text = (if (source == 2) usbMsg + "\n" else "") + "$s\n$p · $fps FPS · giro extra $extraRot°" + (if (locked) " ✓" else "")
                overlay.postDelayed(this, 500)
            }
        }, 500)
    }

    override fun onStop() { super.onStop(); if (source == 2) stopUsb() }
    override fun onStart() { super.onStart(); if (source == 2 && landmarker != null) startUsb() }

    private fun stopSending() { link.stop(); sending = false; startBtn.text = "INICIAR" }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startAll() else status.text = "Sem permissão da câmera."
    }

    private fun startAll() {
        createLandmarker()
        stage("ligando câmera")
        bindCamera()
    }

    private fun createLandmarker() {
        stage("criando MediaPipe Pose")
        try {
            val base = BaseOptions.builder().setModelAssetPath(if (useLite) "pose_landmarker_lite.task" else "pose_landmarker_full.task").setDelegate(if (useGpu) Delegate.GPU else Delegate.CPU).build()
            val opts = PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumPoses(1)
                .setMinPoseDetectionConfidence(0.5f)
                .setMinPosePresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener { r, _ -> onResult(r) }
                .setErrorListener { e -> runOnUiThread { status.text = "Erro MediaPipe: ${e.message}" } }
                .build()
            landmarker = PoseLandmarker.createFromOptions(this, opts)
        } catch (e: Throwable) {
            status.text = "Não consegui iniciar o MediaPipe Pose: ${e.message}"
        }
    }

    private fun bindCamera() {
        if (source == 2) { try { provider?.unbindAll() } catch (_: Throwable) {}; preview.visibility = View.INVISIBLE; usbView.visibility = View.VISIBLE; startUsb(); return }
        stopUsb(); usbView.visibility = View.GONE; preview.visibility = View.VISIBLE
        val fut = ProcessCameraProvider.getInstance(this)
        fut.addListener({
            val p = fut.get(); provider = p
            val pv = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
            val an = ImageAnalysis.Builder()
                .setTargetResolution(Size(480, 640))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            an.setAnalyzer(exec) { img -> analyze(img) }
            p.unbindAll()
            try {
                p.bindToLifecycle(this, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, pv, an)
            } catch (e: Throwable) { status.text = "Câmera: ${e.message}" }
        }, ContextCompat.getMainExecutor(this))
    }

    private var analyzed = 0
    private fun analyze(img: ImageProxy) {
        try {
            val lm = landmarker ?: return
            if (!firstFrameLogged) { firstFrameLogged = true; stage("primeiro quadro da câmera") }
            processBitmap(lm, img.toBitmap(), img.imageInfo.rotationDegrees)
        } catch (_: Throwable) {
        } finally { img.close() }
    }

    /** Gira, mostra a miniatura e envia ao MediaPipe (usado pela câmera do celular e pela USB). */
    private fun processBitmap(lm: PoseLandmarker, src: android.graphics.Bitmap, baseRot: Int) {
        try {
            val rot = ((baseRot + extraRot) % 360 + 360) % 360
            var bmp = src
            // gira nós mesmos: o que o modelo recebe é exatamente o que aparece na miniatura de depuração
            if (rot != 0) {
                val m = android.graphics.Matrix().apply { postRotate(rot.toFloat()) }
                bmp = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
            lastImgW = bmp.width; lastImgH = bmp.height
            if (++analyzed % 6 == 0) overlay.setThumb(android.graphics.Bitmap.createScaledBitmap(bmp, 240, (240f * bmp.height / bmp.width).toInt().coerceAtLeast(1), true))
            lm.detectAsync(BitmapImageBuilder(bmp).build(), System.currentTimeMillis())
        } catch (_: Throwable) {
        }
    }

    // ------------------------------------------------------------------ câmera USB (UVC)
    private fun startUsb() {
        stopUsb()
        usbMsg = "USB: procurando câmera… (conecte por cabo OTG e aceite a permissão)"
        try {
            val h = CameraHelper()
            h.setStateCallback(object : ICameraHelper.StateCallback {
                override fun onAttach(device: UsbDevice) { usbMsg = "USB: câmera encontrada, pedindo permissão…"; try { h.selectDevice(device) } catch (_: Throwable) {} }
                override fun onDeviceOpen(device: UsbDevice, isFirstOpen: Boolean) { try { h.openCamera() } catch (e: Throwable) { usbMsg = "USB: falha ao abrir (${e.message})" } }
                override fun onCameraOpen(device: UsbDevice) {
                    try {
                        h.startPreview()
                        usbOpen = true
                        runOnUiThread { val sf = usbView.holder.surface; if (sf != null && sf.isValid) try { h.addSurface(sf, false) } catch (_: Throwable) {} }
                        val sz = h.previewSize
                        usbMsg = "USB: ligada (" + (sz?.let { "${it.width}x${it.height}" } ?: "?") + ")"
                        h.setFrameCallback(IFrameCallback { buf -> onUsbFrame(h, buf) }, UVCCamera.PIXEL_FORMAT_RGBX)
                    } catch (e: Throwable) { usbMsg = "USB: falha no preview (${e.message})" }
                }
                override fun onCameraClose(device: UsbDevice) { usbOpen = false }
                override fun onDeviceClose(device: UsbDevice) { usbOpen = false }
                override fun onDetach(device: UsbDevice) { usbOpen = false; usbMsg = "USB: câmera desconectada." }
                override fun onCancel(device: UsbDevice) { usbMsg = "USB: permissão negada." }
            })
            usbHelper = h
            try { h.deviceList?.firstOrNull()?.let { h.selectDevice(it) } } catch (_: Throwable) {}
        } catch (e: Throwable) { usbMsg = "USB indisponível: ${e.message}" }
    }

    private fun stopUsb() {
        usbOpen = false
        try { usbHelper?.release() } catch (_: Throwable) {}
        usbHelper = null
    }

    private fun onUsbFrame(h: ICameraHelper, buf: java.nio.ByteBuffer) {
        val now = System.currentTimeMillis()
        if (now - lastUsbMs < 50) return           // até ~20 quadros/s
        lastUsbMs = now
        val lm = landmarker ?: return
        try {
            val sz = h.previewSize ?: return
            if (buf.remaining() < sz.width * sz.height * 4) return
            val bmp = android.graphics.Bitmap.createBitmap(sz.width, sz.height, android.graphics.Bitmap.Config.ARGB_8888)
            buf.rewind(); bmp.copyPixelsFromBuffer(buf)
            bmp.setHasAlpha(false)
            if (!firstFrameLogged) { firstFrameLogged = true; stage("primeiro quadro da câmera USB") }
            processBitmap(lm, bmp, 0)
        } catch (_: Throwable) {}
    }

    private fun onResult(r: PoseLandmarkerResult) {
        try { onResultSafe(r) } catch (_: Throwable) {}
    }

    private fun onResultSafe(r: PoseLandmarkerResult) {
        if (!firstResultLogged) { firstResultLogged = true; stage("primeiro resultado do MediaPipe") }
        val lms = r.landmarks().firstOrNull()
        val wl = r.worldLandmarks().firstOrNull()
        if (lms == null || wl == null || lms.size < BodyFrame.N || wl.size < BodyFrame.N) { poseSeen = false; overlay.set(null, lastImgW, lastImgH, front); return }
        fun v(i: Int) = lms[i].visibility().orElse(0f)
        // descarta "corpos fantasma": exige os dois ombros bem visíveis e mais um ponto de apoio (nariz ou quadris)
        if (v(11) < 0.5f || v(12) < 0.5f || (v(0) < 0.5f && (v(23) < 0.5f || v(24) < 0.5f))) {
            poseSeen = false; overlay.set(null, lastImgW, lastImgH, front); return
        }
        poseSeen = true; lastValidMs = System.currentTimeMillis()
        checkUpright(lms)
        val pts = FloatArray(BodyFrame.N * 2) { if (it % 2 == 0) lms[it / 2].x() else lms[it / 2].y() }
        overlay.set(pts, lastImgW, lastImgH, front)
        fpsCount++
        val now = System.currentTimeMillis()
        if (now - fpsT >= 1000) { fps = fpsCount; fpsCount = 0; fpsT = now }
        if (!sending) return
        lastSendMs = now
        // MediaPipe: x direita da imagem, y para BAIXO, z cresce para longe da câmera. Pessoa de frente para a câmera:
        // a direita DELA é a esquerda da imagem. Espaço do Dayly: X direita da pessoa, Y cima, frente = -Z.
        for (k in 0 until BodyFrame.N) {
            frame.p[k * 3] = -wl[k].x(); frame.p[k * 3 + 1] = -wl[k].y(); frame.p[k * 3 + 2] = wl[k].z()
            frame.vis[k] = lms[k].visibility().orElse(0f)
        }
        link.send(frame)
    }

    /**
     * Confere se o tronco está na vertical (ombros acima dos quadris). Se aparece deitado/de cabeça para baixo por
     * vários quadros seguidos, a rotação está errada: soma a correção (múltiplo de 90°) e guarda.
     */
    private fun checkUpright(lms: List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>) {
        if (rotDone()) return
        fun v(i: Int) = lms[i].visibility().orElse(0f)
        if (v(11) < 0.5f || v(12) < 0.5f || v(23) < 0.5f || v(24) < 0.5f) return
        val w = lastImgW.toFloat(); val h = lastImgH.toFloat()
        val ux = ((lms[11].x() + lms[12].x()) / 2f - (lms[23].x() + lms[24].x()) / 2f) * w
        val uy = -((lms[11].y() + lms[12].y()) / 2f - (lms[23].y() + lms[24].y()) / 2f) * h
        val theta = Math.toDegrees(Math.atan2(uy.toDouble(), ux.toDouble())).toFloat()
        var d = theta - 90f
        while (d > 180f) d -= 360f; while (d < -180f) d += 360f
        val snapped = Math.round(d / 90f) * 90
        val now = System.currentTimeMillis()
        if (snapped == 0 && Math.abs(d) < 35f) {
            wrongCount = 0
            if (!locked && ++okCount >= 15) { locked = true; autoSteps = 0; prefs.edit().putInt(rotKey(), extraRot).putBoolean(rotKey() + "_ok", true).apply() }
            return
        }
        if (Math.abs(d - snapped) > 35f) { wrongCount = 0; return }
        okCount = 0; locked = false
        if (now < rotCooldownMs) return
        if (++wrongCount >= 10) {
            extraRot = ((extraRot + snapped) % 360 + 360) % 360
            prefs.edit().putInt(rotKey(), extraRot).apply()
            wrongCount = 0; rotCooldownMs = now + 2000
            runOnUiThread { status.text = "Rotação ajustada automaticamente ($extraRot°)" }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) prefs.edit().putBoolean("open", false).putString("stage", "fechado normalmente").commit()
        link.stop(); stopUsb(); try { provider?.unbindAll() } catch (_: Throwable) {}
        try { landmarker?.close() } catch (_: Throwable) {}
        exec.shutdown()
    }

    /** Desenha o esqueleto sobre a imagem (que está em FIT_CENTER). */
    private class SkeletonView(ctx: Context) : View(ctx) {
        @Volatile private var pts: FloatArray? = null
        private var iw = 480; private var ih = 640; private var mirror = false
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 6f; color = 0xFF22D3EE.toInt() }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFACC15.toInt() }
        fun set(p: FloatArray?, w: Int, h: Int, front: Boolean) { pts = p; iw = w; ih = h; mirror = front; postInvalidate() }
        @Volatile private var thumb: android.graphics.Bitmap? = null
        fun setThumb(b: android.graphics.Bitmap) { thumb = b; postInvalidate() }
        private val thumbPaint = Paint().apply { color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f }
        private val bones = arrayOf(
            intArrayOf(11, 12), intArrayOf(11, 13), intArrayOf(13, 15), intArrayOf(12, 14), intArrayOf(14, 16),
            intArrayOf(11, 23), intArrayOf(12, 24), intArrayOf(23, 24), intArrayOf(23, 25), intArrayOf(25, 27),
            intArrayOf(24, 26), intArrayOf(26, 28), intArrayOf(27, 31), intArrayOf(28, 32), intArrayOf(0, 11), intArrayOf(0, 12)
        )
        override fun onDraw(c: Canvas) {
            // miniatura = exatamente a imagem que o modelo recebe (depuração de rotação)
            thumb?.let { t ->
                val tw = minOf(width * 0.4f, 360f); val th = tw * t.height / t.width
                val r = android.graphics.RectF(8f, 8f, 8f + tw, 8f + th)
                c.drawBitmap(t, null, r, null); c.drawRect(r, thumbPaint)
                pts?.let { q ->
                    for (b in bones) c.drawLine(8f + q[b[0] * 2] * tw, 8f + q[b[0] * 2 + 1] * th, 8f + q[b[1] * 2] * tw, 8f + q[b[1] * 2 + 1] * th, paint)
                }
            }
            val p = pts ?: return
            val sc = minOf(width.toFloat() / iw, height.toFloat() / ih)
            val ox = (width - iw * sc) / 2f; val oy = (height - ih * sc) / 2f
            fun X(i: Int): Float { val x = if (mirror) 1f - p[i * 2] else p[i * 2]; return ox + x * iw * sc }
            fun Y(i: Int): Float = oy + p[i * 2 + 1] * ih * sc
            for (b in bones) c.drawLine(X(b[0]), Y(b[0]), X(b[1]), Y(b[1]), paint)
            for (i in 0 until 33) c.drawCircle(X(i), Y(i), 6f, dot)
        }
    }
}
