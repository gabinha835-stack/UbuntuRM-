package com.joyconxr

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.joyconxr.bluetooth.BluetoothManager
import com.joyconxr.bluetooth.HidrawTransport
import com.joyconxr.bluetooth.JoyConButtons
import com.joyconxr.bluetooth.JoyConSide
import com.joyconxr.bluetooth.UdpBridgeHub
import com.joyconxr.core.Quaternion
import com.joyconxr.core.Vec3
import com.joyconxr.dock.Dock
import com.joyconxr.dock.apps.BrowserApp
import com.joyconxr.dock.apps.ClockApp
import com.joyconxr.dock.apps.ColorsApp
import com.joyconxr.dock.apps.ModelsApp
import com.joyconxr.dock.apps.PaintApp
import com.joyconxr.dock.apps.PongApp
import com.joyconxr.dock.apps.CfgItem
import com.joyconxr.dock.apps.SaberApp
import com.joyconxr.dock.apps.SettingsApp
import com.joyconxr.bluetooth.JoyConTransport
import com.joyconxr.render.ControllerModels
import com.joyconxr.render.GlbModel
import com.joyconxr.render.VRRenderer
import com.joyconxr.sensors.AxisCalibration
import com.joyconxr.sensors.DigitalGyro
import com.joyconxr.sensors.JoyConSensorManager
import com.joyconxr.tracking.Anchor
import com.joyconxr.tracking.CalStep
import com.joyconxr.tracking.CalibrationManager
import com.joyconxr.tracking.CameraModel
import com.joyconxr.tracking.HandPose
import com.joyconxr.tracking.MotionTrackingEngine
import com.joyconxr.tracking.PositionQuality
import com.joyconxr.tracking.TrackingMode
import com.joyconxr.input.GamepadInput
import com.joyconxr.shizuku.ShizukuHelper
import com.joyconxr.vision.ArucoTrackingEngine
import com.joyconxr.vision.SimpleMarkerEngine
import com.joyconxr.vision.CameraFrameSource
import com.joyconxr.vision.ColorSampler
import com.joyconxr.vision.ColorTrackingEngine
import com.joyconxr.vision.HsvRange
import com.joyconxr.vision.HandTrackingEngine
import com.joyconxr.vision.JoyConColor
import com.joyconxr.vision.JoyConColors
import com.joyconxr.vision.TrackedBlob
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2

class MainActivity : AppCompatActivity(), SensorEventListener {

    enum class Source(val label: String) {
        NONE("NENHUMA"), ROOT("ROOT"), UDP("PONTE UDP")
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var calib: CalibrationManager
    private lateinit var glView: GLSurfaceView
    private lateinit var hud: TextView
    private lateinit var preview: ImageView
    private lateinit var overlay: FrameLayout
    private val renderer = VRRenderer()
    private lateinit var rootLayout: FrameLayout
    private var dock: Dock? = null
    private var touchDownAt = 0L

    private lateinit var btManager: BluetoothManager
    private lateinit var trackerL: ColorTrackingEngine
    private lateinit var trackerR: ColorTrackingEngine
    private var cameraSource: CameraFrameSource? = null
    private var openCvOk = false
    private val cfgItems = ArrayList<CfgItem>()
    private var aruco: ArucoTrackingEngine? = null
    private var simpleMarker: SimpleMarkerEngine? = null
    @Volatile private var simpleEnabled = true
    @Volatile private var arucoEnabled = true
    @Volatile private var colorEnabled = false   // padrão: marcador ArUco ligado, cor desligada
    @Volatile private var arucoBlobL: TrackedBlob? = null
    @Volatile private var arucoBlobR: TrackedBlob? = null
    private val markerQ = arrayOfNulls<com.joyconxr.core.Quaternion>(2)
    private var handTracker: HandTrackingEngine? = null
    @Volatile private var handBlobL: TrackedBlob? = null
    @Volatile private var handBlobR: TrackedBlob? = null
    @Volatile private var handTrackingEnabled = false

    private val engine = MotionTrackingEngine(CameraModel(65f, 640, 480, 0.10f))
    @Volatile private var camModel: CameraModel? = null
    @Volatile private var blobL: TrackedBlob? = null
    @Volatile private var blobR: TrackedBlob? = null
    @Volatile private var lastPoses: Pair<HandPose, HandPose>? = null
    private val pendingCapture = AtomicInteger(-1)
    private var frameCount = 0
    private var previewMat: Mat? = null
    private var previewBmp: Bitmap? = null
    private var fovDeg = 65f

    private var source = Source.NONE
    private var hub: UdpBridgeHub? = null
    private lateinit var gamepad: GamepadInput
    private var sensorL: JoyConSensorManager? = null
    private var sensorR: JoyConSensorManager? = null

    // cabeça (rotation vector do celular)
    private lateinit var sm: SensorManager
    private var digitalGyro: DigitalGyro? = null
    private var forceDigital = false
    private var headMode = "—"
    private val rIn = FloatArray(16)
    private val rOut = FloatArray(16)
    private val rCol = FloatArray(16)
    private val headGl = FloatArray(16)
    private var headYaw0Deg = 0f
    private val enuToGl = FloatArray(16).also {
        it[0] = 1f; it[6] = -1f; it[9] = 1f; it[15] = 1f
    }

    // testes da calibração
    private var testStep: CalStep? = null

