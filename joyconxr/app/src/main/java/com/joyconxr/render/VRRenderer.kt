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
    @Volatile var computer: com.joyconxr.dock.WorldComputer? = null
    @Volatile var emrd: com.joyconxr.emrd.EmrdRuntime? = null
    /** true enquanto a tela do celular está sendo tocada (clique do ponteiro do dock). */
    @Volatile var tapDown = false
    /** Posição normalizada da palma na imagem da câmera (x,y), sem filtro adicional. */

    val left = VirtualController3D(JoyConSide.LEFT)
    val right = VirtualController3D(JoyConSide.RIGHT)

    val game = SaberGame()
    val arcade = ArcadeGames()
    /** Modo jogo automático: dentro do Beat Saber some o ambiente (sala/câmera) e os braços; fica a grade da primeira versão. */
    @Volatile var autoGameMode = true
    private val anyGame get() = game.active || arcade.active
    private val gameClean get() = autoGameMode && anyGame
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
        val lim = if (activeMap != null) 100f else 18f
        rigX = (rigX + (lx * c + lz * sn) * speed).coerceIn(-lim, lim)
        rigZ = (rigZ + (-lx * sn + lz * c) * speed).coerceIn(-lim, lim)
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

    // ---- mapas criados pelo usuário (visuais, sem colisão)
    @Volatile var activeMap: com.joyconxr.world.MapData? = null
    @Volatile var mapEditor: com.joyconxr.world.MapEditor? = null
    private val mapGhost = FloatArray(6)      // cx, cy(relativo ao chão), cz, sx, sy, sz
    private var mapGhostOn = false
    private var mapPrevPlace = false
    private var mapPrevRemove = false
    private val emW = FloatArray(16); private val emInv = FloatArray(16); private val emT = FloatArray(16)
    private val mapInv = FloatArray(16)
    private val mapRo = FloatArray(4)
    private val mapRd = FloatArray(4)
    private val mapRw = FloatArray(4)
    private val mapDw = FloatArray(4)

    private fun drawMap(w: FloatArray, m: com.joyconxr.world.MapData) {
        val pal = com.joyconxr.world.MapPalette
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, 0f, FLOOR_Y - 0.06f, 0f)
        gl.box(w, model, 240f, 0.1f, 240f, pal.r(m.floorColor) * 0.6f, pal.g(m.floorColor) * 0.6f, pal.b(m.floorColor) * 0.6f, 1f)
        gl.lines(w, identity, worldGrid, worldGrid.size, 0.16f, 0.30f, 0.42f, 1f, 1f)
        for (b in m.blocks) {
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, b.x, FLOOR_Y + b.y, b.z)
            gl.box(w, model, b.sx, b.sy, b.sz, pal.r(b.color), pal.g(b.color), pal.b(b.color), 1f)
        }
        val ed = mapEditor
        if (ed != null && ed.active && mapGhostOn) {
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, mapGhost[0], FLOOR_Y + mapGhost[1], mapGhost[2])
            gl.box(w, model, mapGhost[3] + 0.01f, mapGhost[4] + 0.01f, mapGhost[5] + 0.01f, pal.r(ed.color), pal.g(ed.color), pal.b(ed.color), 0.45f)
        }
    }

    /** Editor: raio da mão no mundo → coloca (ZR/R/A ou toque) ou apaga (ZL/L) blocos. Só com o dock fechado. */
    private fun updateMapEditor(poses: Pair<HandPose, HandPose>?) {
        mapGhostOn = false
        val m = activeMap; val ed = mapEditor
        if (m == null || ed == null || !ed.active || !worldMode || dock?.visible == true || poses == null || !dockR.hasRayNow()) {
            mapPrevPlace = false; mapPrevRemove = false
            return
        }
        dockR.extBlock = true
        // raio no mundo = inversa da matriz do mundo aplicada ao raio local
        worldMatrixInto(mapInv); Matrix.invertM(mapInv, 0, mapInv, 0)
        dockR.rayInto(mapRo, mapRd)
        mapRo[3] = 1f; mapRd[3] = 0f
        Matrix.multiplyMV(mapRw, 0, mapInv, 0, mapRo, 0)
        Matrix.multiplyMV(mapDw, 0, mapInv, 0, mapRd, 0)
        val ox = mapRw[0]; val oy = mapRw[1] - FLOOR_Y; val oz = mapRw[2]
        val dx = mapDw[0]; val dy = mapDw[1]; val dz = mapDw[2]
        var bestT = 40f; var bestBlock: com.joyconxr.world.MapBlock? = null; var bestAxis = 1; var bestSign = 1f; var onGround = false
        if (dy < -1e-4f) { val t = -oy / dy; if (t in 0.05f..bestT) { bestT = t; onGround = true } }
        for (b in m.blocks) {
            var t0 = 0.05f; var t1 = bestT; var axis = -1; var sign = 1f
            val o = floatArrayOf(ox, oy, oz); val dd = floatArrayOf(dx, dy, dz)
            val c = floatArrayOf(b.x, b.y, b.z); val h = floatArrayOf(b.sx / 2, b.sy / 2, b.sz / 2)
            var ok = true
            for (a in 0..2) {
                if (Math.abs(dd[a]) < 1e-6f) { if (Math.abs(o[a] - c[a]) > h[a]) { ok = false; break } }
                else {
                    var ta = (c[a] - h[a] - o[a]) / dd[a]; var tb = (c[a] + h[a] - o[a]) / dd[a]
                    var sg = -1f
                    if (ta > tb) { val tmp = ta; ta = tb; tb = tmp; sg = 1f }
                    if (ta > t0) { t0 = ta; axis = a; sign = sg }
                    if (tb < t1) t1 = tb
                    if (t0 > t1) { ok = false; break }
                }
            }
            if (ok && axis >= 0 && t0 < bestT) { bestT = t0; bestBlock = b; bestAxis = axis; bestSign = sign; onGround = false }
        }
        val hx = ox + dx * bestT; val hy = oy + dy * bestT; val hz = oz + dz * bestT
        val hitSomething = (bestBlock != null || onGround) && bestT < 40f
        val bd = poses.second.buttons.pressed(JoyConButtons.ZR or JoyConButtons.R or JoyConButtons.A) || tapDown
        val rm = poses.first.buttons.pressed(JoyConButtons.ZL or JoyConButtons.L)
        if (hitSomething) {
            val g = ed.grid()
            val sx = ed.size(0); val sy = ed.size(1); val sz = ed.size(2)
            fun snap(v: Float) = Math.round(v / g) * g
            var cx = snap(hx); var cy: Float; var cz = snap(hz)
            val bb = bestBlock
            if (bb != null) {
                cx = if (bestAxis == 0) bb.x + bestSign * (bb.sx / 2 + sx / 2) else snap(hx)
                cz = if (bestAxis == 2) bb.z + bestSign * (bb.sz / 2 + sz / 2) else snap(hz)
                cy = if (bestAxis == 1) bb.y + bestSign * (bb.sy / 2 + sy / 2) else Math.max(sy / 2, snap(hy - sy / 2) + sy / 2)
            } else cy = sy / 2
            cx = cx.coerceIn(-100f, 100f); cz = cz.coerceIn(-100f, 100f); cy = cy.coerceIn(sy / 2, 100f)
            mapGhost[0] = cx; mapGhost[1] = cy; mapGhost[2] = cz; mapGhost[3] = sx; mapGhost[4] = sy; mapGhost[5] = sz
            mapGhostOn = true
            dockR.extRayLen = bestT
            if (bd && !mapPrevPlace) {
                if (m.blocks.size < com.joyconxr.world.MapData.MAX_BLOCKS) {
                    val nb = com.joyconxr.world.MapBlock(cx, cy, cz, sx, sy, sz, ed.color)
                    m.blocks.add(nb); ed.undo.add(nb); if (ed.undo.size > 200) ed.undo.removeAt(0)
                    ed.message = ""
                } else ed.message = "Limite de ${com.joyconxr.world.MapData.MAX_BLOCKS} blocos."
            }
            if (rm && !mapPrevRemove && bb != null) { m.blocks.remove(bb); ed.undo.remove(bb) }
        }
        mapPrevPlace = bd; mapPrevRemove = rm
    }

    private fun drawWorldProps(w: FloatArray, refl: Boolean = false) {
        val am = activeMap
        if (am != null) { if (!refl) drawMap(w, am); return }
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
        if (!refl) drawComputer(w)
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


    // ---- computador no meio da praça (painel de salas/códigos do VR Chat)
    private var compTex = 0
    private var compYaw = 0f
    private var compDown = false
    private var compHit = false
    private var compHx = 0f
    private var compHy = 0f
    private var compLastPx = -100f
    private var compLastPy = -100f
    private val compM = FloatArray(16)
    private val compM2 = FloatArray(16)
    private val compW = FloatArray(16)
    private val compInv = FloatArray(16)
    private val compRo = FloatArray(3)
    private val compRd = FloatArray(3)
    private val compV4 = FloatArray(4)
    private val compL = FloatArray(4)

    /** Centro da tela no mundo: em cima da plataforma amarela, virada para você, levemente inclinada. */
    private fun compScreenModel(out: FloatArray) {
        Matrix.setIdentityM(out, 0)
        Matrix.translateM(out, 0, COMP_X, FLOOR_Y + 1.30f, COMP_Z)
        Matrix.rotateM(out, 0, compYaw, 0f, 1f, 0f)
        Matrix.rotateM(out, 0, -12f, 1f, 0f, 0f)
    }

    private fun compPoint(inv: FloatArray, v: FloatArray, w: Float) {
        compV4[0] = v[0]; compV4[1] = v[1]; compV4[2] = v[2]; compV4[3] = w
        Matrix.multiplyMV(compL, 0, inv, 0, compV4, 0)
    }

    private fun drawComputer(w: FloatArray) {
        val c = computer ?: return
        if (compTex == 0) compTex = gl.createTexture()
        c.surface.consume { gl.uploadTexture(compTex, it) }
        val top = FLOOR_Y + 0.095f
        // pedestal e teclado (giram para ficar de frente para você)
        Matrix.setIdentityM(compM2, 0)
        Matrix.translateM(compM2, 0, COMP_X, top + 0.5f, COMP_Z)
        Matrix.rotateM(compM2, 0, compYaw, 0f, 1f, 0f)
        gl.box(w, compM2, 0.45f, 1.0f, 0.32f, 0.10f, 0.12f, 0.18f, 1f)
        Matrix.setIdentityM(compM2, 0)
        Matrix.translateM(compM2, 0, COMP_X, top + 0.02f, COMP_Z)
        Matrix.rotateM(compM2, 0, compYaw, 0f, 1f, 0f)
        gl.box(w, compM2, 0.9f, 0.04f, 0.6f, 0.07f, 0.08f, 0.12f, 1f)
        Matrix.setIdentityM(compM2, 0)
        Matrix.translateM(compM2, 0, COMP_X, top + 0.96f, COMP_Z)
        Matrix.rotateM(compM2, 0, compYaw, 0f, 1f, 0f)
        Matrix.translateM(compM2, 0, 0f, 0f, 0.2f)
        Matrix.rotateM(compM2, 0, -12f, 1f, 0f, 0f)
        gl.box(w, compM2, 0.5f, 0.025f, 0.17f, 0.18f, 0.20f, 0.27f, 1f)
        // monitor
        compScreenModel(compM)
        gl.box(w, compM, COMP_W + 0.08f, COMP_H + 0.08f, 0.05f, 0.05f, 0.06f, 0.09f, 1f)
        Matrix.translateM(compM2, 0, compM, 0, 0f, 0f, 0.028f)
        gl.texturedQuad(w, compM2, COMP_W, COMP_H, compTex, 1f)
        if (compHit) {
            Matrix.translateM(compM2, 0, compM, 0, compHx, compHy, 0.032f)
            gl.box(w, compM2, 0.025f, 0.025f, 0.004f, 1f, if (compDown) 0.4f else 0.95f, 0.3f, 1f)
        }
    }

    private fun updateComputer() {
        val c = computer ?: return
        c.enabled = worldMode && activeMap == null
        dockR.extBlock = false; dockR.extRayLen = 0f
        compHit = false
        if (activeMap != null) { if (compDown) { c.postPointer(compLastPx, compLastPy, com.joyconxr.dock.PanelApp.UP); compDown = false }; return }
        if (!worldMode) { if (compDown) { c.postPointer(compLastPx, compLastPy, com.joyconxr.dock.PanelApp.UP); compDown = false }; return }
        // a tela gira devagar para ficar de frente para você
        val want = Math.toDegrees(Math.atan2((rigX - COMP_X).toDouble(), (rigZ - COMP_Z).toDouble())).toFloat()
        val diff = ((want - compYaw + 540f) % 360f) - 180f
        compYaw += diff.coerceIn(-5f, 5f)
        if (!dockR.hasRayNow()) { if (compDown) { c.postPointer(compLastPx, compLastPy, com.joyconxr.dock.PanelApp.UP); compDown = false }; return }
        compScreenModel(compM)
        worldMatrixInto(compW)
        Matrix.multiplyMM(compM2, 0, compW, 0, compM, 0)
        Matrix.invertM(compInv, 0, compM2, 0)
        dockR.rayInto(compRo, compRd)
        compPoint(compInv, compRo, 1f); val ox = compL[0]; val oy = compL[1]; val oz = compL[2]
        compPoint(compInv, compRd, 0f); val dx = compL[0]; val dy = compL[1]; val dz = compL[2]
        var px = -1f; var py = -1f; var t = -1f
        if (dz < -1e-4f) {
            t = -oz / dz
            if (t in 0.02f..4f) {
                val x = ox + dx * t; val y = oy + dy * t
                val u = x / COMP_W + 0.5f; val v = 0.5f - y / COMP_H
                if (u in 0f..1f && v in 0f..1f) {
                    compHit = true; compHx = x; compHy = y
                    px = u * com.joyconxr.dock.DockLayout.WIN_PX_W; py = v * com.joyconxr.dock.DockLayout.WIN_PX_H
                }
            }
        }
        val click = dockR.lastClick
        if (compHit) { dockR.extBlock = true; dockR.extRayLen = t }
        val A = com.joyconxr.dock.PanelApp
        if (compHit && click && !compDown) { compDown = true; compLastPx = px; compLastPy = py; c.postPointer(px, py, A.DOWN) }
        else if (compDown && click) {
            if (compHit) { compLastPx = px; compLastPy = py }
            c.postPointer(compLastPx, compLastPy, A.MOVE)
        } else if (compDown && !click) { c.postPointer(compLastPx, compLastPy, A.UP); compDown = false }
        else if (compHit && (Math.abs(px - compLastPx) > 1f || Math.abs(py - compLastPy) > 1f)) { compLastPx = px; compLastPy = py; c.postPointer(px, py, A.HOVER) }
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
        arcade.initGl(gl)
        avatars = AvatarRenderer(gl)
        vrmCurrent?.invalidateGl()
        avatars?.vrm = vrmCurrent
        dockR.onCloseGame = { game.requestStop(); arcade.requestStop() }
        passTex = 0
        wiiTex = 0
        camFbo = 0; camTex = 0; camDepth = 0; camW = 0; camH = 0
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
        dockR.gameMode = anyGame
        if (handMode && poses != null) updateHandMenus(head, poses)
        val bs = bodyState
        val myLegs = if (bs != null && bs.active()) bs.legs.copyOf() else null
        avatars?.setSelfLegs(myLegs)
        if (worldMode) selfConfig?.let { cfg ->
            val lv0 = poses?.first?.let { it.positionValid || it.orientationValid } == true
            val rv0 = poses?.second?.let { it.positionValid || it.orientationValid } == true
            avatars?.updateSelf(head, modelL, lv0, modelR, rv0, cfg, rigX, rigZ, rigYaw)
        }
        if (worldMode && poses != null && d?.visible != true && !anyGame) locomote(poses.first, poses.second, head, frameDt)
        game.update(frameDt, d?.visible == true, modelL, modelR)
        arcade.update(frameDt, d?.visible == true, modelL, modelR,
            poses?.first?.buttons?.pressed(JoyConButtons.ZL or JoyConButtons.L) == true,
            poses?.second?.buttons?.pressed(JoyConButtons.ZR or JoyConButtons.R) == true)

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
        val emrdHide = emrd?.let { it.state == "rodando" && it.hideBackground } == true
        val showPass = passthroughOn && (stereo || firstPerson) && !worldMode && !gameClean && !emrdHide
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

        updateComputer()
        updateMapEditor(poses)
        emrd?.let { e ->
            val inp = e.input
            worldMatrixInto(emW); Matrix.invertM(emInv, 0, emW, 0)
            Matrix.multiplyMM(emT, 0, emInv, 0, head, 0); e.feedPose(emT, inp.headPos, inp.headQuat)
            Matrix.multiplyMM(emT, 0, emInv, 0, modelL, 0); e.feedPose(emT, inp.lPos, inp.lQuat)
            Matrix.multiplyMM(emT, 0, emInv, 0, modelR, 0); e.feedPose(emT, inp.rPos, inp.rQuat)
            inp.lOk = poses?.first?.let { it.positionValid || it.orientationValid } == true
            inp.rOk = poses?.second?.let { it.positionValid || it.orientationValid } == true
            inp.lGrab = poses?.first?.buttons?.pressed(JoyConButtons.ZL or JoyConButtons.L) == true
            inp.rGrab = poses?.second?.buttons?.pressed(JoyConButtons.ZR or JoyConButtons.R) == true
        }
        updateCamera(head,
            poses?.first?.buttons?.pressed(JoyConButtons.ZL or JoyConButtons.L) == true,
            poses?.second?.buttons?.pressed(JoyConButtons.ZR or JoyConButtons.R) == true)
        if (camOn) {
            val tNs = System.nanoTime()
            if (tNs - camLastNs > 60_000_000L) { camLastNs = tNs; renderCamPreview(head) }
        }
        if (mainSkip) {
            // DayWII: celular escuro, nada a desenhar na tela dele
        } else if (stereo) {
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
        handleExternal(head)
    }

    // ---- saída 16:9 para TV / segunda tela (ver ExternalOutput); o celular segue como está
    @Volatile var extSurface: android.view.Surface? = null
    @Volatile var extW = 0
    @Volatile var extH = 0
    @Volatile var extEnabled = true
    @Volatile var onExtStatus: ((String) -> Unit)? = null
    /** DayWII: menu na TV e celular sem desenhar a cena principal. */
    @Volatile var wii: com.joyconxr.ui.DayWii? = null
    @Volatile var mainSkip = false
    private val wiiBmp = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
    private val wiiCanvas = Canvas(wiiBmp)
    private var wiiTex = 0
    private val wiiVp = FloatArray(16)
    private var ext: ExternalOutput? = null
    private var extFor: android.view.Surface? = null

    private fun handleExternal(head: FloatArray) {
        val s = extSurface
        if (!extEnabled || s == null || !s.isValid) {
            ext?.release(); ext = null; extFor = null; return
        }
        if (ext == null || extFor !== s || ext!!.width != extW || ext!!.height != extH || ext!!.error != null) {
            val failed = ext?.error != null && extFor === s
            ext?.release(); ext = null
            if (failed) return   // não tenta de novo em loop na mesma superfície
            val o = ExternalOutput(s, extW, extH)
            extFor = s
            if (o.start()) { ext = o; onExtStatus?.invoke("TV conectada: saída 16:9 (" + o.vw + "x" + o.vh + ").") }
            else onExtStatus?.invoke("Não consegui usar a TV: " + (o.error ?: "erro"))
        }
        val o = ext ?: return
        if (!o.due()) return
        val wi = wii
        if (wi != null && wi.active && wi.screen == 0) {
            if (wiiTex == 0) wiiTex = gl.createTexture()
            o.frame { vx, vy, vw, vh ->
                wi.draw(wiiCanvas, wiiBmp.width, wiiBmp.height)
                gl.uploadTexture(wiiTex, wiiBmp)
                GLES20.glViewport(vx, vy, vw, vh)
                Matrix.orthoM(wiiVp, 0, -1f, 1f, -1f, 1f, -1f, 1f)
                Matrix.setIdentityM(model, 0)
                gl.texturedQuad(wiiVp, model, 2f, 2f, wiiTex, 1f)
            }
            GLES20.glViewport(0, 0, width, height)
            return
        }
        o.frame { vx, vy, vw, vh ->
            GLES20.glViewport(vx, vy, vw, vh)
            if (worldMode) GLES20.glClearColor(0.03f, 0.06f, 0.16f, 1f) else GLES20.glClearColor(0.04f, 0.05f, 0.08f, 1f)
            GLES20.glEnable(GLES20.GL_SCISSOR_TEST); GLES20.glScissor(vx, vy, vw, vh)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
            Matrix.perspectiveM(proj, 0, 58.7f, vw.toFloat() / vh, 0.05f, 50f)
            System.arraycopy(headInv, 0, view, 0, 16)
            Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
            drawScene(head, drawHead = false)
        }
        GLES20.glViewport(0, 0, width, height)
    }

    // ---- câmera do mundo: um objeto solto que você pega (pinça perto dela), leva a qualquer lugar e solta; a tela de pré-visualização fica na mão esquerda; a gravação pode sair dela
    @Volatile var camOn = false
    private val CAM_GRAB_DIST = 0.30f
    @Volatile var camPortrait = false          // em pé (9:16); falso = deitado (16:9)
    @Volatile var camLevel = true              // horizonte nivelado ao soltar
    @Volatile private var camBringReq = 0      // 1 = trazer para a sua frente, 2 = virar para você (tratado na thread GL)
    @Volatile var camGrab = 0                  // 0 solta, 1 mão perto (dá para pegar), 2 segurando
    private var camPlaced = false
    private var camHeld = 0                    // 0 ninguém, 1 mão esquerda, 2 mão direita
    private val camOff = FloatArray(16)
    private val camInv = FloatArray(16)
    private var prevCamPinchL = false
    private var prevCamPinchR = false
    @Volatile var recFromCam = false
        private set
    @Volatile var recW = 1280
    @Volatile var recH = 720
    fun requestCamBring() { camBringReq = 1 }
    fun requestCamSelfie() { camBringReq = 2 }
    private val camModel = FloatArray(16)
    private val camView = FloatArray(16)
    private val camWorld = FloatArray(16)
    private val camTmp = FloatArray(16)
    private val camTmp2 = FloatArray(16)
    private var camFbo = 0
    private var camTex = 0
    private var camDepth = 0
    private var camW = 0
    private var camH = 0
    private var camLastNs = 0L
    @Volatile private var camRender = false

    private fun worldMatrixInto(out: FloatArray) {
        Matrix.setIdentityM(out, 0)
        if (worldMode) {
            Matrix.rotateM(out, 0, -rigYaw, 0f, 1f, 0f)
            Matrix.translateM(out, 0, -rigX, 0f, -rigZ)
        }
    }

    private fun camLookAt(ex: Float, ey: Float, ez: Float, tx: Float, ty: Float, tz: Float) {
        Matrix.setLookAtM(camTmp, 0, ex, ey, ez, tx, ty, tz, 0f, 1f, 0f)
        Matrix.invertM(camModel, 0, camTmp, 0)
    }

    /** Ao soltar: tira a inclinação lateral (horizonte nivelado), se ligado. */
    private fun levelCamModel() {
        if (!camLevel) return
        val fx = -camModel[8]; val fy = -camModel[9]; val fz = -camModel[10]
        if (Math.abs(fy) < 0.97f) camLookAt(camModel[12], camModel[13], camModel[14], camModel[12] + fx, camModel[13] + fy, camModel[14] + fz)
    }

    private fun handDist(h: FloatArray): Float {
        val dx = h[12] - camModel[12]; val dy = h[13] - camModel[13]; val dz = h[14] - camModel[14]
        return Math.sqrt((dx * dx + dy * dy + dz * dz).toDouble()).toFloat()
    }

    private fun camGrabBy(k: Int, hand: FloatArray) {
        Matrix.invertM(camTmp, 0, hand, 0)
        Matrix.multiplyMM(camOff, 0, camTmp, 0, camModel, 0)
        camHeld = k
    }

    private fun updateCamera(head: FloatArray, pinchL: Boolean, pinchR: Boolean) {
        val edgeL = pinchL && !prevCamPinchL
        val edgeR = pinchR && !prevCamPinchR
        prevCamPinchL = pinchL; prevCamPinchR = pinchR
        if (!camOn && !recFromCam) { camHeld = 0; camGrab = 0; return }
        worldMatrixInto(camTmp2)
        Matrix.invertM(camInv, 0, camTmp2, 0)
        val req = camBringReq
        camBringReq = 0
        val hx = head[12]; val hy = head[13]; val hz = head[14]
        if (camPlaced && camHeld == 0) Matrix.multiplyMM(camModel, 0, camTmp2, 0, camWorld, 0)
        var save = false
        if (!camPlaced || req == 1) {          // coloca à sua frente, virada para você
            var fx = -head[8]; var fz = -head[10]
            val n = Math.sqrt((fx * fx + fz * fz).toDouble()).toFloat()
            if (n < 0.1f) { fx = 0f; fz = -1f } else { fx /= n; fz /= n }
            camLookAt(hx + fx * 1.2f, hy - 0.1f, hz + fz * 1.2f, hx, hy, hz)
            camPlaced = true; camHeld = 0; save = true
        } else if (req == 2 && camHeld == 0) {   // gira no lugar para olhar para você
            camLookAt(camModel[12], camModel[13], camModel[14], hx, hy, hz)
            save = true
        }
        if (camHeld == 0) {
            val dl = handDist(modelL); val dr = handDist(modelR)
            camGrab = if (minOf(dl, dr) < CAM_GRAB_DIST) 1 else 0
            if (edgeL && dl < CAM_GRAB_DIST && dl <= dr) camGrabBy(1, modelL)
            else if (edgeR && dr < CAM_GRAB_DIST) camGrabBy(2, modelR)
        }
        if (camHeld != 0) {
            val hand = if (camHeld == 1) modelL else modelR
            val pin = if (camHeld == 1) pinchL else pinchR
            if (pin) { Matrix.multiplyMM(camModel, 0, hand, 0, camOff, 0); camGrab = 2 }
            else { levelCamModel(); camHeld = 0; camGrab = 0 }
            save = true
        }
        if (save) Matrix.multiplyMM(camWorld, 0, camInv, 0, camModel, 0)
        Matrix.invertM(camView, 0, camModel, 0)
    }

    private fun setCamProjection(w: Int, h: Int) {
        Matrix.perspectiveM(proj, 0, if (h > w) 68f else 52f, w.toFloat() / h, 0.05f, 50f)
        System.arraycopy(camView, 0, view, 0, 16)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
    }

    private fun ensureCamFbo(w: Int, h: Int): Boolean {
        if (camFbo != 0 && camW == w && camH == h) return true
        if (camFbo != 0) {
            GLES20.glDeleteFramebuffers(1, intArrayOf(camFbo), 0)
            GLES20.glDeleteRenderbuffers(1, intArrayOf(camDepth), 0)
            GLES20.glDeleteTextures(1, intArrayOf(camTex), 0)
            camFbo = 0
        }
        camTex = gl.createTexture()
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, camTex)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        val rb = IntArray(1); GLES20.glGenRenderbuffers(1, rb, 0); camDepth = rb[0]
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, camDepth)
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, w, h)
        val fb = IntArray(1); GLES20.glGenFramebuffers(1, fb, 0); camFbo = fb[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, camFbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, camTex, 0)
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, camDepth)
        val ok = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        if (!ok) { camFbo = 0; camTex = 0; return false }
        camW = w; camH = h
        return true
    }

    private fun renderCamPreview(head: FloatArray) {
        val pw = if (camPortrait) 180 else 320
        val ph = if (camPortrait) 320 else 180
        if (!ensureCamFbo(pw, ph)) return
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, camFbo)
        GLES20.glViewport(0, 0, pw, ph)
        if (worldMode) GLES20.glClearColor(0.03f, 0.06f, 0.16f, 1f) else GLES20.glClearColor(0.04f, 0.05f, 0.08f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        setCamProjection(pw, ph)
        camRender = true; drawScene(head, drawHead = false); camRender = false
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, width, height)
    }

    /** Tela de pré-visualização: presa à mão esquerda, inclinada para o seu rosto. */
    private fun drawCamScreen() {
        if (camTex == 0 || camFbo == 0) return
        val w = if (camPortrait) 0.17f else 0.30f
        val h = if (camPortrait) 0.30f else 0.17f
        Matrix.translateM(camTmp, 0, modelL, 0, 0f, 0.15f, -0.05f)
        Matrix.rotateM(camTmp, 0, -40f, 1f, 0f, 0f)
        gl.box(vp, camTmp, w + 0.014f, h + 0.014f, 0.006f, 0.04f, 0.04f, 0.06f, 1f)
        Matrix.translateM(camTmp2, 0, camTmp, 0, 0f, 0f, 0.0045f)
        gl.texturedQuad(vp, camTmp2, w, -h, camTex, 1f)    // textura de FBO vem de cabeça para baixo
        if (recFromCam) {
            Matrix.translateM(camTmp2, 0, camTmp, 0, -w / 2f + 0.012f, h / 2f - 0.012f, 0.006f)
            gl.box(vp, camTmp2, 0.012f, 0.012f, 0.004f, 1f, 0.1f, 0.1f, 1f)
        }
    }

    /** Corpo da câmera, solto no mundo: azul = dá para pegar (pinça), verde = você está segurando. Quando parada, fica num tripé. */
    private fun drawCameraBody() {
        val r = when (camGrab) { 1 -> 0.15f; 2 -> 0.10f; else -> 0.12f }
        val g = when (camGrab) { 1 -> 0.35f; 2 -> 0.55f; else -> 0.12f }
        val b = when (camGrab) { 1 -> 0.70f; 2 -> 0.25f; else -> 0.14f }
        gl.box(vp, camModel, 0.10f, 0.06f, 0.07f, r, g, b, 1f)
        Matrix.translateM(camTmp, 0, camModel, 0, 0f, 0f, -0.05f)
        gl.box(vp, camTmp, 0.04f, 0.04f, 0.035f, 0.02f, 0.02f, 0.03f, 1f)
        Matrix.translateM(camTmp, 0, camModel, 0, 0.035f, 0.036f, 0f)
        gl.box(vp, camTmp, 0.012f, 0.012f, 0.012f, if (recFromCam) 1f else 0.2f, 0.1f, 0.1f, 1f)
        if (camGrab != 2) {
            val y = camModel[13]; val hgt = y - FLOOR_Y
            if (hgt > 0.05f) {
                Matrix.setIdentityM(camTmp, 0)
                Matrix.translateM(camTmp, 0, camModel[12], FLOOR_Y + hgt / 2f, camModel[14])
                gl.box(vp, camTmp, 0.014f, hgt, 0.014f, 0.3f, 0.3f, 0.34f, 1f)
            }
        }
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
            recFromCam = camOn
            recW = if (recFromCam && camPortrait) 720 else 1280
            recH = if (recFromCam && camPortrait) 1280 else 720
            val r = recorderFactory?.invoke()
            val fmt = if (recFromCam) (if (camPortrait) "pela câmera, em pé 9:16" else "pela câmera, deitado 16:9") else "em 16:9"
            if (r != null && r.start()) { recorder = r; recOn = true; recHasAudio = r.hasAudio; onRecEvent?.invoke("Gravando $fmt" + (if (r.hasAudio) " com microfone." else " (sem áudio).")) }
            else { recOn = false; onRecEvent?.invoke("Não consegui iniciar a gravação: " + (r?.error ?: "sem gravador")) }
        }
        val r = recorder ?: run { if (req == 2) recReq = 0; return }
        r.muted = recMuted
        if (r.due()) {
            r.frame {
                GLES20.glViewport(0, 0, r.width, r.height)
                if (worldMode) GLES20.glClearColor(0.03f, 0.06f, 0.16f, 1f) else GLES20.glClearColor(0.04f, 0.05f, 0.08f, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
                if (recFromCam) {
                    setCamProjection(r.width, r.height)
                    camRender = true; drawScene(head, drawHead = false); camRender = false
                } else {
                    Matrix.perspectiveM(proj, 0, 58.7f, r.width.toFloat() / r.height, 0.05f, 50f)
                    System.arraycopy(headInv, 0, view, 0, 16)
                    Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
                    drawScene(head, drawHead = false)
                }
            }
            GLES20.glViewport(0, 0, width, height)
        }
        recMs = r.elapsedMs()
        if (req == 2 || r.error != null) {
            recReq = 0
            val err = r.error
            val ok = r.stop()
            recorder = null; recOn = false; recFromCam = false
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
            mirrorOn = activeMap == null && rigZ > MIRROR_Z + 0.2f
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
        arcade.drawWorld(gl, vp)
        emrd?.draw(gl, vpW, vp, head)
        if (online != null) avatars?.draw(vpW, worldMode, if (worldMode) rigX else 0f, if (worldMode) rigZ else 0f)
        if (camRender && worldMode) avatars?.drawSelf(vpW)
        if (worldMode && mirrorOn) {
            avatars?.drawReflected(vpRefl, rigX, 2f * MIRROR_Z - rigZ, MIRROR_Z, online != null)
            drawMirrorGlass(vpW)
        }
        if (!camRender) {
            drawHand(left)
            drawHand(right)
            if (handMode) drawHandMenus(head)
            dock?.let { dockR.draw(vp, it) }
            if (camOn) { drawCameraBody(); drawCamScreen() }
        }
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

    private fun drawHand(ctrl: VirtualController3D) {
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
        if (game.active) {
            game.drawSaber(gl, vp, model, if (ctrl === left) 0 else 1)
            return
        }
        if (arcade.active) {
            arcade.drawHeld(gl, vp, model, if (ctrl === left) 0 else 1)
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
        const val COMP_X = 0f
        const val COMP_Z = 0f
        const val COMP_W = 1.2f
        const val COMP_H = 0.675f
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
