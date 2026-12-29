package com.joyconxr

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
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
import android.content.Intent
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
import com.joyconxr.dock.apps.ArcadeApp
import com.joyconxr.dock.apps.CameraControls
import com.joyconxr.render.ArcadeGames
import com.joyconxr.dock.apps.CfgItem
import com.joyconxr.dock.apps.SaberApp
import com.joyconxr.dock.apps.OnlineApp
import com.joyconxr.dock.apps.HandsApp
import com.joyconxr.vision.AuraFrame
import com.joyconxr.vision.HandGestures
import com.joyconxr.vision.AuraRenderer
import com.joyconxr.dock.apps.FriendsApp
import com.joyconxr.dock.apps.AllAppsApp
import com.joyconxr.dock.apps.BodyApp
import com.joyconxr.body.BodyState
import com.joyconxr.net.BodyFrame
import com.joyconxr.net.BodyLink
import com.joyconxr.dock.apps.AvatarsApp
import com.joyconxr.render.VrmModel
import com.joyconxr.dock.apps.RecorderApp
import com.joyconxr.dock.apps.AboutApp
import com.joyconxr.render.SceneRecorder
import com.joyconxr.render.SongLoader
import com.joyconxr.render.SongData
import com.joyconxr.dock.apps.StoreApp
import com.joyconxr.dock.apps.AccountApp
import com.joyconxr.dock.apps.TutorialApp
import com.joyconxr.dock.apps.WebShortcutApp
import com.joyconxr.dock.apps.AndroidShortcutApp
import com.joyconxr.dock.AppCatalog
import com.joyconxr.account.AccountManager
import com.joyconxr.net.FriendsManager
import com.joyconxr.ui.TouchControls
import com.joyconxr.net.OnlineConfig
import com.joyconxr.net.OnlineSession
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
    private var fsBtn: android.widget.Button? = null
    private var dwBtn: android.widget.Button? = null
    private var wiiCover: View? = null
    private val wii = com.joyconxr.ui.DayWii()
    private var wiiYaw0 = Float.NaN
    private var wiiPitch0 = 0f
    @Volatile private var wiiOn = false
    private var introView: android.widget.VideoView? = null
    private var dock: Dock? = null
    private var touchDownAt = 0L

    private lateinit var btManager: BluetoothManager
    private lateinit var trackerL: ColorTrackingEngine
    private lateinit var trackerR: ColorTrackingEngine
    private var cameraSource: CameraFrameSource? = null
    private var openCvOk = false
    private val cfgItems = ArrayList<CfgItem>()
    @Volatile private var colorEnabled = true
    private var handTracker: HandTrackingEngine? = null
    @Volatile private var handBlobL: TrackedBlob? = null
    @Volatile private var handBlobR: TrackedBlob? = null
    @Volatile private var handTrackingEnabled = false

    private val engine = MotionTrackingEngine(CameraModel(65f, 640, 480, 0.10f))
    @Volatile private var camModel: CameraModel? = null
    @Volatile private var blobL: TrackedBlob? = null
    @Volatile private var lastFrameMs = 0L
    private var lastCamRestartMs = 0L
    @Volatile private var blobR: TrackedBlob? = null
    @Volatile private var lastPoses: Pair<HandPose, HandPose>? = null
    private val pendingCapture = AtomicInteger(-1)
    private var frameCount = 0
    private var previewMat: Mat? = null
    private val onlineSession = OnlineSession()
    private val emrdPicker = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) emrdCtl.installFrom { contentResolver.openInputStream(uri) }
    }
    private val emrdCtl: com.joyconxr.emrd.EmrdController by lazy {
        com.joyconxr.emrd.EmrdController(this, com.joyconxr.emrd.EmrdStore(java.io.File(filesDir, "emrd")), renderer,
            { runOnUiThread { emrdPicker.launch(arrayOf("*/*")) } }, { m -> toast(m) })
    }
    private val mapCtl: com.joyconxr.world.MapController by lazy {
        com.joyconxr.world.MapController(
            com.joyconxr.world.MapStore(java.io.File(filesDir, "maps")), renderer, onlineSession, { m -> toast(m) },
            { cur, done -> runOnUiThread {
                val et = android.widget.EditText(this).apply { setText(cur); setSingleLine(true); filters = arrayOf(android.text.InputFilter.LengthFilter(24)) }
                AlertDialog.Builder(this).setTitle("Nome do mapa").setView(et)
                    .setPositiveButton("OK") { _, _ -> val n = et.text.toString().trim(); if (n.isNotEmpty()) done(n) }
                    .setNegativeButton("Cancelar", null).show()
            } })
    }
    private lateinit var friends: FriendsManager
    private var touchPad: TouchControls? = null
    private var fullscreen = false
    // mira dos controles virtuais na tela cheia (graus), controlada pelos analógicos
    private val aimYaw = floatArrayOf(0f, 0f)
    private val aimPitch = floatArrayOf(0f, 0f)
    private var lastAimMs = 0L
    private val SWIPE_DEG_PER_PX = 0.14f

    private fun fullscreenPoses(): Pair<HandPose, HandPose> {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastAimMs == 0L) 0.016f else ((now - lastAimMs) / 1000f).coerceIn(0f, 0.1f)
        lastAimMs = now
        val tp = touchPad
        val st = arrayOf(
            if (tp != null && tp.stickLeft != Pair(0f, 0f)) tp.stickLeft else gamepad.stickLeft(),
            if (tp != null && tp.stickRight != Pair(0f, 0f)) tp.stickRight else gamepad.stickRight()
        )
        val btn = intArrayOf((tp?.maskLeft ?: 0) or gamepad.buttonsLeft().raw, (tp?.maskRight ?: 0) or gamepad.buttonsRight().raw)
        fun pose(side: Int): HandPose {
            aimYaw[side] = (aimYaw[side] - st[side].first * 170f * dt).coerceIn(-75f, 75f)      // direita = gira para a direita (analógico físico)
            aimPitch[side] = (aimPitch[side] + st[side].second * 135f * dt).coerceIn(-60f, 60f)
            // deslizar o dedo na tela: arrastar para a direita/cima gira o controle para a direita/cima
            val sw = tp?.consumeSwipe(side)
            if (sw != null) {
                aimYaw[side] = (aimYaw[side] - sw.first * SWIPE_DEG_PER_PX).coerceIn(-75f, 75f)
                aimPitch[side] = (aimPitch[side] - sw.second * SWIPE_DEG_PER_PX).coerceIn(-60f, 60f)
            }
            val hy = Math.toRadians(aimYaw[side].toDouble()) / 2.0
            val hp = Math.toRadians(aimPitch[side].toDouble()) / 2.0
            val qz = Quaternion(Math.cos(hy).toFloat(), 0f, 0f, Math.sin(hy).toFloat())
            val qx = Quaternion(Math.cos(hp).toFloat(), Math.sin(hp).toFloat(), 0f, 0f)
            return HandPose(
                side = if (side == 0) JoyConSide.LEFT else JoyConSide.RIGHT,
                orientation = qz * qx, orientationValid = true,
                position = Vec3(if (side == 0) -0.18f else 0.18f, -0.22f, -0.45f), positionValid = true,
                positionQuality = PositionQuality.HELD, anchor = Anchor.HEAD,
                buttons = JoyConButtons(btn[side]), stick = st[side]
            )
        }
        return Pair(pose(0), pose(1))
    }
    private val onlineCfg = OnlineConfig()
    private var passMat: Mat? = null
    private var passSrc: Bitmap? = null
    private val aura = AuraRenderer()
    private val auraFrame = AuraFrame()
    @Volatile private var handsAppOpen = false
    @Volatile private var auraOn = true
    private var handBeforeApp = false
    private val gestures = HandGestures()
    @Volatile private var handMode = false
    @Volatile private var gesturesOn = true
    private var handBeforeMode = false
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
    private val yawFixM = FloatArray(16)
    // anti-deriva: quando o aparelho está (quase) parado, o giro lateral que o sensor ainda "mede" é deriva e é descartado
    @Volatile private var antiDrift = true
    private var yawComp = 0f
    private var driftAbs = 0f          // soma da deriva descartada (graus), para o diagnóstico
    private var driftSince = 0L
    private var anchorPhi = 0f
    private var anchorPitch = 0f
    private var anchorNs = 0L
    @Volatile private var headEvents = 0
    private var headHz = 0
    private var headHzAt = 0L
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
    private var worldComputer: com.joyconxr.dock.WorldComputer? = null
    private val hudTick = object : Runnable {
        override fun run() {
            watchCamera()
            updateHud()
            ui.postDelayed(this, 100)
        }
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        startCamera()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // limpeza silenciosa de cache com mais de 3 dias, fora da thread principal
        Thread { cleanTemp(3L * 24 * 3600 * 1000) }.start()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        prefs = getSharedPreferences("joyconxr", Context.MODE_PRIVATE)
        calib = CalibrationManager(prefs)
        renderer.selfConfig = onlineCfg
        friends = FriendsManager(prefs, { onlineCfg.name }, { activityText() })
        friends.onEvent = { toast(it) }
        onlineCfg.room = prefs.getString("onlineRoom", "") ?: ""
        onlineCfg.name = prefs.getString("onlineName", null)
            ?: "Jogador ${10 + java.util.Random().nextInt(90)}".also { prefs.edit().putString("onlineName", it).apply() }
        onlineCfg.colorIdx = prefs.getInt("onlineColor", 0)
        onlineCfg.shape = prefs.getInt("onlineShape", 0)
        onlineCfg.passthrough = prefs.getBoolean("onlinePass", true)
        onlineCfg.world = prefs.getBoolean("onlineWorld", false)
        antiDrift = prefs.getBoolean("antiDrift", true)
        auraOn = prefs.getBoolean("auraOn", true)
        gesturesOn = prefs.getBoolean("gesturesOn", true)
        btManager = BluetoothManager(this)
        source = Source.values().getOrElse(prefs.getInt("source", 0)) { Source.NONE }
        forceDigital = prefs.getBoolean("forceDigital", false)
        colorEnabled = prefs.getBoolean("colorEnabled", true)
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        Matrix.setIdentityM(headGl, 0)

        openCvOk = OpenCVLoader.initLocal()
        if (openCvOk) {
            trackerL = ColorTrackingEngine(calib.leftRange)
            trackerR = ColorTrackingEngine(calib.rightRange)
        }
        handTracker = try {
            HandTrackingEngine(this)
        } catch (e: Throwable) {
            toast("Hand tracking indisponível; o Dayly vai iniciar sem ele.")
            null
        }
        fovDeg = CameraFrameSource.horizontalFovDeg(this)

        gamepad = GamepadInput(this)
        try {
            assets.open("env/sala.jpg").use { renderer.envBitmap = android.graphics.BitmapFactory.decodeStream(it) }
        } catch (_: Exception) {}
        buildUi()
        setBackground(prefs.getInt("bgMode", 1).coerceIn(0, 2), persist = false)

        accounts = AccountManager(this, prefs)
        val browserApp = BrowserApp(this, rootLayout)
        catalog = AppCatalog(
            prefs,
            { e -> WebShortcutApp(e, browserApp) },
            { pkg, name -> AndroidShortcutApp(pkg, name) { launchPackage(it) } }
        )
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
                    { bpm -> playSaber(bpm) },
                    { renderer.game.requestStop() },
                    { songFiles() }, { prefs.getString("saberSong", "") ?: "" },
                    { n -> prefs.edit().putString("saberSong", n).apply(); songMsg = "" },
                    { try { songZipPicker.launch(arrayOf("*/*")) } catch (_: Throwable) { toast("Não consegui abrir o seletor de arquivos.") } },
                    { n -> removeSong(n) }, { songMsg }
                ),
                HandsApp(
                    auraFrame,
                    { when {
                        handTracker == null -> "MediaPipe indisponível neste aparelho"
                        fullscreen -> "Câmera desligada na tela cheia"
                        else -> "Mostre as mãos para a câmera traseira"
                    } },
                    {
                        handsAppOpen = true; handBeforeApp = handTrackingEnabled
                        if (handTracker != null) handTrackingEnabled = true
                    },
                    {
                        handsAppOpen = false
                        if (!handBeforeApp) { handTrackingEnabled = false; handBlobL = null; handBlobR = null }
                    }
                ),
                FriendsApp(friends, { showAddFriendDialog() }, { copyFriendCode() }),
                OnlineApp(
                    false, onlineSession, onlineCfg,
                    { startOnline(false) }, { stopOnline() },
                    { saveOnlineCfg() }, { showNameDialog() }
                ),
                OnlineApp(
                    true, onlineSession, onlineCfg,
                    { startOnline(true) }, { stopOnline() },
                    { saveOnlineCfg() }, { showNameDialog() },
                    { toggleSolo() }, { renderer.worldMode && onlineSession.state == OnlineSession.State.IDLE },
                    camControls, { renderer.recOn }, { renderer.recMs }, { toggleRecording() },
                    com.joyconxr.dock.apps.MapsApp(mapCtl)
                ),
                com.joyconxr.dock.apps.MapsApp(mapCtl),
                ColorsApp({ side -> calib.presetIdx[side] }, { side, idx -> applyPreset(side, idx) }),
                browserApp,
                PaintApp(),
                ClockApp(),
                AvatarsApp({ vrmFiles() }, { prefs.getString("vrmFile", "") ?: "" }, { vrmStatus },
                    { try { vrmPicker.launch(arrayOf("*/*")) } catch (_: Throwable) { toast("Não consegui abrir o seletor de arquivos.") } },
                    { n -> selectVrm(n) }, { n -> removeVrm(n) }),
                BodyApp({ bodyOn }, { bodyCode() }, bodyLink, bodyState, { latestBody },
                    { setBodyOn(!bodyOn) }, { newBodyCode() }, { copyBodyCode() },
                    { bodyArms }, { setBodyArms(!bodyArms) }, { bodyCalNeeded = true; toast("Calibrando: fique de frente para o celular 2, olhando para a frente.") },
                    { bodyState.smoothLevel }, { cycleBodySmooth() }),
                RecorderApp({ renderer.recOn }, { renderer.recMs }, { recMsg }, { micOn }, { toggleMic() }, { toggleRecording() },
                    camControls),
                PongApp(),
                com.joyconxr.dock.apps.EmrdApp(emrdCtl),
                ArcadeApp("fruits", "Ninja de Frutas", 0xFFF97316.toInt(), "F", ArcadeGames.FRUIT, "NINJA DE FRUTAS",
                    listOf("O controle vira uma espada: corte as frutas com um golpe rápido.", "Bombas tiram vida; fruta que cai também. Você tem 3 vidas."),
                    renderer.arcade, { lv -> playArcade(ArcadeGames.FRUIT, lv) }, { renderer.arcade.requestStop() }),
                ArcadeApp("tennis", "Tênis de Mesa", 0xFF22C55E.toInt(), "T", ArcadeGames.TENNIS, "TÊNIS DE MESA",
                    listOf("O controle é a raquete: bata de frente na bola que vem da mesa.", "A bola precisa quicar na metade do adversário. Vai até 7 pontos.", "Há uma ajuda de mira para compensar o rastreio."),
                    renderer.arcade, { lv -> playArcade(ArcadeGames.TENNIS, lv) }, { renderer.arcade.requestStop() }),
                ArcadeApp("shoot", "Tiro ao Alvo", 0xFFEF4444.toInt(), "A", ArcadeGames.SHOOT, "TIRO AO ALVO",
                    listOf("Pistola em cada mão. Gatilho: ZR/R (direita) e ZL/L (esquerda),", "ou um empurrão rápido da mão para a frente (sem botões).", "12 tiros; aponte para baixo para recarregar. 60 segundos."),
                    renderer.arcade, { lv -> playArcade(ArcadeGames.SHOOT, lv) }, { renderer.arcade.requestStop() }),
                AllAppsApp(this, catalog, { dock }, { id -> dock?.openId(id) }, { openLauncherSettings() }),
                StoreApp(catalog, { id -> dock?.appById(id)?.name ?: id }, { id -> dock?.appById(id)?.iconColor ?: 0xFF475569.toInt() },
                    { showAddSiteDialog() }),
                AccountApp(accounts, { showAccountDialog(false) }, { showAccountDialog(true) },
                    { accounts.saveProfile(); toast("Perfil salvo.") }, { accountLogout() }, { accountDelete() },
                    { backupExport() }, { backupImport() }),
                TutorialApp({ a -> tutorialAction(a) }, { finishTutorial() }),
                AboutApp(appVersion(), { diagnosticLines() }, { t -> copyText("Diagnóstico do Dayly", t) })
            ) + catalog.dynamicApps(),
            ui
        )
        dock = dk
        catalog.attach(dk)
        if (!prefs.getBoolean("tutorialDone", false)) { dk.visible = true; dk.openId("tutorial") }
        setStereo(true, quiet = true)               // já abre no modo VR Box (sem a tela de início)
        if (savedInstanceState == null) showIntro()
        renderer.dock = dk
        val wc = com.joyconxr.dock.WorldComputer(
            OnlineApp(
                true, onlineSession, onlineCfg,
                { startOnline(true) }, { stopOnline() },
                { saveOnlineCfg() }, { showNameDialog() },
                { toggleSolo() }, { renderer.worldMode && onlineSession.state == OnlineSession.State.IDLE },
                camControls, { renderer.recOn }, { renderer.recMs }, { toggleRecording() },
                com.joyconxr.dock.apps.MapsApp(mapCtl)
            ), ui)
        wc.start()
        worldComputer = wc
        renderer.computer = wc
        (prefs.getString("vrmFile", "") ?: "").takeIf { it.isNotEmpty() && java.io.File(vrmDir(), it).exists() }?.let { selectVrm(it) }
        bodyArms = prefs.getBoolean("bodyArms", true)
        bodyState.smoothLevel = prefs.getInt("bodySmooth", 2).coerceIn(0, 3)
        renderer.autoGameMode = prefs.getBoolean("autoGame", true)
        renderer.extEnabled = prefs.getBoolean("tvOut", true)
        renderer.onExtStatus = { m -> toast(m) }
        setupTvOutput()
        if (prefs.getBoolean("bodyOn", false)) { bodyOn = true; renderer.bodyState = bodyState }
        renderer.recorderFactory = { SceneRecorder(applicationContext, micOn && hasMicPermission(), renderer.recW, renderer.recH) }
        renderer.camPortrait = prefs.getBoolean("camPortrait", false)
        renderer.camLevel = prefs.getBoolean("camLevel", true)
        micOn = prefs.getBoolean("recMic", true); renderer.recMuted = !micOn
        renderer.onRecEvent = { m -> recMsg = m; toast(m) }
        renderer.onPlusClick = {
            runOnUiThread {
                val n = if (renderer.bgMode == 2) 1 else 2
                setBackground(n)
                toast("Fundo: ${bgNames[n]}")
            }
        }
        renderer.onMinusHold = { runOnUiThread { recenter() } }
        dk.start()
        applyStoredColors()
        applyStoredModels()

        renderer.poseProvider = poseProvider@{
            camModel?.let { if (it != engine.camera) engine.camera = it }
            if (fullscreen) {
                val fp = fullscreenPoses()
                lastPoses = fp
                return@poseProvider fp
            }
            val nowMs = SystemClock.uptimeMillis()
            // sem quadro novo há 0,4 s: a última posição da câmera está velha, não use
            val camFresh = nowMs - lastFrameMs < 400L
            val raw = bodyArmPoses() ?: if (handMode) handModePoses(nowMs, camFresh) else engine.update(
                nowMs, sensorL?.state, sensorR?.state,
                if (camFresh) blobL ?: handBlobL else null,
                if (camFresh) blobR ?: handBlobR else null
            )
            val poses = raw
            val merged = if (gamepad.connected && !handTrackingEnabled) Pair(
                poses.first.copy(
                    buttons = JoyConButtons(poses.first.buttons.raw or gamepad.buttonsLeft().raw),
                    stick = if (gamepad.stickLeft() != Pair(0f, 0f)) gamepad.stickLeft() else poses.first.stick
                ),
                poses.second.copy(
                    buttons = JoyConButtons(poses.second.buttons.raw or gamepad.buttonsRight().raw),
                    stick = if (gamepad.stickRight() != Pair(0f, 0f)) gamepad.stickRight() else poses.second.stick
                )
            ) else poses
            val tp = touchPad
            val withTouch = if (fullscreen && tp != null) Pair(
                merged.first.copy(
                    buttons = JoyConButtons(merged.first.buttons.raw or tp.maskLeft),
                    stick = if (tp.stickLeft != Pair(0f, 0f)) tp.stickLeft else merged.first.stick
                ),
                merged.second.copy(
                    buttons = JoyConButtons(merged.second.buttons.raw or tp.maskRight),
                    stick = if (tp.stickRight != Pair(0f, 0f)) tp.stickRight else merged.second.stick
                )
            ) else merged
            lastPoses = withTouch
            if (wiiOn) wiiFromPoses(withTouch)
            withTouch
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

    /** Vídeo de abertura (res/raw/intro.mp4) por cima de tudo; toque para pular. */
    private fun showIntro() {
        try {
            val vv = android.widget.VideoView(this)
            introView = vv
            val box = FrameLayout(this).apply { setBackgroundColor(Color.BLACK); isClickable = true }
            box.addView(vv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
            fun end() { try { vv.stopPlayback() } catch (_: Throwable) {}; (box.parent as? ViewGroup)?.removeView(box); introView = null }
            box.setOnClickListener { end() }
            vv.setOnCompletionListener { end() }
            vv.setOnErrorListener { _, _, _ -> end(); true }
            vv.setVideoURI(android.net.Uri.parse("android.resource://$packageName/raw/intro"))
            rootLayout.addView(box, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            vv.start()
        } catch (_: Throwable) { introView = null }
    }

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
                    }
                }
                true
            }
        }
        root.addView(glView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        touchPad = TouchControls(this) { setFullscreen(false); setStereo(true) }.also {
            it.visibility = View.GONE
            root.addView(it, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        fsBtn = android.widget.Button(this).apply {
            text = "⛶ TELA CHEIA"; textSize = 12f; setTextColor(Color.WHITE); isAllCaps = false
            setBackgroundColor(0x99111827.toInt()); visibility = View.GONE
            setOnClickListener { setFullscreen(true) }
        }
        dwBtn = android.widget.Button(this).apply {
            text = "DAYWII (TV)"; textSize = 12f; setTextColor(Color.WHITE); isAllCaps = false
            setBackgroundColor(0x99111827.toInt()); visibility = View.GONE
            setOnClickListener { enterDayWii() }
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(fsBtn); addView(dwBtn)
        }
        root.addView(topRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL).also { it.topMargin = dp(6) })
        // DayWII: cobertura preta (celular "apagado"); toque = clique, segurar = voltar
        val gd = android.view.GestureDetector(this, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapUp(e: MotionEvent): Boolean { wiiTap(); return true }
            override fun onLongPress(e: MotionEvent) { wiiBack() }
        })
        wiiCover = View(this).apply {
            setBackgroundColor(Color.BLACK); visibility = View.GONE
            setOnTouchListener { _, ev -> gd.onTouchEvent(ev); true }
        }
        root.addView(wiiCover, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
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
        cfg("Rastreio", "MODO MÃOS: OFF") { b ->
            if (handTracker == null) { toast("MediaPipe indisponível: sem modo mãos."); return@cfg }
            toggleHandMode()
            b.text = if (handMode) "MODO MÃOS: ON" else "MODO MÃOS: OFF"
        }
        cfg("Tela", "SAÍDA TV 16:9: ${if (prefs.getBoolean("tvOut", true)) "ON" else "OFF"}") { b ->
            val on = !renderer.extEnabled
            renderer.extEnabled = on
            prefs.edit().putBoolean("tvOut", on).apply()
            b.text = if (on) "SAÍDA TV 16:9: ON" else "SAÍDA TV 16:9: OFF"
            if (on) refreshTvDisplay() else toast("Saída para TV desligada.")
        }
        cfg("Tela", "LIMPAR TEMPORÁRIOS") { _ -> cleanTempNow() }
        cfg("Rastreio", "MODO JOGO: ${if (prefs.getBoolean("autoGame", true)) "ON" else "OFF"}") { b ->
            val on = !renderer.autoGameMode
            renderer.autoGameMode = on
            prefs.edit().putBoolean("autoGame", on).apply()
            b.text = if (on) "MODO JOGO: ON" else "MODO JOGO: OFF"
        }
        cfg("Rastreio", "AURA: ${if (prefs.getBoolean("auraOn", true)) "ON" else "OFF"}") { b ->
            auraOn = !auraOn
            prefs.edit().putBoolean("auraOn", auraOn).apply()
            b.text = if (auraOn) "AURA: ON" else "AURA: OFF"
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
        cfg("Entrada", "ANTI-DERIVA: ${if (prefs.getBoolean("antiDrift", true)) "ON" else "OFF"}") { b ->
            antiDrift = !antiDrift
            prefs.edit().putBoolean("antiDrift", antiDrift).apply()
            b.text = if (antiDrift) "ANTI-DERIVA: ON" else "ANTI-DERIVA: OFF"
            toast(if (antiDrift) "Parado = imagem parada (descarta deriva do giro)." else "Anti-deriva desligada.")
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
        cfg("Tela", "FUNDO: ${bgNames[prefs.getInt("bgMode", 1).coerceIn(0, 2)]}") { b ->
            val n = (prefs.getInt("bgMode", 1) + 1) % 3
            setBackground(n)
            b.text = "FUNDO: ${bgNames[n]}"
        }
        cfg("Tela", "1ª/3ª pessoa") { renderer.firstPerson = !renderer.firstPerson }
        cfg("Tela", "TELA CHEIA") { setFullscreen(true) }
        cfg("Tela", "VR BOX") { setStereo(true) }
        btn("⚙ CONFIG") { dock?.postOpenApp("settings") }
        btn("TELA CHEIA") { setFullscreen(true) }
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

    /** Tela cheia: esconde HUD e barra e mostra Joy-Cons na tela (botões e analógicos multitoque). */
    private fun setFullscreen(on: Boolean) = runOnUiThread {
        fullscreen = on
        renderer.stereo = false
        fsBtn?.visibility = View.GONE
        dwBtn?.visibility = View.GONE
        overlay.visibility = if (on) View.GONE else View.VISIBLE
        touchPad?.let { it.visibility = if (on) View.VISIBLE else View.GONE; if (!on) it.releaseAll() }
        renderer.dpadMove = on
        if (on) {
            // sem câmera e sem giroscópio: cabeça parada olhando para frente, controles movidos pelos analógicos
            try { cameraSource?.stop() } catch (_: Exception) {}
            cameraSource = null
            blobL = null; blobR = null
            renderer.passthroughOn = false
            sm.unregisterListener(this)
            digitalGyro?.stop()
            renderer.headRotation = FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }
            for (i in 0..1) { aimYaw[i] = 0f; aimPitch[i] = 0f }
            lastAimMs = 0L
            toast("Tela cheia: analógico esq./dir. movem os Joy-Cons; D-pad anda no VR Chat. SAIR no topo.")
        } else {
            startHeadSensors()
            if (onlineSession.state != OnlineSession.State.IDLE) applyOnlineMode()
            else setBackground(prefs.getInt("bgMode", 1), persist = false)
            if (renderer.bgMode != 2) startCamera()
        }
    }

    private fun setStereo(on: Boolean, quiet: Boolean = false) {
        if (on && fullscreen) setFullscreen(false)
        renderer.stereo = on
        overlay.visibility = if (on) View.GONE else View.VISIBLE
        fsBtn?.visibility = if (on) View.VISIBLE else View.GONE
        dwBtn?.visibility = if (on) View.VISIBLE else View.GONE
        if (on && !quiet) toast("Modo VR Box. Toque = clique no dock. Botão ⛶ no topo = tela cheia com controles.")
    }

    // ------------------------------------------------------------------ DayWII (celular apagado, imagem na TV, corpo como controle)

    private fun enterDayWii() {
        if (wiiOn) return
        if (renderer.extSurface == null || tvPresentation == null) {
            toast("Conecte a TV primeiro (HDMI/USB-C ou espelhamento que apareça como segunda tela). O botão SAÍDA TV 16:9 precisa estar ON.")
            return
        }
        wiiOn = true
        renderer.game.requestStop(); renderer.arcade.requestStop()
        dock?.visible = false
        if (!bodyOn) setBodyOn(true)
        bodyArms = true; bodyCalNeeded = true
        renderer.extEnabled = true
        val id = FloatArray(16); Matrix.setIdentityM(id, 0); renderer.headRotation = id
        wiiYaw0 = Float.NaN
        wii.level = 1; wii.screen = 0; wii.curX = 0.5f; wii.curY = 0.5f
        wii.onLaunch = { id2 -> runOnUiThread { wiiLaunch(id2) } }
        renderer.wii = wii; wii.active = true
        renderer.mainSkip = true
        wiiCover?.visibility = View.VISIBLE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.also { it.screenBrightness = 0.01f }
        startHeadSensors()
        toast("DayWII ligado: aponte com o braço ou o Joy-Con. Segure a tela do celular para sair.")
    }

    private fun exitDayWii() {
        if (!wiiOn) return
        wiiOn = false
        wii.active = false; renderer.wii = null; renderer.mainSkip = false
        renderer.game.requestStop(); renderer.arcade.requestStop()
        wiiCover?.visibility = View.GONE
        window.attributes = window.attributes.also { it.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        toast("DayWII desligado.")
    }

    private fun wiiLaunch(id: String) {
        if (!wiiOn) return
        val lv = wii.level
        when (id) {
            "body" -> { bodyCalNeeded = true; toast("Fique de frente para a câmera do Dayly Body: calibrando."); return }
            "saber" -> { renderer.arcade.requestStop(); playSaber(intArrayOf(90, 120, 150)[lv]) }
            "tennis" -> playArcade(ArcadeGames.TENNIS, lv)
            "shoot" -> playArcade(ArcadeGames.SHOOT, lv)
            "fruits" -> playArcade(ArcadeGames.FRUIT, lv)
        }
        wii.screen = 1
    }

    private fun wiiTap() {
        if (!wiiOn) return
        if (wii.screen == 1) {
            val over = renderer.arcade.over || renderer.game.over || (!renderer.arcade.active && !renderer.game.active)
            if (over) { renderer.game.requestStop(); renderer.arcade.requestStop(); wii.screen = 0 }
        } else wii.clickReq = true
    }

    private fun wiiBack() {
        if (!wiiOn) return
        if (wii.screen == 1) { renderer.game.requestStop(); renderer.arcade.requestStop(); wii.screen = 0 }
        else exitDayWii()
    }

    private var wiiPrevTrig = false
    private var wiiPrevZ = Float.NaN
    private var wiiPrevMs = 0L
    private var wiiPushCd = 0L
    private var wiiPtrMs = 0L
    private val wiiEuroY = com.joyconxr.ui.OneEuro(0.5f, 0.08f)
    private val wiiEuroP = com.joyconxr.ui.OneEuro(0.5f, 0.08f)

    /** Ponteiro do menu DayWII: braço (Dayly Body) ou Joy-Con. Clique: gatilho, empurrão da mão ou segurar o cursor. Roda na thread GL. */
    private fun wiiFromPoses(pp: Pair<HandPose, HandPose>) {
        if (wii.screen != 0) { wiiPrevTrig = false; return }
        val hand = if (pp.second.orientationValid) pp.second else if (pp.first.orientationValid) pp.first else null
        wii.pointerOk = hand != null
        val now = SystemClock.uptimeMillis()
        if (hand != null) {
            val f = hand.orientation.rotate(Vec3(0f, 1f, 0f))        // frente do braço/controle (referencial IMU: +Y)
            val yaw = Math.toDegrees(atan2(f.x.toDouble(), f.y.toDouble())).toFloat()
            val pitch = Math.toDegrees(Math.asin(f.z.toDouble().coerceIn(-1.0, 1.0))).toFloat()
            if (wiiYaw0.isNaN() || wii.recenterReq) { wiiYaw0 = yaw; wiiPitch0 = pitch; wii.recenterReq = false; wiiEuroY.reset(); wiiEuroP.reset() }
            var dy = yaw - wiiYaw0
            while (dy > 180f) dy -= 360f; while (dy < -180f) dy += 360f
            val dtp = ((now - wiiPtrMs).coerceIn(5L, 100L)) / 1000f
            wiiPtrMs = now
            val fy = wiiEuroY.filter(dy, dtp)
            val fp = wiiEuroP.filter(pitch - wiiPitch0, dtp)
            wii.curX = (0.5f + fy / 70f).coerceIn(0f, 1f)
            wii.curY = (0.5f - fp / 40f).coerceIn(0f, 1f)
            // empurrão da mão para a frente = clique (para quem usa só o corpo, sem botões)
            if (hand.positionValid) {
                val z = hand.position.z
                if (!wiiPrevZ.isNaN() && now > wiiPrevMs) {
                    val v = -(z - wiiPrevZ) / ((now - wiiPrevMs) / 1000f)
                    if (v > 1.6f && now > wiiPushCd) { wii.clickReq = true; wiiPushCd = now + 1000L }
                }
                wiiPrevZ = z; wiiPrevMs = now
            } else wiiPrevZ = Float.NaN
        }
        val trig = pp.second.buttons.pressed(JoyConButtons.ZR or JoyConButtons.R or JoyConButtons.A) ||
            pp.first.buttons.pressed(JoyConButtons.ZL or JoyConButtons.L)
        if (trig && !wiiPrevTrig) wii.clickReq = true
        wiiPrevTrig = trig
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

    private lateinit var accounts: AccountManager
    private lateinit var catalog: AppCatalog

    private fun launchPackage(pkg: String): Boolean {
        return try {
            val i = packageManager.getLaunchIntentForPackage(pkg) ?: return false
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun openLauncherSettings() = runOnUiThread {
        try { startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS)) }
        catch (_: Throwable) { toast("Abra Configurações do Android → Apps → Apps padrão → Launcher e escolha Dayly.") }
    }

    private fun finishTutorial() {
        prefs.edit().putBoolean("tutorialDone", true).apply()
        dock?.openId("allapps")
    }

    private fun tutorialAction(a: String) {
        runOnUiThread {
            when (a) {
                "recenter" -> recenter()
                "gyro" -> startGyroCalibration()
                "cores" -> dock?.openId("colors")
                "apps" -> dock?.openId("allapps")
                "store" -> dock?.openId("store")
                "account" -> dock?.openId("account")
            }
        }
    }

    private fun showAddSiteDialog() = runOnUiThread {
        val lay = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(40, 10, 40, 0) }
        val n = android.widget.EditText(this).apply { hint = "Nome (opcional)"; setSingleLine(true) }
        val u = android.widget.EditText(this).apply {
            hint = "endereço, ex.: lichess.org"; setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        lay.addView(n); lay.addView(u)
        AlertDialog.Builder(this).setTitle("Adicionar site").setView(lay)
            .setPositiveButton("Instalar") { _, _ ->
                val url = u.text.toString().trim()
                if (url.contains('.')) { catalog.addWeb(n.text.toString().trim(), url); toast("Site instalado. Abra em Todos os apps.") }
                else toast("Endereço inválido.")
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun showAccountDialog(create: Boolean) = runOnUiThread {
        val lay = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(40, 10, 40, 0) }
        val em = android.widget.EditText(this).apply {
            hint = "e-mail"; setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val pw = android.widget.EditText(this).apply {
            hint = "senha"; setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        lay.addView(em); lay.addView(pw)
        AlertDialog.Builder(this)
            .setTitle(if (create) "Criar conta (só neste aparelho)" else "Entrar")
            .setView(lay)
            .setPositiveButton(if (create) "Criar" else "Entrar") { _, _ ->
                val e = em.text.toString(); val p = pw.text.toString()
                Thread {
                    if (create) {
                        val err = accounts.create(e, p)
                        toast(err ?: "Conta criada. Seu perfil atual foi salvo nela.")
                    } else if (accounts.login(e, p)) {
                        if (accounts.restoreProfile()) { toast("Perfil carregado."); runOnUiThread { recreate() } }
                        else { accounts.saveProfile(); toast("Conectado. Perfil criado a partir das configurações atuais.") }
                    } else toast("E-mail ou senha incorretos.")
                }.start()
            }.setNegativeButton("Cancelar", null).show()
    }

    private val bodyLink = BodyLink(sender = false, ctx = this)
    private val bodyState = BodyState()
    @Volatile private var latestBody: BodyFrame? = null
    @Volatile private var bodyOn = false
    /** Braços do rastreio de corpo viram os controles (sem cor/giroscópio do controle). */
    @Volatile private var bodyArms = true
    @Volatile private var bodyCalNeeded = true
    @Volatile private var bodyYawOff = 0f

    /** Segura o modo braços por 4 s sem quadros (corpo fora da imagem/rede lenta) para os controles não ficarem trocando de fonte. */
    private fun bodyArmsActive() = bodyOn && bodyArms && bodyState.recent(4000)

    /** Poses dos controles a partir dos braços. Nulo se o corpo não está chegando. */
    private fun bodyArmPoses(): Pair<HandPose, HandPose>? {
        if (!bodyArmsActive()) return null
        val hm = renderer.headRotation
        val headYaw = Math.toDegrees(Math.atan2(hm[8].toDouble(), hm[10].toDouble())).toFloat()
        fun wrap(a: Float): Float { var x = a; while (x > 180f) x -= 360f; while (x < -180f) x += 360f; return x }
        if (bodyCalNeeded && bodyState.active()) {
            bodyYawOff = headYaw - (if (bodyState.earYawValid()) bodyState.earYawDeg else bodyState.hipsYawDeg)
            bodyCalNeeded = false
        } else if (bodyState.earYawValid()) {
            // corrige devagar a deriva do giroscópio do celular usando o giro da cabeça visto pela câmera
            bodyYawOff = wrap(bodyYawOff + wrap(headYaw - bodyState.earYawDeg - bodyYawOff) * 0.01f)
        }
        val th = Math.toRadians(bodyYawOff.toDouble())
        val c = Math.cos(th).toFloat(); val sn = Math.sin(th).toFloat()
        fun make(side: Int): HandPose {
            val js = if (side == 0) JoyConSide.LEFT else JoyConSide.RIGHT
            if (!bodyState.armValid(side))
                return HandPose(js, Quaternion.IDENTITY, false, Vec3(0f, -0.3f, -0.3f), false, PositionQuality.NONE,
                    Anchor.WORLD, JoyConButtons(0), Pair(0f, 0f))
            val w = bodyState.wristPos[side]; val d = bodyState.armDir[side]
            // gira o referencial da câmera para o do mundo (rotação em Y, como Matrix.rotateM)
            val px = w[0] * c + w[2] * sn; val pz = -w[0] * sn + w[2] * c
            val fx = d[0] * c + d[2] * sn; val fz = -d[0] * sn + d[2] * c; val fy = d[1]
            // GL (x, y, z) -> IMU (x, -z, y): frente = +Y, cima = +Z (mesma conversão do modo mãos)
            val ix = fx; val iy = -fz; val iz = fy
            val yaw = Math.atan2((-ix).toDouble(), iy.toDouble()) / 2.0
            val pitch = Math.asin(iz.toDouble().coerceIn(-1.0, 1.0)) / 2.0
            val qz = Quaternion(Math.cos(yaw).toFloat(), 0f, 0f, Math.sin(yaw).toFloat())
            val qx = Quaternion(Math.cos(pitch).toFloat(), Math.sin(pitch).toFloat(), 0f, 0f)
            return HandPose(js, qz * qx, true, Vec3(px, w[1], pz), true, PositionQuality.VISUAL,
                Anchor.WORLD, JoyConButtons(0), Pair(0f, 0f))
        }
        return Pair(make(0), make(1))
    }

    private fun cycleBodySmooth() {
        val n = (bodyState.smoothLevel + 1) % 4
        bodyState.smoothLevel = n
        prefs.edit().putInt("bodySmooth", n).apply()
        toast("Suavização do corpo: " + arrayOf("desligada", "leve", "média", "forte")[n] + (if (n == 3) " (mais firme, com um pouco mais de atraso)" else ""))
    }

    private fun setBodyArms(on: Boolean) {
        bodyArms = on; bodyCalNeeded = true
        prefs.edit().putBoolean("bodyArms", on).apply()
    }

    private fun bodyCode(): String {
        var c = prefs.getString("bodyCode", "") ?: ""
        if (c.length != 8) { c = BodyLink.newCode(); prefs.edit().putString("bodyCode", c).apply() }
        return c
    }

    private fun startBodyLink() {
        bodyLink.onFrame = { f -> latestBody = f; bodyState.update(f) }
        bodyLink.start(bodyCode())
    }

    private fun setBodyOn(on: Boolean) {
        bodyOn = on
        prefs.edit().putBoolean("bodyOn", on).apply()
        renderer.bodyState = if (on) bodyState else null
        if (on) startBodyLink() else bodyLink.stop()
    }

    private fun newBodyCode() {
        prefs.edit().putString("bodyCode", BodyLink.newCode()).apply()
        if (bodyOn) startBodyLink()
        toast("Novo código gerado. Digite-o de novo no Dayly Body.")
    }

    private fun copyBodyCode() = runOnUiThread {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Código do corpo", bodyCode()))
        toast("Código copiado.")
    }

    @Volatile private var recMsg = ""
    @Volatile private var vrmStatus = ""

    private fun vrmDir() = java.io.File(filesDir, "vrm").also { it.mkdirs() }
    private fun vrmFiles(): List<String> = vrmDir().listFiles { f -> f.name.endsWith(".vrm", true) }?.map { it.name }?.sorted() ?: emptyList()

    private val vrmPicker = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        vrmStatus = "Copiando arquivo…"
        Thread {
            try {
                var n = "avatar.vrm"
                contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) n = it.getString(0) ?: n
                }
                n = n.replace(Regex("[^A-Za-z0-9._ -]"), "_")
                if (!n.endsWith(".vrm", true)) n += ".vrm"
                val out = java.io.File(vrmDir(), n)
                contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
                selectVrm(n)
            } catch (e: Throwable) { vrmStatus = "Falha ao copiar: " + e.javaClass.simpleName }
        }.start()
    }

    private fun selectVrm(name: String) {
        prefs.edit().putString("vrmFile", name).apply()
        if (name.isEmpty()) { renderer.setVrm(null); vrmStatus = "Avatar padrão (blocos)."; return }
        vrmStatus = "Carregando $name…"
        Thread {
            try {
                val bytes = java.io.File(vrmDir(), name).readBytes()
                val m = VrmModel.parse(bytes, name)
                renderer.setVrm(m)
                vrmStatus = "$name carregado (${m.triangles / 1000} mil triângulos). Veja no espelho do VR Chat."
            } catch (e: Throwable) {
                renderer.setVrm(null)
                vrmStatus = "Não consegui carregar: " + (e.message ?: e.javaClass.simpleName).take(70)
            }
        }.start()
    }

    private fun removeVrm(name: String) {
        java.io.File(vrmDir(), name).delete()
        if ((prefs.getString("vrmFile", "") ?: "") == name) selectVrm("") else vrmStatus = "Removido."
    }

    @Volatile private var micOn = true
    private fun hasMicPermission() = ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Liga/desliga o microfone da gravação (vale também durante a gravação: o áudio fica mudo). */
    private fun toggleMic() {
        micOn = !micOn
        prefs.edit().putBoolean("recMic", micOn).apply()
        renderer.recMuted = !micOn
        toast(if (micOn && renderer.recOn && !renderer.recHasAudio) "Esta gravação começou sem microfone; ele vale a partir da próxima."
              else if (micOn) "Microfone ligado." else "Microfone desligado.")
    }

    private val micPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) toast("Sem permissão do microfone: gravando sem áudio.")
        renderer.recReq = 1
    }

    // ------------------------------------------------------------------ músicas do Day Saber

    @Volatile private var songMsg = ""
    @Volatile private var songBusy = false
    private var songCache: Pair<String, SongData>? = null
    private fun songDir() = java.io.File(filesDir, "songs").also { it.mkdirs() }
    private fun songFiles(): List<String> =
        (songDir().listFiles()?.map { it.name } ?: emptyList()).sortedBy { it.lowercase() }

    private val songZipPicker = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) importSongs(uri) }

    /** Aceita um ZIP com músicas (ou um arquivo de áudio solto). Só copia arquivos de áudio, com limites de tamanho. */
    private fun importSongs(uri: android.net.Uri) {
        if (songBusy) return
        songBusy = true; songMsg = "Importando…"
        Thread {
            try {
                val exts = setOf("mp3", "m4a", "ogg", "wav", "aac", "flac")
                var count = 0; var total = 0L
                val maxTotal = 400L * 1024 * 1024; val maxOne = 80L * 1024 * 1024
                fun safeName(raw: String): String {
                    val base = raw.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[^\\p{L}\\p{N} ._()-]"), "_").trim().take(70)
                    return if (base.isEmpty()) "musica.mp3" else base
                }
                fun uniq(name: String): java.io.File {
                    var f = java.io.File(songDir(), name); var i = 1
                    val stem = name.substringBeforeLast('.'); val ext = name.substringAfterLast('.', "")
                    while (f.exists()) { f = java.io.File(songDir(), "$stem ($i).$ext"); i++ }
                    return f
                }
                fun copyLimited(input: java.io.InputStream, dst: java.io.File): Boolean {
                    var n = 0L
                    dst.outputStream().use { o ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val r = input.read(buf); if (r < 0) break
                            n += r
                            if (n > maxOne || total + n > maxTotal) { o.close(); dst.delete(); return false }
                            o.write(buf, 0, r)
                        }
                    }
                    total += n; return true
                }
                val head = ByteArray(4)
                val isZip = contentResolver.openInputStream(uri)?.use { it.read(head) == 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() } == true
                if (isZip) {
                    contentResolver.openInputStream(uri)?.use { raw ->
                        java.util.zip.ZipInputStream(raw.buffered()).use { zin ->
                            while (count < 60) {
                                val e = zin.nextEntry ?: break
                                if (e.isDirectory) continue
                                val nm = safeName(e.name)
                                if (nm.substringAfterLast('.', "").lowercase() !in exts) continue
                                val dst = uniq(nm)
                                if (copyLimited(zin, dst)) count++
                            }
                        }
                    }
                } else {
                    val nm = safeName(uri.lastPathSegment ?: "musica.mp3").let { if (it.substringAfterLast('.', "").lowercase() in exts) it else "$it.mp3" }
                    contentResolver.openInputStream(uri)?.use { if (copyLimited(it, uniq(nm))) count++ }
                }
                songMsg = if (count > 0) "$count música(s) adicionada(s)." else "Nenhuma música válida no arquivo (mp3, m4a, ogg, wav)."
                if (count > 0 && (prefs.getString("saberSong", "") ?: "").isEmpty()) songFiles().firstOrNull()?.let { prefs.edit().putString("saberSong", it).apply() }
            } catch (e: Throwable) { songMsg = "Falha ao importar: ${e.javaClass.simpleName}" }
            finally { songBusy = false }
        }.start()
    }

    private fun removeSong(name: String) {
        java.io.File(songDir(), name).delete()
        if (songCache?.first == name) songCache = null
        prefs.edit().putString("saberSong", "").apply()
        songMsg = "Removida."
    }

    /** Toca com a música escolhida (decodifica e acha as batidas antes) ou com a batida sintetizada. */
    private fun playArcade(mode: Int, level: Int) {
        renderer.game.requestStop()
        renderer.arcade.requestStart(mode, level)
        dock?.visible = false
    }

    private fun playSaber(bpm: Int) {
        renderer.arcade.requestStop()
        val name = prefs.getString("saberSong", "") ?: ""
        val file = java.io.File(songDir(), name)
        if (name.isEmpty() || !file.exists()) { renderer.game.requestStart(bpm); dock?.visible = false; return }
        if (songBusy) return
        songBusy = true
        Thread {
            try {
                val cached = songCache?.takeIf { it.first == name }?.second
                val data = cached ?: SongLoader.load(file) { m -> songMsg = m }.also { songCache = Pair(name, it) }
                songMsg = "Tocando: ${data.name} (${data.onsetTimes.size} batidas achadas)"
                renderer.game.requestStartSong(data, bpm)
                runOnUiThread { dock?.visible = false }
            } catch (e: Throwable) {
                songMsg = "Não consegui abrir essa música (${e.message ?: e.javaClass.simpleName})."
            } finally { songBusy = false }
        }.start()
    }

    private fun appVersion(): String = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "?" } catch (_: Throwable) { "?" }

    private fun copyText(label: String, text: String) = runOnUiThread {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
        toast("Copiado.")
    }

    /** Linhas do diagnóstico (aparelho, sensores, rastreio, rede) para o testador copiar e enviar. */
    // ------------------------------------------------------------------ armazenamento e arquivos temporários
    private fun dirSize(f: java.io.File?): Long = when {
        f == null || !f.exists() -> 0L
        f.isFile -> f.length()
        else -> (f.listFiles() ?: emptyArray()).sumOf { dirSize(it) }
    }

    /** Apaga arquivos temporários (cache do app, do navegador interno e restos de importação). Só mexe em cache: músicas, avatares e contas ficam. */
    private fun cleanTemp(onlyOlderThanMs: Long): Long {
        var freed = 0L
        val now = System.currentTimeMillis()
        fun purge(f: java.io.File) {
            if (f.isDirectory) { f.listFiles()?.forEach { purge(it) }; if (onlyOlderThanMs == 0L) f.delete() }
            else if (onlyOlderThanMs == 0L || now - f.lastModified() > onlyOlderThanMs) { val n = f.length(); if (f.delete()) freed += n }
        }
        try { cacheDir.listFiles()?.forEach { purge(it) } } catch (_: Throwable) {}
        try { externalCacheDir?.listFiles()?.forEach { purge(it) } } catch (_: Throwable) {}
        try {
            // sobras de importação de músicas/avatares que não terminaram
            for (d in listOf(songDir(), vrmDir())) d.listFiles()?.filter { it.name.endsWith(".tmp") || it.name.endsWith(".part") }?.forEach { val n = it.length(); if (it.delete()) freed += n }
        } catch (_: Throwable) {}
        return freed
    }

    private fun mb(b: Long) = "%.1f MB".format(b / 1048576.0)

    private fun cleanTempNow() {
        Thread {
            val freed = cleanTemp(0L)
            toast(if (freed > 0) "Limpeza feita: ${mb(freed)} liberados." else "Nada para limpar.")
        }.start()
    }

    private fun diagnosticLines(): List<String> {
        val out = ArrayList<String>()
        out += "Armazenamento: cache ${mb(dirSize(cacheDir) + dirSize(externalCacheDir))} · músicas ${mb(dirSize(songDir()))} · avatares ${mb(dirSize(vrmDir()))}"
        out += "Dayly ${appVersion()} · Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})"
        out += "Aparelho: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · ABI ${android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}"
        fun has(t: Int) = if (sm.getDefaultSensor(t) != null) "sim" else "não"
        out += "Sensores: giroscópio ${has(android.hardware.Sensor.TYPE_GYROSCOPE)}, acelerômetro ${has(android.hardware.Sensor.TYPE_ACCELEROMETER)}, bússola ${has(android.hardware.Sensor.TYPE_MAGNETIC_FIELD)}"
        val dMin = if (driftSince == 0L) 0f else driftAbs / ((SystemClock.elapsedRealtime() - driftSince) / 60000f).coerceAtLeast(0.05f)
        out += "Deriva descartada: %.1f°/min (anti-deriva ${if (antiDrift) "on" else "off"})".format(dMin)
        out += "Cabeça: $headMode · $headHz Hz · tela cheia: ${if (renderer.stereo) "VR Box" else "mono"}"
        out += "Controles Bluetooth: ESQ ${if (gamepad.leftPresent) "ok" else "—"} · DIR ${if (gamepad.rightPresent) "ok" else "—"} · último: ${gamepad.lastEvent}"
        out += "Rastreio: cor ${if (colorEnabled) "on" else "off"} · mãos ${if (handTracker != null) "disponível" else "indisponível"} · OpenCV ${if (openCvOk) "ok" else "falhou"}"
        out += "Shizuku: ${ShizukuHelper.status()}"
        out += "Corpo: ${if (bodyOn) "ligado" else "desligado"} · ${bodyLink.status} · quadros ${bodyLink.framesIn} · " + (if (bodyLink.lanActive()) "LAN direta" else "via broker") + " · ${bodyState.fps} FPS"
        out += "Gravador: " + (if (renderer.recOn) "gravando" else "parado") + " · microfone " + (if (micOn) "on" else "off")
        out += "Fundo: ${bgNames.getOrNull(renderer.bgMode) ?: renderer.bgMode} · modo jogo ${if (renderer.autoGameMode) "on" else "off"}"
        return out
    }

    /** Muda uma opção da câmera; não deixa mexer no formato/mão com a gravação em andamento. */
    private fun camSetting(change: () -> Pair<String, Boolean>) {
        if (renderer.recOn) { toast("Pare a gravação para mudar isso."); return }
        val (key, v) = change()
        prefs.edit().putBoolean(key, v).apply()
    }

    private fun toggleCam() {
        if (renderer.recOn) { toast("Pare a gravação para desligar a câmera."); return }
        val on = !renderer.camOn
        renderer.camOn = on
        if (on) renderer.requestCamBring()
        toast(if (on) "Câmera ligada, na sua frente. Pegue com a pinça (ZL/ZR) perto dela e leve para onde quiser." else "Câmera desligada.")
    }

    private val camControls: CameraControls by lazy {
        CameraControls({ renderer.camOn }, { toggleCam() }, { renderer.camPortrait }, { camSetting { renderer.camPortrait = !renderer.camPortrait; "camPortrait" to renderer.camPortrait } },
                                { if (renderer.camOn) renderer.requestCamBring() else toast("Ligue a câmera primeiro.") },
                                { if (renderer.camOn) renderer.requestCamSelfie() else toast("Ligue a câmera primeiro.") },
                                { renderer.camLevel }, { camSetting { renderer.camLevel = !renderer.camLevel; "camLevel" to renderer.camLevel } })
    }

    private fun toggleRecording() {
        if (renderer.recOn) { renderer.recReq = 2; return }
        if (micOn && !hasMicPermission()) runOnUiThread { micPermLauncher.launch(android.Manifest.permission.RECORD_AUDIO) }
        else renderer.recReq = 1
    }

    private var backupPw = ""
    private val exportLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val pw = backupPw; backupPw = ""
        Thread {
            try {
                val data = accounts.exportBackup(pw)
                contentResolver.openOutputStream(uri)?.use { it.write(data) }
                toast("Backup salvo.")
            } catch (e: Throwable) { toast("Falha ao salvar o backup: ${e.javaClass.simpleName}") }
        }.start()
    }
    private val importLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val data = try { contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: Throwable) { null }
        if (data == null) { toast("Não consegui ler o arquivo."); return@registerForActivityResult }
        askBackupPassword("Senha do backup") { pw ->
            Thread {
                if (accounts.importBackup(data, pw)) { toast("Backup restaurado."); runOnUiThread { recreate() } }
                else toast("Senha errada ou arquivo inválido.")
            }.start()
        }
    }

    private fun askBackupPassword(title: String, then: (String) -> Unit) {
        val pw = android.widget.EditText(this).apply {
            hint = "senha do backup"; setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this).setTitle(title).setView(pw)
            .setPositiveButton("OK") { _, _ -> val t = pw.text.toString(); if (t.length >= 6) then(t) else toast("Use pelo menos 6 caracteres.") }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun backupExport() = runOnUiThread {
        askBackupPassword("Escolha uma senha para o backup") { pw ->
            backupPw = pw
            try { exportLauncher.launch("dayly-backup.dayly") } catch (_: Throwable) { toast("Não consegui abrir o seletor de arquivos.") }
        }
    }

    private fun backupImport() = runOnUiThread {
        try { importLauncher.launch(arrayOf("*/*")) } catch (_: Throwable) { toast("Não consegui abrir o seletor de arquivos.") }
    }

    private fun accountLogout() { Thread { accounts.logout(); toast("Você saiu da conta. As configurações atuais continuam.") }.start() }

    private fun accountDelete() { accounts.delete(); toast("Conta apagada deste aparelho.") }

    private fun recenter() {
        sensorL?.recenterYaw(); sensorR?.recenterYaw()
        bodyCalNeeded = true
        headYaw0Deg = Math.toDegrees(atan2(-headGl[8].toDouble(), headGl[10].toDouble())).toFloat() - yawComp
        calib.originSet = true
        com.joyconxr.dock.DockLayout.reset()
        // dock, avatares e fundo ficam fixos no mundo recentralizado: "frente" passa a ser para onde você olha agora
        toast("Recentralizado: mãos, dock, fundo e avatares agora estão à sua frente.")
    }

    // ------------------------------------------------------------------ câmera

    /** A câmera às vezes para de entregar quadros depois de um tempo (calor, outro app, erro do driver): reinicia. */
    private fun watchCamera() {
        if (fullscreen) return
        val cs = cameraSource ?: return
        val now = SystemClock.uptimeMillis()
        if (now - lastFrameMs < 2500L || now - lastCamRestartMs < 6000L) return
        lastCamRestartMs = now
        try { cs.stop() } catch (_: Exception) {}
        cameraSource = null
        lastFrameMs = now
        startCamera()
        toast("Câmera parou de enviar imagem; reiniciada.")
    }

    private fun startCamera() {
        if (!openCvOk) { toast("OpenCV não inicializou."); return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            toast("Sem permissão de câmera: color tracking desativado.")
            return
        }
        if (cameraSource != null) return
        lastFrameMs = SystemClock.uptimeMillis()
        cameraSource = CameraFrameSource(this, this, ::onFrame).also { it.start() }
    }

    private fun onFrame(rgba: Mat) {
        lastFrameMs = SystemClock.uptimeMillis()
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

        if (colorEnabled && !handMode && !bodyArmsActive()) {
            try {
                blobL = trackerL.process(rgba)
                blobR = trackerR.process(rgba)
            } catch (e: Exception) {
                blobL = null; blobR = null
                trackerL.clearBackground(); trackerR.clearBackground()
            }
        } else { blobL = null; blobR = null }
        // cores parecidas (ex.: menta e azul-céu): os dois rastreadores podem travar no mesmo Joy-Con
        val bl = blobL; val br = blobR
        if (bl != null && br != null &&
            Math.hypot((bl.xNorm - br.xNorm).toDouble(), (bl.yNorm - br.yNorm).toDouble()) < 0.05) {
            if (bl.confidence >= br.confidence) blobR = null else blobL = null
        }
        val ht = handTracker
        if (ht != null && (handTrackingEnabled || handMode)) {
            try {
                val hands = ht.process(rgba)
                val feed = handTrackingEnabled || handMode
                handBlobL = if (feed) hands.first else null
                handBlobR = if (feed) hands.second else null
                val aspect = rgba.cols().toFloat() / rgba.rows()
                gestures.update(ht.lmLeft, ht.lmRight, SystemClock.uptimeMillis(), aspect)
                renderer.menuL = handMode && gestures.pointUpL
                renderer.menuR = handMode && gestures.pointUpR
            } catch (e: Throwable) {
                handTrackingEnabled = false; gesturesOn = false; handMode = false; renderer.handMode = false
                handBlobL = null
                handBlobR = null
                val reason = e.message?.take(140)?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                toast("Hand Tracking falhou (" + e.javaClass.simpleName + "): " + reason)
            }
        } else {
            handBlobL = null
            handBlobR = null
            renderer.menuL = false; renderer.menuR = false
        }

        val cm = CameraModel(fovDeg, rgba.cols(), rgba.rows(), calib.markerDiameterM)
        if (cm != camModel) camModel = cm

        frameCount++
        if ((renderer.passthroughOn || handsAppOpen) && frameCount % 2 == 0) feedPassthrough(rgba)
        if (!renderer.stereo && frameCount % 5 == 0) updatePreview(rgba)
    }

    // ------------------------------------------------------------------ online

    private val bgNames = arrayOf("GRADE", "SALA 360", "CÂMERA (MR)")

    private fun setBackground(mode: Int, persist: Boolean = true) {
        renderer.bgMode = mode
        renderer.passthroughOn = mode == 2
        if (mode == 2) { renderer.passFovDeg = fovDeg; startCamera() }
        if (persist) prefs.edit().putInt("bgMode", mode).apply()
    }

    private fun saveOnlineCfg() {
        prefs.edit().putString("onlineRoom", onlineCfg.room).putString("onlineName", onlineCfg.name)
            .putInt("onlineColor", onlineCfg.colorIdx).putInt("onlineShape", onlineCfg.shape)
            .putBoolean("onlinePass", onlineCfg.passthrough).putBoolean("onlineWorld", onlineCfg.world).apply()
        if (onlineSession.state != OnlineSession.State.IDLE) applyOnlineMode()
    }

    private fun startOnline(world: Boolean) {
        if (onlineSession.state != OnlineSession.State.IDLE) stopOnline()
        onlineCfg.world = world
        saveOnlineCfg()
        renderer.passFovDeg = fovDeg
        renderer.online = onlineSession
        applyOnlineMode()
        onlineSession.start(onlineCfg)
        toast("Conectando à sala ${onlineCfg.room}…")
    }

    /** Config → Rastreio → MODO MÃOS: liga/desliga o modo mãos (só mãos; Joy-Cons e rastreio por cor ficam parados). */
    private fun toggleHandMode() {
        if (handTracker == null) return
        handMode = !handMode
        renderer.handMode = handMode
        gestures.reset()
        if (handMode) {
            handBeforeMode = handTrackingEnabled
            handTrackingEnabled = true
            blobL = null; blobR = null
            toast("Modo mãos LIGADO: Joy-Cons e cor desligados. Aponte e faça pinça para clicar; 👆 abre o menu.")
        } else {
            handTrackingEnabled = handBeforeMode
            if (!handTrackingEnabled) { handBlobL = null; handBlobR = null }
            renderer.menuL = false; renderer.menuR = false
            toast("Modo mãos DESLIGADO: Joy-Cons e cor voltaram.")
        }
    }

    /** Em modo mãos: posição vem da câmera; a linha sai do ombro passando pela mão; pinça = ZL/ZR. */
    private fun handModePoses(nowMs: Long, camFresh: Boolean): Pair<HandPose, HandPose> {
        val raw = engine.update(nowMs, null, null,
            if (camFresh) handBlobL else null, if (camFresh) handBlobR else null)
        fun conv(p: HandPose, side: Int, pinch: Boolean): HandPose {
            if (!p.positionValid) return p.copy(buttons = JoyConButtons(0))
            val sh = if (side == 0) Vec3(-0.17f, -0.20f, 0.05f) else Vec3(0.17f, -0.20f, 0.05f)
            var dx = p.position.x - sh.x; var dy = p.position.y - sh.y; var dz = p.position.z - sh.z
            val l = Math.sqrt((dx * dx + dy * dy + dz * dz).toDouble()).toFloat().coerceAtLeast(1e-4f)
            dx /= l; dy /= l; dz /= l
            // GL (x, y, z) -> IMU (x, -z, y): frente = +Y, cima = +Z
            val ix = dx; val iy = -dz; val iz = dy
            val yaw = Math.atan2((-ix).toDouble(), iy.toDouble()) / 2.0
            val pitch = Math.asin(iz.toDouble().coerceIn(-1.0, 1.0)) / 2.0
            val qz = Quaternion(Math.cos(yaw).toFloat(), 0f, 0f, Math.sin(yaw).toFloat())
            val qx = Quaternion(Math.cos(pitch).toFloat(), Math.sin(pitch).toFloat(), 0f, 0f)
            val bit = if (side == 0) JoyConButtons.ZL else JoyConButtons.ZR
            return p.copy(orientation = qz * qx, orientationValid = true,
                buttons = JoyConButtons(if (pinch) bit else 0))
        }
        return Pair(conv(raw.first, 0, gestures.pinchL), conv(raw.second, 1, gestures.pinchR))
    }

    private fun activityText(): String = when {
        renderer.game.active -> "Jogando Beat Saber"
        renderer.arcade.active -> "Jogando um minijogo"
        renderer.worldMode && onlineSession.state == OnlineSession.State.IDLE -> "Explorando o mundo VR"
        onlineSession.state == OnlineSession.State.ONLINE && onlineCfg.world -> "No mundo VR (${onlineSession.peers.size + 1} na sala)"
        onlineSession.state == OnlineSession.State.ONLINE -> "Em realidade mista"
        else -> "Usando o Dayly"
    }

    private fun copyFriendCode() = runOnUiThread {
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Código de amigo Dayly", friends.myCode))
        toast("Código copiado: ${friends.myCode}")
    }

    private fun showAddFriendDialog() = runOnUiThread {
        val et = android.widget.EditText(this).apply {
            hint = "XXXX-XXXX-XXXX-XXXX-XXXX"; setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        }
        AlertDialog.Builder(this)
            .setTitle("Código de amigo")
            .setMessage("Cole o código que seu amigo copiou no app Amigos.")
            .setView(et)
            .setPositiveButton("Enviar pedido") { _, _ ->
                val err = friends.addByCode(et.text.toString())
                toast(err ?: "Pedido enviado. Ele precisa aceitar.")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun applyOnlineMode() {
        renderer.worldMode = onlineCfg.world
        setBackground(if (!onlineCfg.world && onlineCfg.passthrough) 2 else prefs.getInt("bgMode", 1), persist = false)
    }

    /** Mundo VR sem sala: explora sozinho (e se vê no espelho). */
    private fun toggleSolo() {
        if (renderer.worldMode && onlineSession.state == OnlineSession.State.IDLE) {
            mapCtl.exit()
            renderer.worldMode = false
            setBackground(prefs.getInt("bgMode", 1), persist = false)
            return
        }
        if (onlineSession.state != OnlineSession.State.IDLE) stopOnline()
        renderer.online = null
        renderer.worldMode = true
        renderer.rigX = 0f; renderer.rigZ = -3.5f; renderer.rigYaw = 0f   // de frente para o espelho
        setBackground(prefs.getInt("bgMode", 1), persist = false)
        toast("Mundo VR sem sala. Ande até o espelho (à frente).")
    }

    private fun stopOnline() {
        mapCtl.exit()
        onlineSession.stop()
        renderer.worldMode = false
        renderer.online = null
        setBackground(prefs.getInt("bgMode", 1), persist = false)
    }

    private fun showNameDialog() = runOnUiThread {
        val et = android.widget.EditText(this).apply {
            setText(onlineCfg.name); setSingleLine(true)
            filters = arrayOf(android.text.InputFilter.LengthFilter(16))
        }
        AlertDialog.Builder(this)
            .setTitle("Seu nome no avatar")
            .setView(et)
            .setPositiveButton("OK") { _, _ ->
                val n = et.text.toString().trim()
                if (n.isNotEmpty()) { onlineCfg.name = n; saveOnlineCfg() }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun feedPassthrough(rgba: Mat) {
        val pm = passMat ?: Mat().also { passMat = it }
        Imgproc.resize(rgba, pm, Size(480.0, 360.0), 0.0, 0.0, Imgproc.INTER_AREA)
        val bmp = passSrc ?: Bitmap.createBitmap(480, 360, Bitmap.Config.ARGB_8888).also { passSrc = it }
        Utils.matToBitmap(pm, bmp)
        // aura neon ciano nas mãos (usa os pontos do MediaPipe, então precisa do rastreio de mãos ligado)
        val hands = handTracker?.landmarks.orEmpty()
        if (auraOn && hands.isNotEmpty()) aura.draw(Canvas(bmp), bmp.width, bmp.height, hands)
        if (renderer.passthroughOn) renderer.submitCameraFrame(bmp)
        if (handsAppOpen) synchronized(auraFrame.lock) {
            var fb = auraFrame.bmp
            if (fb == null || fb.width != bmp.width || fb.height != bmp.height) {
                fb = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888); auraFrame.bmp = fb
            }
            Canvas(fb!!).drawBitmap(bmp, 0f, 0f, null)
        }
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
        prefs.edit().putInt("modelL2", modelIdx[0]).putInt("modelR2", modelIdx[1]).apply()
        for (sd in sides) loadModelInto(sd, index)
    }

    private fun applyStoredModels() {
        modelIdx[0] = prefs.getInt("modelL2", 0)
        modelIdx[1] = prefs.getInt("modelR2", 0)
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
                modelIdx[side] = ControllerModels.BOX_INDEX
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
        if (wiiOn) wii.bodyOk = bodyOn && bodyState.recent(4000)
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

        if (overlay.visibility != View.VISIBLE) return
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
        val tNow = SystemClock.uptimeMillis()
        if (tNow - headHzAt >= 1000L) { headHz = headEvents; headEvents = 0; headHzAt = tNow }
        sb.append("Cabeça: ").append(headMode).append(" · ").append(headHz).append(" Hz\n")
        sb.append("Shizuku: ").append(when (ShizukuHelper.status()) {
            ShizukuHelper.Status.NOT_RUNNING -> "não está rodando"
            ShizukuHelper.Status.NO_PERMISSION -> "rodando, falta permissão (botão SHIZUKU)"
            ShizukuHelper.Status.READY -> "pronto"
        }).append(if (shizukuInfo.isNotEmpty()) " | $shizukuInfo" else "").append('\n')
        sb.append("Entrada Android: ESQ ").append(if (gamepad.leftPresent) "ok" else "—")
            .append(" | DIR ").append(if (gamepad.rightPresent) "ok" else "—")
            .append("  (").append(gamepad.summary).append(")\n")
        sb.append("Último botão: ").append(gamepad.lastEvent).append("\n")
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
        if (wiiOn) { headEvents++; return }   // DayWII: a visão fica parada (o ponteiro vem do braço/Joy-Con)
        val (ax, ay) = when (display?.rotation) {
            Surface.ROTATION_270 -> Pair(SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X)
            Surface.ROTATION_0 -> Pair(SensorManager.AXIS_X, SensorManager.AXIS_Y)
            Surface.ROTATION_180 -> Pair(SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y)
            else -> Pair(SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X)  // ROTATION_90
        }
        SensorManager.remapCoordinateSystem(rIn, ax, ay, rOut)
        Matrix.transposeM(rCol, 0, rOut, 0)                 // linha-principal -> coluna-principal
        Matrix.multiplyMM(headGl, 0, enuToGl, 0, rCol, 0)   // ENU -> GL

        if (antiDrift) {
            val phi = Math.toDegrees(atan2(headGl[8].toDouble(), headGl[10].toDouble())).toFloat()
            val pitch = Math.toDegrees(Math.asin((-headGl[9]).toDouble().coerceIn(-1.0, 1.0))).toFloat()
            val nowNs = SystemClock.elapsedRealtimeNanos()
            if (anchorNs == 0L) { anchorPhi = phi; anchorPitch = pitch; anchorNs = nowNs }
            else if (nowNs - anchorNs >= 150_000_000L) {
                val dt = (nowNs - anchorNs) / 1e9f
                var dPhi = phi - anchorPhi
                while (dPhi > 180f) dPhi -= 360f
                while (dPhi < -180f) dPhi += 360f
                val speed = Math.hypot(dPhi.toDouble(), (pitch - anchorPitch).toDouble()).toFloat() / dt
                if (speed < 5.0f) {                           // quase parado (até 5°/s): o giro lateral medido é deriva
                    yawComp -= dPhi
                    if (driftSince == 0L) driftSince = SystemClock.elapsedRealtime()
                    driftAbs += Math.abs(dPhi)
                }
                anchorPhi = phi; anchorPitch = pitch; anchorNs = nowNs
            }
        }
        Matrix.setRotateM(yawFixM, 0, headYaw0Deg + yawComp, 0f, 1f, 0f)
        val result = FloatArray(16)   // o renderer guarda a referência: precisa ser um array novo por amostra
        Matrix.multiplyMM(result, 0, yawFixM, 0, headGl, 0)
        renderer.headRotation = result
        headEvents++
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
                sm.registerListener(this, game, SensorManager.SENSOR_DELAY_FASTEST)
                headMode = "giroscópio"
            }
            !forceDigital && rot != null && sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null -> {
                sm.registerListener(this, rot, SensorManager.SENSOR_DELAY_FASTEST)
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
        friends.start()
        if (bodyOn) startBodyLink()
        lastFrameMs = SystemClock.uptimeMillis()
        if (!fullscreen) startHeadSensors()
        gamepad.start()
        ui.post(hudTick)
    }

    override fun onPause() {
        super.onPause()
        try { accounts.saveProfile() } catch (_: Throwable) {}
        bodyLink.stop()
        gamepad.stop()
        ui.removeCallbacks(hudTick)
        sm.unregisterListener(this)
        digitalGyro?.stop()
        friends.stop()
        glView.onPause()
    }

    // ---- TV / segunda tela: o celular fica em VR Box, a TV recebe 16:9
    private var tvPresentation: com.joyconxr.ui.TvPresentation? = null
    private var tvListener: android.hardware.display.DisplayManager.DisplayListener? = null

    private fun setupTvOutput() {
        val dm = getSystemService(DISPLAY_SERVICE) as android.hardware.display.DisplayManager
        tvListener = object : android.hardware.display.DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) { runOnUiThread { refreshTvDisplay() } }
            override fun onDisplayRemoved(id: Int) { runOnUiThread { refreshTvDisplay() } }
            override fun onDisplayChanged(id: Int) {}
        }
        dm.registerDisplayListener(tvListener, null)
        refreshTvDisplay()
    }

    private fun refreshTvDisplay() {
        try {
            val d = if (renderer.extEnabled) com.joyconxr.ui.TvPresentation.findDisplay(this) else null
            val cur = tvPresentation
            if (d == null) {
                cur?.dismiss(); tvPresentation = null
                renderer.extSurface = null
                if (wiiOn) { exitDayWii(); toast("A TV foi desconectada: DayWII encerrado.") }
                return
            }
            if (cur != null && cur.display.displayId == d.displayId) return
            cur?.dismiss()
            val p = com.joyconxr.ui.TvPresentation(this, d) { surf, w, h ->
                renderer.extW = w; renderer.extH = h; renderer.extSurface = surf
            }
            tvPresentation = p
            p.show()
        } catch (e: Throwable) {
            toast("TV: " + (e.message ?: e.javaClass.simpleName))
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { tvListener?.let { (getSystemService(DISPLAY_SERVICE) as android.hardware.display.DisplayManager).unregisterDisplayListener(it) } } catch (_: Throwable) {}
        try { tvPresentation?.dismiss() } catch (_: Throwable) {}
        renderer.extSurface = null
        dock?.stop()
        worldComputer?.stop()
        emrdCtl.stop()
        cameraSource?.stop()
        renderer.game.release()
        renderer.arcade.release()
        stopSource()
        if (openCvOk) { trackerL.release(); trackerR.release() }
        handTracker?.close()
        previewMat?.release()
        passMat?.release()
        aura.release()
        onlineSession.stop()
    }
}