    // modelo do controle digital (índice em ControllerModels.entries) por lado
    private val modelIdx = intArrayOf(0, 0)
    private val modelCache = HashMap<String, GlbModel>()

    // calibração de eixos em duas poses
    private var axisPhase = 0
    private var axisFlat: Array<Vec3>? = null
    private var baseL: Quaternion? = null
    private var baseR: Quaternion? = null

    private val ui = Handler(Looper.getMainLooper())
    private val hudTick = object : Runnable {
        override fun run() {
            updateHud()
            ui.postDelayed(this, 100)
        }
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        startCamera()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        prefs = getSharedPreferences("joyconxr", Context.MODE_PRIVATE)
        calib = CalibrationManager(prefs)
        btManager = BluetoothManager(this)
        source = Source.values().getOrElse(prefs.getInt("source", 0)) { Source.NONE }
        forceDigital = prefs.getBoolean("forceDigital", false)
        arucoEnabled = prefs.getBoolean("arucoEnabled", true)
        colorEnabled = prefs.getBoolean("colorEnabled", false)
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        Matrix.setIdentityM(headGl, 0)

        openCvOk = OpenCVLoader.initLocal()
        if (openCvOk) {
            trackerL = ColorTrackingEngine(calib.leftRange)
            trackerR = ColorTrackingEngine(calib.rightRange)
        }
        simpleMarker = try { SimpleMarkerEngine(prefs.getInt("arucoMm", 50) / 1000f) } catch (e: Throwable) { null }
        simpleEnabled = prefs.getBoolean("simpleEnabled", true)
        aruco = try { ArucoTrackingEngine(prefs.getInt("arucoMm", 50) / 1000f) } catch (e: Throwable) { toast("ArUco indisponível: ${e.javaClass.simpleName}"); null }
        handTracker = try {
            HandTrackingEngine(this)
        } catch (e: Throwable) {
            toast("Hand tracking indisponível; o Dayly vai iniciar sem ele.")
            null
        }
        fovDeg = CameraFrameSource.horizontalFovDeg(this)

        gamepad = GamepadInput(this)
        buildUi()

        val dk = Dock(
            listOf(
                ModelsApp(
                    ControllerModels.entries.map { it.name },
                    { side -> modelIdx[side] },
                    { side, idx -> applyModel(side, idx) }
                ),
                SettingsApp(cfgItems, listOf("Rastreio", "Calibração", "Entrada", "Tela")),
                SaberApp(
                    renderer.game,
                    { bpm -> renderer.game.requestStart(bpm); dock?.visible = false },
                    { renderer.game.requestStop() }
                ),
                ColorsApp({ side -> calib.presetIdx[side] }, { side, idx -> applyPreset(side, idx) }),
                BrowserApp(this, rootLayout),
                PaintApp(),
                ClockApp(),
                PongApp()
            ),
            ui
        )
        dock = dk
        renderer.dock = dk
        dk.start()
        applyStoredColors()
        applyStoredModels()

        renderer.poseProvider = {
            camModel?.let { if (it != engine.camera) engine.camera = it }
            val aL = arucoBlobL; val aR = arucoBlobR
            val raw = engine.update(
                SystemClock.uptimeMillis(), sensorL?.state, sensorR?.state,
                aL ?: blobL ?: handBlobL, aR ?: blobR ?: handBlobR
            )
            val poses = Pair(withMarkerRotation(raw.first, aL, 0), withMarkerRotation(raw.second, aR, 1))
            val merged = if (gamepad.connected) Pair(
                poses.first.copy(
                    buttons = JoyConButtons(poses.first.buttons.raw or gamepad.buttonsLeft().raw),
                    stick = if (gamepad.stickLeft() != Pair(0f, 0f)) gamepad.stickLeft() else poses.first.stick
                ),
                poses.second.copy(
                    buttons = JoyConButtons(poses.second.buttons.raw or gamepad.buttonsRight().raw),
                    stick = if (gamepad.stickRight() != Pair(0f, 0f)) gamepad.stickRight() else poses.second.stick
                )
            ) else poses
            lastPoses = merged
            merged
        }

        val needed = ArrayList<String>()
        needed += Manifest.permission.CAMERA
        if (Build.VERSION.SDK_INT >= 31) needed += Manifest.permission.BLUETOOTH_CONNECT
        val missing = needed.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) startCamera() else permLauncher.launch(missing.toTypedArray())

        startSource()
    }

