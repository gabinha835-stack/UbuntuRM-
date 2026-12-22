package com.joyconxr.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.joyconxr.bluetooth.JoyConSide
import com.joyconxr.core.Quaternion
import com.joyconxr.dock.Dock
import com.joyconxr.tracking.Anchor
import com.joyconxr.bluetooth.JoyConButtons
import com.joyconxr.tracking.HandPose
import com.joyconxr.tracking.PositionQuality
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Renderiza a cena. Dois modos:
 *  - estéreo (VR Box): metade esquerda/direita da tela, câmera na cabeça, sem correção de lente
 *    (a distorção de barril ainda não foi implementada);
 *  - normal: 1ª pessoa (câmera na cabeça) ou 3ª pessoa (câmera orbital fixa com a cabeça desenhada).
 *
 * Mundo em convenção OpenGL: X direita, Y cima, -Z à frente. O chão fica em y = FLOOR_Y.
 */
class VRRenderer : GLSurfaceView.Renderer {

    /** Rotação cabeça -> mundo (matriz 4x4 coluna-principal). Substituir o array inteiro a cada update. */
    @Volatile var headRotation: FloatArray = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    @Volatile var stereo = false
    @Volatile var firstPerson = true
    @Volatile var poseProvider: (() -> Pair<HandPose, HandPose>)? = null
    @Volatile var dock: Dock? = null
    /** true enquanto a tela do celular está sendo tocada (clique do ponteiro do dock). */
    @Volatile var tapDown = false
    /** Posição normalizada da palma na imagem da câmera (x,y), sem filtro adicional. */

    val left = VirtualController3D(JoyConSide.LEFT)
    val right = VirtualController3D(JoyConSide.RIGHT)

    val game = SaberGame()
    /** Modo jogo automático: dentro do Beat Saber some o ambiente (sala/câmera) e os braços; fica a grade da primeira versão. */
    @Volatile var autoGameMode = true
    private val gameClean get() = autoGameMode && game.active
    var onPlusClick: (() -> Unit)? = null
        set(v) { field = v; dockR.onPlusClick = v }
    var onMinusHold: (() -> Unit)? = null
        set(v) { field = v; dockR.onMinusHold = v }

    // ---- modo mãos (sinal de paz): linha saindo da mão, pinça = clique, menus + e − no 👆
    @Volatile var handMode = false
    @Volatile var menuL = false     // mão esquerda mostrando o menu "−" (recentralizar)
    @Volatile var menuR = false     // mão direita mostrando o menu "+" (realidade mista)
    private var menuTex = IntArray(2)
    private var menuHover = BooleanArray(2)
    private var prevPinchL = false
    private var prevPinchR = false
    private val menuModel = FloatArray(16)
    private val mc = FloatArray(3)

    private fun menuBitmap(glyph: String, caption: String): Bitmap {
        val b = Bitmap.createBitmap(128, 160, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color = 0xE6102030.toInt(); c.drawCircle(64f, 64f, 60f, p)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 6f; p.color = 0xFF00E5FF.toInt(); c.drawCircle(64f, 64f, 58f, p)
        p.style = android.graphics.Paint.Style.FILL; p.color = Color.WHITE; p.textAlign = android.graphics.Paint.Align.CENTER
        p.isFakeBoldText = true; p.textSize = 84f; c.drawText(glyph, 64f, 92f, p)
        p.textSize = 26f; p.color = 0xFF00E5FF.toInt(); c.drawText(caption, 64f, 152f, p)
        return b
    }

    /** Menu aberto + pinça (de qualquer mão) executa a função do menu: esquerda "−" recentra, direita "+" alterna MR. */
    private fun updateHandMenus(head: FloatArray, poses: Pair<HandPose, HandPose>) {
        val pinchL = poses.first.buttons.pressed(JoyConButtons.ZL)
        val pinchR = poses.second.buttons.pressed(JoyConButtons.ZR)
        menuHover[0] = false; menuHover[1] = false
        val edgeL = pinchL && !prevPinchL
        val edgeR = pinchR && !prevPinchR
        prevPinchL = pinchL; prevPinchR = pinchR
        if (!edgeL && !edgeR) return
        // prefere o menu da própria mão que fez a pinça; senão o da outra
        val m = when {
            edgeL && menuL -> 0
            edgeR && menuR -> 1
            edgeL && menuR -> 1
            edgeR && menuL -> 0
            else -> return
        }
        if (m == 1) onPlusClick?.invoke() else onMinusHold?.invoke()
        if (m == 0) menuL = false else menuR = false
    }

    private fun drawHandMenus(head: FloatArray) {
        for (m in 0..1) {
            val shown = if (m == 0) menuL else menuR
            val ctrl = if (m == 0) left else right
            if (!shown || ctrl.pose?.positionValid != true) continue
            if (menuTex[m] == 0) {
                menuTex[m] = gl.createTexture()
                gl.uploadTexture(menuTex[m], if (m == 0) menuBitmap("−", "CENTRO") else menuBitmap("+", "MR"))
            }
            val hand = if (m == 0) modelL else modelR
            System.arraycopy(head, 0, menuModel, 0, 16)
            menuModel[12] = hand[12] + head[4] * 0.12f; menuModel[13] = hand[13] + head[5] * 0.12f; menuModel[14] = hand[14] + head[6] * 0.12f
            val sz = if (menuHover[m]) 0.16f else 0.13f
            GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            gl.texturedQuad(vp, menuModel, sz, sz * 1.25f, menuTex[m], 1f)
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        }
    }

    // ---- mundo virtual (VR chat): andar com o analógico
    @Volatile var rigX = 0f
    @Volatile var rigZ = 0f
    @Volatile var rigYaw = 0f
    private var prevTurn = 0
    private var mirrorOn = false
    private val worldM = FloatArray(16)
    private val vpW = FloatArray(16)
    private val worldGrid: FloatArray by lazy {
        val pts = ArrayList<Float>()
        for (i in -20..20) {
            pts += listOf(i.toFloat(), FLOOR_Y + 0.003f, -20f, i.toFloat(), FLOOR_Y + 0.003f, 20f)
            pts += listOf(-20f, FLOOR_Y + 0.003f, i.toFloat(), 20f, FLOOR_Y + 0.003f, i.toFloat())
        }
        pts.toFloatArray()
    }
    @Volatile var worldMode = false
        set(v) {
            if (v && !field) {   // ponto de partida diferente para cada jogador, olhando para a praça
                val a = Math.abs((online?.myId ?: "x").hashCode() % 360).toFloat()
                val rad = Math.toRadians(a.toDouble())
                rigX = (3.5 * Math.sin(rad)).toFloat(); rigZ = (3.5 * Math.cos(rad)).toFloat(); rigYaw = a
            }
            field = v
        }

    /** Tela cheia: os analógicos movem os controles, então o D-pad esquerdo anda. */
    @Volatile var dpadMove = false

    private fun locomote(l: HandPose, r: HandPose, head: FloatArray, dt: Float) {
        val sx: Float; val sy: Float
        if (dpadMove) {
            sx = (if (l.buttons.pressed(JoyConButtons.RIGHT)) 1f else 0f) - (if (l.buttons.pressed(JoyConButtons.LEFT)) 1f else 0f)
            sy = (if (l.buttons.pressed(JoyConButtons.UP)) 1f else 0f) - (if (l.buttons.pressed(JoyConButtons.DOWN)) 1f else 0f)
        } else { sx = l.stick.first; sy = l.stick.second }
        // Joy-Con avulso espelhado manda o mesmo analógico nos dois lados: só anda; gira com L/R
        val mirrored = dpadMove || l.stick == r.stick
        var turn = 0
        if (!mirrored) { if (r.stick.first > 0.7f) turn = 1 else if (r.stick.first < -0.7f) turn = -1 }
        if (l.buttons.pressed(JoyConButtons.L) || r.buttons.pressed(JoyConButtons.L)) turn = -1
        if (l.buttons.pressed(JoyConButtons.R) || r.buttons.pressed(JoyConButtons.R)) turn = 1
        if (turn != 0 && prevTurn == 0) rigYaw = (rigYaw - turn * 30f) % 360f   // 30° por toque (conforto)
        prevTurn = turn

        if (sx == 0f && sy == 0f) return
        var fx = -head[8]; var fz = -head[10]
        var rx = head[0]; var rz = head[2]
        val fl = Math.hypot(fx.toDouble(), fz.toDouble()).toFloat().coerceAtLeast(1e-4f)
        val rl = Math.hypot(rx.toDouble(), rz.toDouble()).toFloat().coerceAtLeast(1e-4f)
        fx /= fl; fz /= fl; rx /= rl; rz /= rl
        val lx = fx * sy + rx * sx
        val lz = fz * sy + rz * sx
        val th = Math.toRadians(rigYaw.toDouble())
        val c = Math.cos(th).toFloat(); val sn = Math.sin(th).toFloat()
        val speed = 2.2f * dt
        rigX = (rigX + (lx * c + lz * sn) * speed).coerceIn(-18f, 18f)
        rigZ = (rigZ + (-lx * sn + lz * c) * speed).coerceIn(-18f, 18f)
    }

    /** Meu avatar, usado pelo espelho (configuração de cor/forma/nome). */
    @Volatile var selfConfig: com.joyconxr.net.OnlineConfig? = null
    private val reflM = FloatArray(16)
    private val vpRefl = FloatArray(16)

    private fun drawMirrorWall(w: FloatArray) {
        val z = MIRROR_Z; val f = FLOOR_Y
        fun wall(cx: Float, cy: Float, bw: Float, bh: Float) {
            Matrix.setIdentityM(model, 0); Matrix.translateM(model, 0, cx, cy, z - 0.15f)
            gl.box(w, model, bw, bh, 0.3f, 0.16f, 0.12f, 0.26f, 1f)
        }
        wall(-4.3f, f + 2.25f, 5.4f, 4.7f)
        wall(4.3f, f + 2.25f, 5.4f, 4.7f)
        wall(0f, f + 3.575f, 3.2f, 2.05f)
        wall(0f, f + 0.025f, 3.2f, 0.25f)
        fun frame(cx: Float, cy: Float, bw: Float, bh: Float) {
            Matrix.setIdentityM(model, 0); Matrix.translateM(model, 0, cx, cy, z + 0.03f)
            gl.box(w, model, bw, bh, 0.06f, 0.95f, 0.72f, 0.22f, 1f)
        }
        frame(-1.64f, f + 1.35f, 0.08f, 2.56f); frame(1.64f, f + 1.35f, 0.08f, 2.56f)
        frame(0f, f + 2.59f, 3.36f, 0.08f); frame(0f, f + 0.11f, 3.36f, 0.08f)
    }

    private fun drawMirrorGlass(w: FloatArray) {
        Matrix.setIdentityM(model, 0); Matrix.translateM(model, 0, 0f, FLOOR_Y + 1.35f, MIRROR_Z + 0.005f)
        gl.box(w, model, 3.2f, 2.4f, 0.004f, 0.55f, 0.75f, 1f, 0.10f)
    }

    private fun drawWorldProps(w: FloatArray, refl: Boolean = false) {
        if (!refl) {
        // chão e grade
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, 0f, FLOOR_Y - 0.06f, 0f)
        gl.box(w, model, 44f, 0.1f, 44f, 0.07f, 0.11f, 0.17f, 1f)
        gl.lines(w, identity, worldGrid, worldGrid.size, 0.16f, 0.30f, 0.42f, 1f, 1f)
        drawMirrorWall(w)
        }
        // praça central
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, 0f, FLOOR_Y + 0.03f, 0f)
        gl.box(w, model, 7f, 0.06f, 7f, 0.16f, 0.30f, 0.46f, 1f)
        Matrix.translateM(model, 0, 0f, 0.04f, 0f)
        gl.box(w, model, 2.2f, 0.05f, 2.2f, 0.95f, 0.72f, 0.22f, 1f)
        // colunas ao redor
        for (i in 0 until 12) {
            val a = i * (Math.PI * 2 / 12)
            val pz = (Math.cos(a) * 15).toFloat()
            if (refl && pz < MIRROR_Z + 0.6f) continue   // atrás do espelho: não é refletido
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, (Math.sin(a) * 15).toFloat(), FLOOR_Y + 3.5f, pz)
            val r = 0.5f + 0.5f * Math.sin(a).toFloat(); val g = 0.5f + 0.5f * Math.sin(a + 2.1).toFloat()
            val b = 0.5f + 0.5f * Math.sin(a + 4.2).toFloat()
            gl.box(w, model, 0.8f, 7f, 0.8f, 0.25f + r * 0.5f, 0.25f + g * 0.5f, 0.25f + b * 0.5f, 1f)
        }
        // cubos flutuantes girando
        val t = (System.nanoTime() / 1_000_000_000.0)
        for (i in 0 until 4) {
            val a = i * (Math.PI / 2) + t * 0.2
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, (Math.sin(a) * 5).toFloat(), FLOOR_Y + 2.2f + 0.3f * Math.sin(t + i).toFloat(), (Math.cos(a) * 5).toFloat())
            Matrix.rotateM(model, 0, (t * 40 + i * 30).toFloat(), 0.3f, 1f, 0.2f)
            gl.box(w, model, 0.5f, 0.5f, 0.5f, 0.9f, 0.4f + 0.1f * i, 0.8f - 0.15f * i, 1f)
        }
    }

    // ---- modo online / passthrough
    @Volatile var online: com.joyconxr.net.OnlineSession? = null
    @Volatile var passthroughOn = false
    @Volatile var passFovDeg = 65f
    private var avatars: AvatarRenderer? = null
    private val passLock = Any()
    private var passBmp: Bitmap? = null
    private var passDirty = false
    private var passTex = 0
    private var passAspect = 4f / 3f

    /** Chamado pela thread de análise da câmera: copia o quadro para mostrar ao fundo. */
    fun submitCameraFrame(src: Bitmap) {
        synchronized(passLock) {
            var b = passBmp
            if (b == null || b.width != src.width || b.height != src.height) {
                b = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
                passBmp = b
            }
            Canvas(b).drawBitmap(src, 0f, 0f, null)
            passDirty = true
        }
    }
    private var lastFrameNs = 0L

    private val gl = GlDraw()
    private val dockR = DockRenderer(gl)
    private val modelL = FloatArray(16)
    private val modelR = FloatArray(16)
    private var width = 1
    private var height = 1

    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val vp = FloatArray(16)
    private val headInv = FloatArray(16)
    private val tmp = FloatArray(16)
    private val model = FloatArray(16)
    private val rot = FloatArray(16)
    private val vec = FloatArray(4)
    private val out = FloatArray(4)
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val gridPts: FloatArray = buildGrid()
    private val line = FloatArray(6)

    override fun onSurfaceCreated(unused: GL10?, config: EGLConfig?) {
        gl.init()
        dockR.init()
        game.initGl(gl)
        avatars = AvatarRenderer(gl)
        vrmCurrent?.invalidateGl()
        avatars?.vrm = vrmCurrent
        dockR.onCloseGame = { game.requestStop() }
        passTex = 0
        envTex = 0
        passDirty = true
    }

    override fun onSurfaceChanged(unused: GL10?, w: Int, h: Int) {
        width = w; height = h
    }

    /** Rastreio de corpo (Dayly Body); null = desligado. */
    @Volatile var bodyState: com.joyconxr.body.BodyState? = null

    @Volatile private var vrmCurrent: VrmModel? = null
    @Volatile private var vrmOld: VrmModel? = null
    @Volatile private var vrmDirty = false

    /** Troca o avatar .vrm do jogador local (null = avatar de blocos). Pode ser chamado de qualquer thread. */
    fun setVrm(m: VrmModel?) { vrmOld = vrmCurrent; vrmCurrent = m; vrmDirty = true }

    override fun onDrawFrame(unused: GL10?) {
        if (vrmDirty) {
            vrmDirty = false
            vrmOld?.releaseGl(); vrmOld = null
            avatars?.vrm = vrmCurrent
        }
        if (worldMode) GLES20.glClearColor(0.03f, 0.06f, 0.16f, 1f) else GLES20.glClearColor(0.04f, 0.05f, 0.08f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val poses = poseProvider?.invoke()
        poses?.let { (l, r) -> left.pose = l; right.pose = r }

        val head = headRotation
        val d = dock
        poses?.let {
            computeModel(head, left, modelL)
            computeModel(head, right, modelR)
        }
        val nowNs = System.nanoTime()
        val frameDt = if (lastFrameNs == 0L) 0.016f else (nowNs - lastFrameNs) / 1e9f
        lastFrameNs = nowNs
        dockR.gameMode = game.active
        if (handMode && poses != null) updateHandMenus(head, poses)
        val bs = bodyState
        val myLegs = if (bs != null && bs.active()) bs.legs.copyOf() else null
        avatars?.setSelfLegs(myLegs)
        if (worldMode) selfConfig?.let { cfg ->
            val lv0 = poses?.first?.let { it.positionValid || it.orientationValid } == true
            val rv0 = poses?.second?.let { it.positionValid || it.orientationValid } == true
            avatars?.updateSelf(head, modelL, lv0, modelR, rv0, cfg, rigX, rigZ, rigYaw)
        }
        if (worldMode && poses != null && d?.visible != true && !game.active) locomote(poses.first, poses.second, head, frameDt)
        game.update(frameDt, d?.visible == true, modelL, modelR)

        if (d != null && poses != null) {
            dockR.update(d, poses.first, poses.second, head, modelL, modelR, left.muzzleZ, right.muzzleZ,
                tapDown)
        }
        Matrix.transposeM(headInv, 0, head, 0)

        online?.let { sess ->
            val lv = poses?.first?.let { it.positionValid || it.orientationValid } == true
            val rv = poses?.second?.let { it.positionValid || it.orientationValid } == true
            sess.legs = myLegs; sess.rigX = rigX; sess.rigZ = rigZ; sess.rigYaw = rigYaw; sess.worldMode = worldMode
            sess.publish(head, modelL, lv, modelR, rv)
            avatars?.update(sess, frameDt)
        }
        val showPass = passthroughOn && (stereo || firstPerson) && !worldMode && !gameClean
        if (showPass) {
            synchronized(passLock) {
                val b = passBmp
                if (passDirty && b != null) {
                    if (passTex == 0) passTex = gl.createTexture()
                    gl.uploadTexture(passTex, b)
                    passAspect = b.width.toFloat() / b.height
                    passDirty = false
                }
            }
        }
        passActive = showPass && passTex != 0

        if (stereo) {
            val halfW = width / 2
            val aspect = halfW.toFloat() / height
            Matrix.perspectiveM(proj, 0, 90f, aspect, 0.05f, 50f)
            for (eye in 0..1) {
                GLES20.glViewport(eye * halfW, 0, halfW, height)
                val ex = if (eye == 0) -IPD / 2f else IPD / 2f
                Matrix.setIdentityM(tmp, 0)
                Matrix.translateM(tmp, 0, -ex, 0f, 0f)
                Matrix.multiplyMM(view, 0, tmp, 0, headInv, 0)
                Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
                drawScene(head, drawHead = false)
            }
        } else {
            GLES20.glViewport(0, 0, width, height)
            Matrix.perspectiveM(proj, 0, 70f, width.toFloat() / height, 0.05f, 50f)
            if (firstPerson) {
                System.arraycopy(headInv, 0, view, 0, 16)
            } else {
                Matrix.setLookAtM(view, 0, 0f, 0.7f, 2.2f, 0f, -0.5f, -0.5f, 0f, 1f, 0f)
            }
            Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
            drawScene(head, drawHead = !firstPerson)
        }
        handleRecording(head)
    }

    // ---- gravação 16:9 (ver SceneRecorder)
    @Volatile var recReq = 0                       // 1 = iniciar, 2 = parar
    @Volatile var recorderFactory: (() -> SceneRecorder)? = null
    @Volatile var onRecEvent: ((String) -> Unit)? = null
    @Volatile var recMs = 0L
    @Volatile var recOn = false
    private var recorder: SceneRecorder? = null
    @Volatile var recMuted = false
    @Volatile var recHasAudio = false

    private fun handleRecording(head: FloatArray) {
        val req = recReq
        if (req == 1 && recorder == null) {
            recReq = 0
            val r = recorderFactory?.invoke()
            if (r != null && r.start()) { recorder = r; recOn = true; recHasAudio = r.hasAudio; onRecEvent?.invoke(if (r.hasAudio) "Gravando em 16:9 com microfone." else "Gravando em 16:9 (sem áudio).") }
            else { recOn = false; onRecEvent?.invoke("Não consegui iniciar a gravação: " + (r?.error ?: "sem gravador")) }
        }
        val r = recorder ?: run { if (req == 2) recReq = 0; return }
        r.muted = recMuted
        if (r.due()) {
            r.frame {
                GLES20.glViewport(0, 0, r.width, r.height)
                if (worldMode) GLES20.glClearColor(0.03f, 0.06f, 0.16f, 1f) else GLES20.glClearColor(0.04f, 0.05f, 0.08f, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
                Matrix.perspectiveM(proj, 0, 58.7f, r.width.toFloat() / r.height, 0.05f, 50f)
                System.arraycopy(headInv, 0, view, 0, 16)
                Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
                drawScene(head, drawHead = false)
            }
            GLES20.glViewport(0, 0, width, height)
        }
        recMs = r.elapsedMs()
        if (req == 2 || r.error != null) {
            recReq = 0
            val err = r.error
            val ok = r.stop()
            recorder = null; recOn = false
            onRecEvent?.invoke(if (ok) "Vídeo salvo em Filmes/Dayly." else "Gravação falhou" + (err?.let { ": $it" } ?: ": nenhum quadro."))
        }
    }

    /** 0 = grade, 1 = sala 360°, 2 = câmera (realidade mista). */
    @Volatile var bgMode = 1
    @Volatile var envBitmap: Bitmap? = null
    private var envTex = 0
    private val skyVp = FloatArray(16)
    private val skyView = FloatArray(16)

    private fun drawSky() {
        val b = envBitmap
        if (envTex == 0 && b != null) {
            envTex = gl.createTexture()
            gl.uploadTexture(envTex, b)
        }
        if (envTex == 0) return
        System.arraycopy(view, 0, skyView, 0, 16)
        skyView[12] = 0f; skyView[13] = 0f; skyView[14] = 0f
        Matrix.multiplyMM(skyVp, 0, proj, 0, skyView, 0)
        gl.skySphere(skyVp, envTex)
    }

    private var passActive = false
    private val passModel = FloatArray(16)

    private fun drawPassthrough() {
        // fixa na cabeça (só a projeção), a 3 m; tamanho = campo de visão da câmera
        val d = 3f
        val w = 2f * d * Math.tan(Math.toRadians(passFovDeg / 2.0)).toFloat()
        Matrix.setIdentityM(passModel, 0)
        Matrix.translateM(passModel, 0, 0f, 0f, -d)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        gl.texturedQuad(proj, passModel, w, w / passAspect, passTex, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun drawScene(head: FloatArray, drawHead: Boolean) {
        if (gameClean && !worldMode) { drawSceneBody(head, drawHead, true); return }
        if (passActive) {
            drawPassthrough()
            drawSceneBody(head, drawHead, false)
            return
        }
        if (worldMode) {
            drawSceneBody(head, drawHead, false)
            return
        }
        if (bgMode == 1 && envBitmap != null) {
            drawSky()
            drawSceneBody(head, drawHead, false)
            return
        }
        drawSceneBody(head, drawHead, true)
    }

    private fun drawSceneBody(head: FloatArray, drawHead: Boolean, grid: Boolean) {
        if (worldMode) {
            // o mundo é movido ao redor de nós: mãos e dock continuam presos à cabeça
            Matrix.setIdentityM(worldM, 0)
            Matrix.rotateM(worldM, 0, -rigYaw, 0f, 1f, 0f)
            Matrix.translateM(worldM, 0, -rigX, 0f, -rigZ)
            Matrix.multiplyMM(vpW, 0, vp, 0, worldM, 0)
            drawWorldProps(vpW)
            // espelho: reflete a cena pelo plano z = MIRROR_Z (só vale vendo pela frente)
            mirrorOn = rigZ > MIRROR_Z + 0.2f
            if (mirrorOn) {
                Matrix.setIdentityM(reflM, 0)
                Matrix.translateM(reflM, 0, 0f, 0f, 2f * MIRROR_Z)
                Matrix.scaleM(reflM, 0, 1f, 1f, -1f)
                Matrix.multiplyMM(vpRefl, 0, vpW, 0, reflM, 0)
                drawWorldProps(vpRefl, true)
            }
        } else System.arraycopy(vp, 0, vpW, 0, 16)
        // grade do chão
        if (grid) gl.lines(vp, identity, gridPts, gridPts.size, 0.25f, 0.30f, 0.38f, 1f, 1f)

        // eixos X (vermelho), Y (verde), Z (azul) à frente, no chão
        if (grid) {
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, 0f, FLOOR_Y, -1.5f)
            axisLine(0.5f, 0f, 0f, 1f, 0.2f, 0.2f)
            axisLine(0f, 0.5f, 0f, 0.2f, 1f, 0.2f)
            axisLine(0f, 0f, 0.5f, 0.3f, 0.5f, 1f)
        }

        if (drawHead) {
            System.arraycopy(head, 0, model, 0, 16)
            gl.box(vp, model, 0.18f, 0.22f, 0.20f, 0.55f, 0.55f, 0.6f, 0.9f)
            // "nariz" = direção do olhar (-Z)
            Matrix.translateM(tmp, 0, model, 0, 0f, 0f, -0.13f)
            gl.box(vp, tmp, 0.04f, 0.04f, 0.06f, 1f, 0.8f, 0.2f)
        }

        game.drawWorld(gl, vp)
        if (online != null) avatars?.draw(vpW, worldMode, if (worldMode) rigX else 0f, if (worldMode) rigZ else 0f)
        if (worldMode && mirrorOn) {
            avatars?.drawReflected(vpRefl, rigX, 2f * MIRROR_Z - rigZ, MIRROR_Z, online != null)
            drawMirrorGlass(vpW)
        }
        drawHand(left, head)
        drawHand(right, head)
        if (handMode) drawHandMenus(head)
        dock?.let { dockR.draw(vp, it) }
    }

    private fun axisLine(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float) {
        line[0] = 0f; line[1] = 0f; line[2] = 0f; line[3] = x; line[4] = y; line[5] = z
        gl.lines(vp, model, line, 6, r, g, b, 1f, 3f)
    }

    /** Matriz mundo da mão (posição + orientação). Falso se ainda não há pose. */
    private fun computeModel(head: FloatArray, ctrl: VirtualController3D, dst: FloatArray): Boolean {
        val p = ctrl.pose ?: return false
        var px = p.position.x; var py = p.position.y; var pz = p.position.z
        if (p.anchor == Anchor.HEAD) {
            vec[0] = px; vec[1] = py; vec[2] = pz; vec[3] = 1f
            Matrix.multiplyMV(out, 0, head, 0, vec, 0)
            px = out[0]; py = out[1]; pz = out[2]
        }
        // orientação: IMU (Z para cima) -> GL (Y para cima)
        val q = if (p.orientationValid) QM * p.orientation * QM_INV else Quaternion.IDENTITY
        quatToMatrix(q, rot)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, px, py, pz)
        Matrix.multiplyMM(dst, 0, model, 0, rot, 0)
        return true
    }

    private fun drawHand(ctrl: VirtualController3D, head: FloatArray) {
        val p = ctrl.pose ?: return
        val mm = if (ctrl === left) modelL else modelR
        val px = mm[12]; val py = mm[13]; val pz = mm[14]
        System.arraycopy(mm, 0, model, 0, 16)
        if (handMode) {
            if (!p.positionValid) return
            val pinch = p.buttons.pressed(JoyConButtons.ZL) || p.buttons.pressed(JoyConButtons.ZR)
            val s = if (pinch) 0.045f else 0.032f
            gl.box(vp, model, s, s, s, if (pinch) 1f else 0f, if (pinch) 0.9f else 0.9f, if (pinch) 0.2f else 1f, 1f)
            // linha que sai da mão, na direção da pontaria (-Z do modelo)
            line[0] = px; line[1] = py; line[2] = pz
            line[3] = px - mm[8] * 3f; line[4] = py - mm[9] * 3f; line[5] = pz - mm[10] * 3f
            gl.lines(vp, identity, line, 6, if (pinch) 1f else 0.0f, if (pinch) 0.9f else 0.9f, if (pinch) 0.2f else 1f, 0.95f, if (pinch) 5f else 3f)
            return
        }
        if (showArms && !gameClean && p.positionValid) drawArm(head, if (ctrl === left) -1f else 1f, px, py, pz)
        System.arraycopy(mm, 0, model, 0, 16)
        if (game.active) {
            game.drawSaber(gl, vp, model, if (ctrl === left) 0 else 1)
            return
        }
        ctrl.draw(gl, vp, model)

        // indicador de posição: linha até o chão + cruz no chão. Verde = visual, laranja = mantida, vermelho = sem referência
        val (r, g, b) = when (p.positionQuality) {
            PositionQuality.VISUAL -> Triple(0.2f, 1f, 0.3f)
            PositionQuality.HELD -> Triple(1f, 0.65f, 0.1f)
            PositionQuality.NONE -> Triple(1f, 0.2f, 0.2f)
        }
        line[0] = px; line[1] = py; line[2] = pz; line[3] = px; line[4] = FLOOR_Y; line[5] = pz
        gl.lines(vp, identity, line, 6, r, g, b, 0.8f, 2f)
        val c = 0.06f
        val cross = floatArrayOf(
            px - c, FLOOR_Y, pz, px + c, FLOOR_Y, pz,
            px, FLOOR_Y, pz - c, px, FLOOR_Y, pz + c
        )
        gl.lines(vp, identity, cross, 12, r, g, b, 1f, 3f)
    }

    // ------------------------------------------------------------------ braços (blocos) segurando os controles
    @Volatile var showArms = true
    private val armM = FloatArray(16)
    private val armV = FloatArray(3)

    /** Caixa de A até B (espessura [w]). */
    private fun limbBox(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, w: Float, r: Float, g: Float, b: Float) {
        var dx = bx - ax; var dy = by - ay; var dz = bz - az
        val l = Math.sqrt((dx * dx + dy * dy + dz * dz).toDouble()).toFloat()
        if (l < 1e-4f) return
        dx /= l; dy /= l; dz /= l
        // x = normalize(up × z); se z for quase vertical usa outro eixo
        var xx = dz; var xy = 0f; var xz = -dx          // cross((0,1,0), z) = (z.z, 0, -z.x)
        var xl = Math.sqrt((xx * xx + xz * xz).toDouble()).toFloat()
        if (xl < 1e-3f) { xx = 1f; xz = 0f; xl = 1f }
        xx /= xl; xz /= xl
        // y = z × x
        val yx = dy * xz - dz * xy; val yy = dz * xx - dx * xz; val yz = dx * xy - dy * xx
        armM[0] = xx; armM[1] = xy; armM[2] = xz; armM[3] = 0f
        armM[4] = yx; armM[5] = yy; armM[6] = yz; armM[7] = 0f
        armM[8] = dx; armM[9] = dy; armM[10] = dz; armM[11] = 0f
        armM[12] = (ax + bx) / 2f; armM[13] = (ay + by) / 2f; armM[14] = (az + bz) / 2f; armM[15] = 1f
        gl.box(vp, armM, w, w, l, r, g, b, 1f)
    }

    /** Braço de [side] (-1 esquerdo, +1 direito): ombro abaixo da cabeça, cotovelo por IK de dois ossos até o controle. */
    private fun drawArm(head: FloatArray, side: Float, tx: Float, ty: Float, tz: Float) {
        // frente do corpo = direção do olhar projetada no plano horizontal
        var fx = -head[8]; var fz = -head[10]
        val fl = Math.sqrt((fx * fx + fz * fz).toDouble()).toFloat()
        if (fl < 1e-3f) { fx = 0f; fz = -1f } else { fx /= fl; fz /= fl }
        val rx = -fz; val rz = fx                      // direita do corpo
        val sx = head[12] + rx * 0.19f * side; val sy = head[13] - 0.22f; val sz = head[14] + rz * 0.19f * side
        val l1 = 0.29f; val l2 = 0.27f
        var ux = tx - sx; var uy = ty - sy; var uz = tz - sz
        var d = Math.sqrt((ux * ux + uy * uy + uz * uz).toDouble()).toFloat()
        if (d < 1e-3f) return
        ux /= d; uy /= d; uz /= d
        val reach = l1 + l2 - 0.01f
        // se o controle está longe demais, o braço fica esticado e acompanha (a mão "puxa" o ombro até o limite)
        val dd = d.coerceIn(0.12f, reach)
        val a = (l1 * l1 - l2 * l2 + dd * dd) / (2f * dd)
        val h = Math.sqrt(Math.max(l1 * l1 - a * a, 0f).toDouble()).toFloat()
        // cotovelo aponta para baixo, um pouco para fora e para trás
        var px = rx * 0.5f * side - fx * 0.25f; var py = -1f; var pz = rz * 0.5f * side - fz * 0.25f
        val dot = px * ux + py * uy + pz * uz
        px -= ux * dot; py -= uy * dot; pz -= uz * dot
        val pl = Math.sqrt((px * px + py * py + pz * pz).toDouble()).toFloat().coerceAtLeast(1e-4f)
        px /= pl; py /= pl; pz /= pl
        val ex = sx + ux * a + px * h; val ey = sy + uy * a + py * h; val ez = sz + uz * a + pz * h
        val wx = if (d > reach) sx + ux * reach else tx
        val wy = if (d > reach) sy + uy * reach else ty
        val wz = if (d > reach) sz + uz * reach else tz
        limbBox(sx, sy, sz, ex, ey, ez, 0.075f, 0.18f, 0.45f, 0.85f)      // braço (manga azul)
        limbBox(ex, ey, ez, wx, wy, wz, 0.062f, 0.93f, 0.74f, 0.62f)      // antebraço (pele)
    }

    private fun buildGrid(): FloatArray {
        val n = 6
        val step = 0.5f
        val pts = ArrayList<Float>()
        for (i in -n..n) {
            val d = i * step
            pts += listOf(d, FLOOR_Y, -n * step, d, FLOOR_Y, n * step)
            pts += listOf(-n * step, FLOOR_Y, d, n * step, FLOOR_Y, d)
        }
        return pts.toFloatArray()
    }

    companion object {
        const val FLOOR_Y = -1.2f
        /** Plano do espelho do mundo VR (parede em z = -8, voltada para +Z). */
        const val MIRROR_Z = -8f
        const val IPD = 0.063f

        /** Rotação de -90° em torno de X: (x, y, z)_IMU -> (x, z, -y)_GL. */
        private val QM = Quaternion(0.70710677f, -0.70710677f, 0f, 0f)
        private val QM_INV = QM.conjugate()

        fun quatToMatrix(q: Quaternion, m: FloatArray) {
            val w = q.w; val x = q.x; val y = q.y; val z = q.z
            m[0] = 1f - 2f * (y * y + z * z); m[1] = 2f * (x * y + z * w); m[2] = 2f * (x * z - y * w); m[3] = 0f
            m[4] = 2f * (x * y - z * w); m[5] = 1f - 2f * (x * x + z * z); m[6] = 2f * (y * z + x * w); m[7] = 0f
            m[8] = 2f * (x * z + y * w); m[9] = 2f * (y * z - x * w); m[10] = 1f - 2f * (x * x + y * y); m[11] = 0f
            m[12] = 0f; m[13] = 0f; m[14] = 0f; m[15] = 1f
        }
    }
}