    // ------------------------------------------------------------------ UI

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = FrameLayout(this)
        rootLayout = root
        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        touchDownAt = SystemClock.uptimeMillis()
                        renderer.tapDown = true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        renderer.tapDown = false
                        if (renderer.stereo && SystemClock.uptimeMillis() - touchDownAt > 800) setStereo(false)
                    }
                }
                true
            }
        }
        root.addView(glView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        overlay = FrameLayout(this)
        hud = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(0x99000000.toInt())
            textSize = 11f
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        overlay.addView(hud, FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.62f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))

        preview = ImageView(this).apply { setBackgroundColor(0x99000000.toInt()) }
        overlay.addView(preview, FrameLayout.LayoutParams(dp(160), dp(120), Gravity.BOTTOM or Gravity.END).also {
            it.bottomMargin = dp(52)
        })

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun cfg(group: String, label: String, onClick: (CfgItem) -> Unit) {
            cfgItems += CfgItem(group, label, onClick)
        }
        fun btn(label: String, onClick: (Button) -> Unit): Button = Button(this).apply {
            text = label
            textSize = 11f
            isAllCaps = false
            minWidth = 0; minimumWidth = 0
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener { onClick(this) }
            bar.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)))
        }

        cfg("Calibração", "◀") { calib.back() }
        cfg("Calibração", "▶") {
            if (!calib.next()) toast("Passo ainda não cumprido.")
            else if (calib.done) toast("Calibração concluída.")
        }
        cfg("Rastreio", "MÃO: OFF") { b ->
            handTrackingEnabled = !handTrackingEnabled && handTracker != null
            if (!handTrackingEnabled) { handBlobL = null; handBlobR = null }
            b.text = if (handTrackingEnabled) "MÃO: ON" else "MÃO: OFF"
            if (handTracker == null) toast("MediaPipe não foi inicializado; use o rastreio por cor.")
        }
        cfg("Rastreio", "AMBIENTE: OFF") { b ->
            if (!openCvOk) { toast("OpenCV indisponível."); return@cfg }
            if (trackerL.hasBackground || trackerR.hasBackground) {
                trackerL.clearBackground(); trackerR.clearBackground()
                b.text = "AMBIENTE: OFF"; toast("Ambiente esquecido.")
            } else {
                trackerL.learnBackground(); trackerR.learnBackground()
                b.text = "AMBIENTE: ON"
                toast("Ambiente memorizado. Tire os Joy-Cons da imagem ao tocar; objetos dessa cor serão ignorados.")
            }
        }
        cfg("Rastreio", "COR ESQ") { pendingCapture.set(0) }
        cfg("Rastreio", "COR DIR") { pendingCapture.set(1) }
        cfg("Tela", "PRESET ESQ") { showPresetDialog(0) }
        cfg("Tela", "PRESET DIR") { showPresetDialog(1) }
        btn("DOCK") { dock?.toggle() }
        cfg("Entrada", "CABEÇA: ${if (forceDigital) "DIGITAL" else "AUTO"}") { b ->
            forceDigital = !forceDigital
            prefs.edit().putBoolean("forceDigital", forceDigital).apply()
            b.text = if (forceDigital) "CABEÇA: DIGITAL" else "CABEÇA: AUTO"
            startHeadSensors()
            toast("Cabeça: $headMode")
        }
        cfg("Rastreio", "COR: ${if (colorEnabled) "ON" else "OFF"}") { b ->
            colorEnabled = !colorEnabled
            prefs.edit().putBoolean("colorEnabled", colorEnabled).apply()
            if (!colorEnabled) { blobL = null; blobR = null }
            b.text = if (colorEnabled) "COR: ON" else "COR: OFF"
        }
        cfg("Rastreio", "ARUCO: ${if (arucoEnabled) "ON" else "OFF"}") { b ->
            arucoEnabled = !arucoEnabled && aruco != null
            prefs.edit().putBoolean("arucoEnabled", arucoEnabled).apply()
            if (!arucoEnabled) { arucoBlobL = null; arucoBlobR = null }
            b.text = if (arucoEnabled) "ARUCO: ON" else "ARUCO: OFF"
        }
        cfg("Tela", "MARCADORES") { showMarkers() }
        cfg("Rastreio", "SIMPLES: ${if (simpleEnabled) "ON" else "OFF"}") { b ->
            simpleEnabled = !simpleEnabled && simpleMarker != null
            prefs.edit().putBoolean("simpleEnabled", simpleEnabled).apply()
            b.text = if (simpleEnabled) "SIMPLES: ON" else "SIMPLES: OFF"
        }
        cfg("Rastreio", "MARCADOR: ${(prefs.getInt("arucoMm", 50))} mm") { b ->
            val opts = intArrayOf(50, 80, 100, 120, 150)
            val cur = prefs.getInt("arucoMm", 50)
            val next = opts[(opts.indexOf(cur).coerceAtLeast(0) + 1) % opts.size]
            prefs.edit().putInt("arucoMm", next).apply()
            aruco?.sideM = next / 1000f
            simpleMarker?.sideM = next / 1000f
            b.text = "MARCADOR: $next mm"
            toast("Lado do quadrado preto: $next mm. Tem que ser a medida real do que você imprimiu ou desenhou.")
        }
        cfg("Entrada", "SHIZUKU") { onShizukuButton() }
        cfg("Calibração", "GYRO") { startGyroCalibration() }
        cfg("Calibração", "EIXOS") { onAxisButton() }
        cfg("Calibração", "CENTRO") { recenter() }
        cfg("Rastreio", "MARC -") { calib.adjustMarker(-5) }
        cfg("Rastreio", "MARC +") { calib.adjustMarker(5) }
        cfg("Rastreio", "Modo: ${engine.mode.label}") { b ->
            val all = TrackingMode.values()
            engine.mode = all[(engine.mode.ordinal + 1) % all.size]
            b.text = "Modo: ${engine.mode.label}"
        }
        cfg("Entrada", "Fonte: ${source.label}") { b ->
            val all = Source.values()
            source = all[(source.ordinal + 1) % all.size]
            prefs.edit().putInt("source", source.ordinal).apply()
            b.text = "Fonte: ${source.label}"
            startSource()
        }
        cfg("Rastreio", "Âncora: ${engine.fixedAnchor.name}") { b ->
            engine.fixedAnchor = if (engine.fixedAnchor == Anchor.HEAD) Anchor.WORLD else Anchor.HEAD
            b.text = "Âncora: ${engine.fixedAnchor.name}"
        }
        cfg("Tela", "1ª/3ª pessoa") { renderer.firstPerson = !renderer.firstPerson }
        cfg("Tela", "VR BOX") { setStereo(true) }
        btn("⚙ CONFIG") { dock?.postOpenApp("settings") }
        btn("VR BOX") { setStereo(true) }

        val scroll = HorizontalScrollView(this).apply {
            setBackgroundColor(0x99000000.toInt())
            addView(bar)
        }
        overlay.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        root.addView(overlay, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setContentView(root)
    }

    private fun setStereo(on: Boolean) {
        renderer.stereo = on
        overlay.visibility = if (on) View.GONE else View.VISIBLE
        if (on) toast("Segure a tela por 1 s para sair do modo VR. Toque = clique no dock.")
    }

    private fun toast(msg: String) = runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }

    // ------------------------------------------------------------------ Joy-Cons

    private fun startSource() {
        stopSource()
        calib.imuAvailable = source != Source.NONE
        when (source) {
            Source.NONE -> {}
            Source.UDP -> {
                val h = UdpBridgeHub()
                hub = h
                sensorL = JoyConSensorManager(h.left).also { attachAxes(it, 0); it.start() }
                sensorR = JoyConSensorManager(h.right).also { attachAxes(it, 1); it.start() }
            }
            Source.ROOT -> {
                val chosen = source
                Thread {
                    val found = HidrawTransport.discover()
                    runOnUiThread {
                        if (source != chosen) return@runOnUiThread
                        if (found.isEmpty()) {
                            toast("Nenhum Joy-Con em /dev/hidraw (precisa de root e de kernel com HIDRAW).")
                        }
                        for (t in found) {
                            val m = JoyConSensorManager(t).also {
                                attachAxes(it, if (t.side == JoyConSide.LEFT) 0 else 1)
                                it.start()
                            }
                            if (t.side == JoyConSide.LEFT) sensorL = m else sensorR = m
                        }
                    }
                }.start()
            }
        }
    }

    private fun stopSource() {
        sensorL?.stop(); sensorR?.stop()
        sensorL = null; sensorR = null
        hub?.stop(); hub = null
    }

    /** Sem IMU, o marcador ArUco fornece a orientação (suavizada). Com IMU, o IMU continua mandando. */
    private fun withMarkerRotation(p: HandPose, blob: TrackedBlob?, side: Int): HandPose {
        val rot = blob?.rotation
        if (rot == null || p.orientationValid) {
            if (rot == null) markerQ[side] = null
            return p
        }
        var q = ArucoTrackingEngine.toWorldImuQuat(rot, renderer.headRotation)
        val prev = markerQ[side]
        if (prev != null) {
            // nlerp com o quadro anterior (corta o tremor do solvePnP)
            val sign = if (prev.w * q.w + prev.x * q.x + prev.y * q.y + prev.z * q.z < 0f) -1f else 1f
            val a = 0.5f
            q = com.joyconxr.core.Quaternion(
                prev.w + (sign * q.w - prev.w) * a, prev.x + (sign * q.x - prev.x) * a,
                prev.y + (sign * q.y - prev.y) * a, prev.z + (sign * q.z - prev.z) * a
            ).normalized()
        }
        markerQ[side] = q
        return p.copy(orientation = q, orientationValid = true)
    }

    /** Mostra a folha de marcadores (para imprimir) e salva na galeria. */
    private fun showMarkers(simple: Boolean = false) {
        val file = if (simple) "markers/marcador_simples_gabarito.png" else "markers/folha_marcadores.png"
        val bmp = try { assets.open(file).use { android.graphics.BitmapFactory.decodeStream(it) } } catch (e: Exception) { null }
        if (bmp == null) { toast("Folha de marcadores não encontrada."); return }
        val iv = android.widget.ImageView(this).apply {
            setImageBitmap(bmp); adjustViewBounds = true; setBackgroundColor(Color.WHITE)
        }
        val sv = android.widget.ScrollView(this).apply { addView(iv) }
        AlertDialog.Builder(this)
            .setTitle(if (simple) "Marcador simples: quadrado + bolinhas (100 mm)" else "Marcadores ArUco (50 mm, imprima a 100%)")
            .setView(sv)
            .setPositiveButton("SALVAR NA GALERIA") { _, _ -> saveMarkerSheet(bmp, if (simple) "Dayly-marcador-simples.png" else "Dayly-marcadores.png") }
            .setNeutralButton(if (simple) "VER ARUCO" else "VER SIMPLES") { _, _ -> showMarkers(!simple) }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun saveMarkerSheet(bmp: Bitmap, name: String) {
        try {
            val v = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Dayly")
            }
            val uri = contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
            if (uri == null) { toast("Não consegui salvar."); return }
            contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            toast("Salvo em Imagens/Dayly. Imprima a 100%.")
        } catch (e: Exception) {
            toast("Falha ao salvar: ${e.message}")
        }
    }

    private fun attachAxes(m: JoyConSensorManager, side: Int) {
        calib.axisCal[side]?.let { m.axes = it }
    }

    @Volatile private var shizukuInfo = ""

    private fun onShizukuButton() {
        when (ShizukuHelper.status()) {
            ShizukuHelper.Status.NOT_RUNNING ->
                toast("Shizuku não está rodando. Abra o app Shizuku e inicie o serviço (depuração sem fio ou ADB).")
            ShizukuHelper.Status.NO_PERMISSION ->
                ShizukuHelper.requestPermission { ok ->
                    runOnUiThread {
                        toast(if (ok) "Permissão do Shizuku concedida." else "Permissão do Shizuku negada.")
                        if (ok) runShizukuDiagnosis()
                    }
                }
            ShizukuHelper.Status.READY -> runShizukuDiagnosis()
        }
    }

    private fun runShizukuDiagnosis() {
        toast("Lendo dispositivos de entrada via Shizuku…")
        Thread {
            val (summary, text) = ShizukuHelper.diagnose()
            shizukuInfo = summary
            runOnUiThread {
                AlertDialog.Builder(this)
                    .setTitle(summary)
                    .setMessage(android.text.SpannableString(text.take(6000)))
                    .setPositiveButton("OK", null)
                    .show()
                    .also { d -> (d.findViewById<TextView>(android.R.id.message))?.setTextIsSelectable(true) }
            }
        }.start()
    }

    /** Explica por que não dá para calibrar: sem fonte de IMU, ou algum Joy-Con sem dados de sensor. */
    private fun imuReady(what: String): Boolean {
        if (source == Source.NONE) {
            toast("Sem fonte de IMU: o Bluetooth do Android só entrega botões. Para calibrar $what, troque \"Fonte\" para UDP (ponte no PC) ou ROOT.")
            return false
        }
        val l = sensorL?.state?.connected == true
        val r = sensorR?.state?.connected == true
        if (!l || !r) {
            toast("Sem dados de sensor de: " + listOfNotNull(if (!l) "esquerdo" else null, if (!r) "direito" else null).joinToString(" e ") +
                ". Pareado no Android não basta: a fonte (${source.label}) precisa receber os reports do IMU.")
            return false
        }
        return true
    }

    private fun startGyroCalibration() {
        val l = sensorL; val r = sensorR
        if (!imuReady("o giroscópio")) return
        if (l == null || r == null) return
        calib.gyroDone = false
        toast("Mantenha os controles PARADOS por 2 s…")
        var pending = 2
        var allOk = true
        val done: (Boolean) -> Unit = { good ->
            runOnUiThread {
                if (!good) allOk = false
                pending--
                if (pending == 0) {
                    if (allOk) { calib.gyroDone = true; toast("Giroscópio calibrado.") }
                    else toast("Algum controle se mexeu. Repita com eles parados.")
                }
            }
        }
        l.beginGyroCalibration(done)
        r.beginGyroCalibration(done)
    }

    /**
     * Calibração dos eixos em duas poses (a mesma para os dois Joy-Cons ao mesmo tempo):
     * 1) parados, planos, botões para cima; 2) parados, ponta dos gatilhos levantada.
     */
    private fun onAxisButton() {
        val ms = arrayOf(sensorL, sensorR)
        if (!imuReady("os eixos")) return
        if (axisPhase == 0) {
            toast("Pose 1: controles PARADOS, planos na mesa, botões para cima…")
            captureBoth(ms) { flat ->
                axisFlat = flat
                axisPhase = 1
                toast("Pose 1 ok. Agora levante a PONTA DOS GATILHOS (L/ZL e R/ZR) uns 45° e toque EIXOS de novo.")
            }
        } else {
            val flat = axisFlat
            if (flat == null) { axisPhase = 0; return }
            toast("Pose 2: ponta dos gatilhos para cima, PARADOS…")
            captureBoth(ms) { nose ->
                var ok = true
                for (i in 0..1) {
                    val cal = AxisCalibration.fromAccel(flat[i], nose[i])
                    if (cal == null) ok = false
                    else { calib.setAxis(i, cal); ms[i]!!.axes = cal }
                }
                if (ok) {
                    axisPhase = 0; axisFlat = null
                    toast("Eixos calibrados. Aponte para a frente e toque CENTRO.")
                } else {
                    toast("Inclinação pequena demais. Levante mais a ponta e toque EIXOS de novo.")
                }
            }
        }
    }

    private fun captureBoth(ms: Array<JoyConSensorManager?>, done: (Array<Vec3>) -> Unit) {
        val results = arrayOfNulls<Vec3>(2)
        var pending = 2
        var failed = false
        for (i in 0..1) {
            ms[i]!!.captureAccel { v ->
                runOnUiThread {
                    if (v == null) failed = true else results[i] = v
                    pending--
                    if (pending == 0) {
                        if (failed) toast("Algum controle se mexeu durante a captura. Toque EIXOS e repita.")
                        else done(arrayOf(results[0]!!, results[1]!!))
                    }
                }
            }
        }
    }

    private fun recenter() {
        sensorL?.recenterYaw(); sensorR?.recenterYaw()
        headYaw0Deg = Math.toDegrees(atan2(-headGl[8].toDouble(), headGl[10].toDouble())).toFloat()
        calib.originSet = true
    }

    // ------------------------------------------------------------------ câmera

    private fun startCamera() {
        if (!openCvOk) { toast("OpenCV não inicializou."); return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            toast("Sem permissão de câmera: color tracking desativado.")
            return
        }
        if (cameraSource != null) return
        cameraSource = CameraFrameSource(this, this, ::onFrame).also { it.start() }
    }

    private fun onFrame(rgba: Mat) {
        val cap = pendingCapture.getAndSet(-1)
        if (cap >= 0) {
            val side = cap % 2
            val hsv = ColorSampler.sampleCenter(rgba)
            if (hsv == null) {
                toast("Não consegui amostrar a cor.")
            } else if (cap >= 2) {
                val (idx, dist) = JoyConColors.nearest(hsv.h, hsv.s, hsv.v)
                if (dist < 45f) {
                    applyPreset(side, idx)
                    toast("Detectado: ${JoyConColors.all[idx].name}")
                } else {
                    applyCustom(side, hsv)
                    toast("Cor fora da lista: salva como personalizada.")
                }
            } else {
                applyCustom(side, hsv)
            }
        }

        val fpx = CameraModel(fovDeg, rgba.cols(), rgba.rows(), calib.markerDiameterM).focalPx
        var mL: TrackedBlob? = null
        var mR: TrackedBlob? = null
        if (arucoEnabled && aruco != null) {
            try {
                val a = aruco!!.process(rgba, fpx)
                mL = a.first; mR = a.second
            } catch (e: Throwable) {
                arucoEnabled = false
                toast("ArUco falhou e foi desativado: ${e.javaClass.simpleName}")
            }
        }
        // marcador simples (quadrado + bolinhas): só procura o lado que o ArUco não achou
        if (simpleEnabled && simpleMarker != null && (mL == null || mR == null)) {
            try {
                val sm = simpleMarker!!.process(rgba, fpx)
                if (mL == null) mL = sm.first
                if (mR == null) mR = sm.second
            } catch (e: Throwable) {
                simpleEnabled = false
                toast("Marcador simples falhou e foi desativado: ${e.javaClass.simpleName}")
            }
        }
        arucoBlobL = mL; arucoBlobR = mR
        if (colorEnabled) {
            blobL = trackerL.process(rgba)
            blobR = trackerR.process(rgba)
        } else { blobL = null; blobR = null }
        // cores parecidas (ex.: menta e azul-céu): os dois rastreadores podem travar no mesmo Joy-Con
        val bl = blobL; val br = blobR
        if (bl != null && br != null &&
            Math.hypot((bl.xNorm - br.xNorm).toDouble(), (bl.yNorm - br.yNorm).toDouble()) < 0.05) {
            if (bl.confidence >= br.confidence) blobR = null else blobL = null
        }
        if (handTrackingEnabled && handTracker != null) {
            try {
                val hands = handTracker!!.process(rgba)
                handBlobL = hands.first
                handBlobR = hands.second
            } catch (e: Throwable) {
                handTrackingEnabled = false
                handBlobL = null
                handBlobR = null
                toast("Hand tracking falhou e foi desativado. O rastreio por cor continua ativo.")
            }
        } else {
            handBlobL = null
            handBlobR = null
        }

        val cm = CameraModel(fovDeg, rgba.cols(), rgba.rows(), calib.markerDiameterM)
        if (cm != camModel) camModel = cm

        frameCount++
        if (!renderer.stereo && frameCount % 5 == 0) updatePreview(rgba)
    }

    private fun updatePreview(rgba: Mat) {
        val pm = previewMat ?: Mat().also { previewMat = it }
        Imgproc.resize(rgba, pm, Size(160.0, 120.0), 0.0, 0.0, Imgproc.INTER_AREA)
        fun mark(b: TrackedBlob?, c: Scalar) {
            if (b == null) return
            Imgproc.circle(pm, Point(b.xNorm * 160.0, b.yNorm * 120.0),
                (b.radiusPx * 160f / rgba.cols()).toInt().coerceAtLeast(3), c, 2)
        }
        mark(blobL ?: handBlobL, Scalar(0.0, 220.0, 255.0, 255.0))
        mark(blobR ?: handBlobR, Scalar(255.0, 80.0, 220.0, 255.0))
        // mira central usada na captura de cor
        Imgproc.drawMarker(pm, Point(80.0, 60.0), Scalar(255.0, 255.0, 255.0, 255.0), Imgproc.MARKER_CROSS, 14, 1)

        val bmp = previewBmp ?: Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888).also { previewBmp = it }
        Utils.matToBitmap(pm, bmp)
        runOnUiThread { preview.setImageBitmap(bmp) }
    }

    // ------------------------------------------------------------------ cores dos Joy-Cons

    private fun setTrackerRange(side: Int, range: HsvRange) {
        if (!openCvOk) return
        if (side == 0) { trackerL.range = range; trackerL.clearBackground() } else { trackerR.range = range; trackerR.clearBackground() }
    }

    private fun controllerFor(side: Int) = if (side == 0) renderer.left else renderer.right

    fun applyPreset(side: Int, index: Int) {
        val c = JoyConColors.get(index) ?: return
        calib.markColor(side, c.range, index, c.argb)
        setTrackerRange(side, c.range)
        controllerFor(side).setBodyColor(c.argb)
        if (!c.reliable) toast("${c.name}: cor de baixa saturação, o rastreio pode se confundir com o ambiente.")
    }

    private fun applyCustom(side: Int, hsv: ColorSampler.Hsv) {
        val r = HsvRange.around(hsv.h, hsv.s, hsv.v)
        val argb = JoyConColors.hsvToArgb(hsv.h, hsv.s, hsv.v)
        calib.markColor(side, r, -1, argb)
        setTrackerRange(side, r)
        controllerFor(side).setBodyColor(argb)
        toast("Cor ${if (side == 0) "ESQ" else "DIR"} salva (H=${hsv.h} S=${hsv.s} V=${hsv.v}).")
    }

    fun applyModel(side: Int, index: Int) {
        val sides = if (side == 2) intArrayOf(0, 1) else intArrayOf(side)
        for (sd in sides) modelIdx[sd] = index
        prefs.edit().putInt("modelL", modelIdx[0]).putInt("modelR", modelIdx[1]).apply()
        for (sd in sides) loadModelInto(sd, index)
    }

    private fun applyStoredModels() {
        modelIdx[0] = prefs.getInt("modelL", 0)
        modelIdx[1] = prefs.getInt("modelR", 0)
        for (sd in 0..1) loadModelInto(sd, modelIdx[sd])
    }

    private fun loadModelInto(side: Int, index: Int) {
        val path = ControllerModels.entries.getOrNull(index)?.assetPath
        if (path == null) { controllerFor(side).model = null; return }
        Thread {
            try {
                val key = "$path|${side == 0}"
                val cached = synchronized(modelCache) { modelCache[key] }
                val m = cached ?: assets.open(path).use { GlbModel.load(it, mirrorX = side == 0) }.also {
                    synchronized(modelCache) { modelCache[key] = it }
                }
                controllerFor(side).model = m
            } catch (e: Exception) {
                modelIdx[side] = 0
                controllerFor(side).model = null
                toast("Não consegui carregar o modelo: ${e.message}")
            }
        }.start()
    }

    private fun applyStoredColors() {
        for (side in 0..1) {
            val idx = calib.presetIdx[side]
            val argb = JoyConColors.get(idx)?.argb ?: calib.bodyArgb[side].takeIf { it != 0 }
            if (argb != null) controllerFor(side).setBodyColor(argb)
        }
    }

    private fun showPresetDialog(side: Int) {
        val items = JoyConColors.all
        val adapter = object : ArrayAdapter<JoyConColor>(this, android.R.layout.simple_list_item_1, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = super.getView(position, convertView, parent) as TextView
                val c = items[position]
                tv.text = c.name + if (c.reliable) "" else "  (rastreio difícil)"
                val sw = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c.argb)
                    setSize(dp(28), dp(28))
                    setStroke(dp(1), Color.GRAY)
                }
                tv.setCompoundDrawablesWithIntrinsicBounds(sw, null, null, null)
                tv.compoundDrawablePadding = dp(12)
                return tv
            }
        }
        AlertDialog.Builder(this)
            .setTitle("Cor do Joy-Con ${if (side == 0) "ESQUERDO" else "DIREITO"}")
            .setAdapter(adapter) { _, i -> applyPreset(side, i) }
            .setNeutralButton("Detectar pela câmera") { _, _ ->
                pendingCapture.set(2 + side)
                toast("Mire a mira central da câmera no controle…")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ------------------------------------------------------------------ HUD / calibração

    private fun angleDeg(a: Quaternion, b: Quaternion): Float {
        val dot = abs(a.w * b.w + a.x * b.x + a.y * b.y + a.z * b.z).coerceAtMost(1f)
        return Math.toDegrees(2.0 * acos(dot.toDouble())).toFloat()
    }

    private fun updateHud() {
        val poses = lastPoses
        calib.leftConnected = sensorL?.state?.connected == true || gamepad.leftPresent
        calib.rightConnected = sensorR?.state?.connected == true || gamepad.rightPresent

        if (testStep != calib.step) {
            testStep = calib.step
            baseL = null; baseR = null
        }
        if (poses != null) {
            val (l, r) = poses
            if (calib.step == CalStep.TEST_3DOF && l.orientationValid && r.orientationValid) {
                if (baseL == null) baseL = l.orientation
                if (baseR == null) baseR = r.orientation
                if (angleDeg(baseL!!, l.orientation) > 45f && angleDeg(baseR!!, r.orientation) > 45f) calib.rotationOk = true
            }
            if (calib.step == CalStep.TEST_6DOF &&
                l.positionQuality == PositionQuality.VISUAL && r.positionQuality == PositionQuality.VISUAL) {
                calib.visualOk = true
            }
        }

        val sb = StringBuilder()
        sb.append(calib.step.title)
        if (calib.done) sb.append("  ✔ concluída")
        sb.append(if (calib.canAdvance()) "  [pode avançar]" else "  [pendente]").append('\n')
        sb.append(calib.instruction()).append("\n\n")
        sb.append("Modo ${engine.mode.label} | Fonte ${source.label} | FOV %.0f° | marcador %.0f mm\n"
            .format(fovDeg, calib.markerDiameterM * 1000f))
        if (calib.step == CalStep.CONNECT) {
            val paired = btManager.pairedJoyCons()
            sb.append("Pareados no Android: ")
                .append(if (paired.isEmpty()) "nenhum" else paired.joinToString { it.side.name.take(1) })
                .append('\n')
        }
        sb.append("Cabeça: ").append(headMode).append('\n')
        sb.append("Shizuku: ").append(when (ShizukuHelper.status()) {
            ShizukuHelper.Status.NOT_RUNNING -> "não está rodando"
            ShizukuHelper.Status.NO_PERMISSION -> "rodando, falta permissão (botão SHIZUKU)"
            ShizukuHelper.Status.READY -> "pronto"
        }).append(if (shizukuInfo.isNotEmpty()) " | $shizukuInfo" else "").append('\n')
        sb.append("Entrada Android: ESQ ").append(if (gamepad.leftPresent) "ok" else "—")
            .append(" | DIR ").append(if (gamepad.rightPresent) "ok" else "—")
            .append("  (").append(gamepad.summary).append(")\n")
        if (!openCvOk) sb.append("OpenCV indisponível: sem color tracking.\n")
        if (poses != null) {
            sb.append(handLine("ESQ", poses.first, sensorL))
            sb.append(handLine("DIR", poses.second, sensorR))
        }
        sb.append("\nLinha de apontar: aperte ZR/R/A (dir) ou ZL/L (esq) para abrir o menu de modelos.\n")
        hud.text = sb.toString()
    }

    private fun handLine(name: String, p: HandPose, s: JoyConSensorManager?): String {
        val st = s?.state
        val conn = if (st?.connected == true) {
            "IMU ok (bat ${st.battery}/4, " +
                (if (st.axesCalibrated) "eixos ok" else "EIXOS NÃO CALIBRADOS") + ", " +
                (if (st.gyroBiasKnown) "gyro ok" else "gyro NÃO CALIBRADO") + ")"
        } else if ((name == "ESQ" && gamepad.leftPresent) || (name == "DIR" && gamepad.rightPresent)) "botões ok (sem IMU: sem giroscópio via Android)"
        else "sem IMU"
        val rot = if (p.orientationValid) {
            val e = p.orientation.toEuler()
            "rot P%.0f Y%.0f R%.0f".format(e.pitch, e.yaw, e.roll)
        } else "rot indisponível"
        val pos = if (p.positionValid) {
            "pos %.2f %.2f %.2f m %s".format(p.position.x, p.position.y, p.position.z, p.positionQuality.name)
        } else "pos indisponível (${p.positionQuality.name})"
        return "$name: $conn | $rot | $pos\n"
    }

    // ------------------------------------------------------------------ cabeça

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode != KeyEvent.KEYCODE_BACK && gamepad.onKey(e)) return true
        return super.dispatchKeyEvent(e)
    }

    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        if (gamepad.onMotion(e)) return true
        return super.dispatchGenericMotionEvent(e)
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type != Sensor.TYPE_GAME_ROTATION_VECTOR && e.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return
        SensorManager.getRotationMatrixFromVector(rIn, e.values)
        applyHeadMatrix(rIn)
    }

    /** [matrix]: dispositivo -> mundo ENU (4x4 linha-principal). Vem do sensor de rotação ou do giroscópio digital. */
    private fun applyHeadMatrix(matrix: FloatArray) {
        if (matrix !== rIn) System.arraycopy(matrix, 0, rIn, 0, 16)
        val (ax, ay) = when (display?.rotation) {
            Surface.ROTATION_270 -> Pair(SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X)
            Surface.ROTATION_0 -> Pair(SensorManager.AXIS_X, SensorManager.AXIS_Y)
            Surface.ROTATION_180 -> Pair(SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y)
            else -> Pair(SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X)  // ROTATION_90
        }
        SensorManager.remapCoordinateSystem(rIn, ax, ay, rOut)
        Matrix.transposeM(rCol, 0, rOut, 0)                 // linha-principal -> coluna-principal
        Matrix.multiplyMM(headGl, 0, enuToGl, 0, rCol, 0)   // ENU -> GL

        val yawFix = FloatArray(16)
        Matrix.setRotateM(yawFix, 0, headYaw0Deg, 0f, 1f, 0f)
        val result = FloatArray(16)
        Matrix.multiplyMM(result, 0, yawFix, 0, headGl, 0)
        renderer.headRotation = result
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    /**
     * Escolhe a fonte da orientação da cabeça: giroscópio (rotation vector de jogo) > rotation vector
     * do Android (pode ser acel+bússola) > giroscópio digital próprio (acel + magnetômetro).
     * [forceDigital] força o digital para teste.
     */
    private fun startHeadSensors() {
        sm.unregisterListener(this)
        digitalGyro?.stop()
        val game = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val rot = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        when {
            !forceDigital && game != null -> {
                sm.registerListener(this, game, SensorManager.SENSOR_DELAY_GAME)
                headMode = "giroscópio"
            }
            !forceDigital && rot != null && sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null -> {
                sm.registerListener(this, rot, SensorManager.SENSOR_DELAY_GAME)
                headMode = "rotação do Android"
            }
            else -> {
                val dg = digitalGyro ?: DigitalGyro(sm) { applyHeadMatrix(it) }.also { digitalGyro = it }
                if (dg.available) {
                    dg.start()
                    headMode = if (dg.hasCompass) "giroscópio DIGITAL (acel + bússola)"
                    else "giroscópio DIGITAL (só inclinação: sem bússola)"
                } else {
                    headMode = "nenhum"
                    toast("Este celular não tem acelerômetro: rastreio da cabeça indisponível.")
                }
            }
        }
    }

    // ------------------------------------------------------------------ ciclo de vida

    override fun onResume() {
        super.onResume()
        glView.onResume()
        startHeadSensors()
        gamepad.start()
        ui.post(hudTick)
    }

    override fun onPause() {
        super.onPause()
        gamepad.stop()
        ui.removeCallbacks(hudTick)
        sm.unregisterListener(this)
        digitalGyro?.stop()
        glView.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        dock?.stop()
        cameraSource?.stop()
        renderer.game.release()
        stopSource()
        if (openCvOk) { trackerL.release(); trackerR.release() }
        handTracker?.close()
        aruco?.close()
        simpleMarker?.close()
        previewMat?.release()
    }
}
