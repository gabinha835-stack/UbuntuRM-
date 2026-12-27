package com.joyconxr.render

import android.opengl.Matrix
import com.joyconxr.bluetooth.JoyConButtons
import com.joyconxr.dock.Dock
import com.joyconxr.dock.DockLayout
import com.joyconxr.dock.PanelApp
import com.joyconxr.tracking.HandPose
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Desenha os painéis do dock (texturas), a linha de apontar e converte o ponteiro 3D em eventos 2D.
 *
 * Origem do raio: a ponta da frente (-Z) do controle virtual direito (ou esquerdo) quando ele está
 * sendo rastreado (IMU ou cor); senão, o olhar. A linha aparece SEMPRE; com o dock fechado, apertar
 * ZR/R/A (direito) ou ZL/L (esquerdo) abre o dock no app "Modelos".
 * Com o dock aberto: clique = os mesmos botões ou toque na tela; rolagem = analógico.
 * Roda só na thread do OpenGL.
 */
class DockRenderer(private val gl: GlDraw) {

    private var winTex = 0
    private var barTex = 0

    // raio atual
    private val o = FloatArray(3)
    private val d = FloatArray(3)
    private var hasRay = false
    private var rayLen = 2.5f
    private var hasHit = false
    private val hitPos = FloatArray(3)

    // estado do ponteiro
    private var wasDown = false
    private var downTarget = Dock.TARGET_NONE
    private var lastX = 0f
    private var lastY = 0f
    private var lastHoverTarget = -1
    private var lastHoverX = -100f
    private var lastHoverY = -100f
    private var prevPlus = false
    private var prevMinus = false
    private var prevB = false
    private var minusSince = 0L
    private var minusFired = false
    var onPlusClick: (() -> Unit)? = null
    var onMinusHold: (() -> Unit)? = null
    var onCloseGame: (() -> Unit)? = null

    // arraste das barras (janela e dock se movem separadamente)
    private var dragging = 0
    private var dragOffX = 0f
    private var dragOffY = 0f
    private var hoverHandle = 0
    private var prevCtrlClick = false
    private var suppress = false
    /** true durante o Beat Saber com o dock fechado: sem linha de apontar e sem abrir o menu. */
    @Volatile var gameMode = false
    /** Direção calculada pelo movimento da palma; null mantém o apontamento IMU antigo. */
    @Volatile var handDirectionLeft: FloatArray? = null
    @Volatile var handDirectionRight: FloatArray? = null

    /** Para o computador do mundo: raio atual, clique atual e bloqueio do menu quando o raio está na tela dele. */
    @Volatile var lastClick = false
    @Volatile var extBlock = false
    @Volatile var extRayLen = 0f
    fun hasRayNow() = hasRay
    fun rayInto(origin: FloatArray, dir: FloatArray) {
        origin[0] = o[0]; origin[1] = o[1]; origin[2] = o[2]
        dir[0] = d[0]; dir[1] = d[1]; dir[2] = d[2]
    }

    private val uv = FloatArray(2)
    private val model = FloatArray(16)
    private val ident = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val seg = FloatArray(6)

    fun init() {
        winTex = gl.createTexture()
        barTex = gl.createTexture()
    }

    private var hx = 0f
    private var hy = 0f
    private fun handlePlane(id: Int) = if (id == H_BAR) DockLayout.BAR else DockLayout.WINDOW
    private fun handleY(pl: DockLayout.Plane) = pl.cy + pl.h / 2f + HANDLE_H / 2f + 0.01f

    /** Ponto do raio no plano z = pl.cz, em [hx],[hy]. */
    private fun hitAtZ(pl: DockLayout.Plane): Boolean {
        if (d[2] > -1e-4f) return false
        val t = (pl.cz - o[2]) / d[2]
        if (t <= 0f) return false
        hx = o[0] + d[0] * t; hy = o[1] + d[1] * t
        return true
    }

    private fun plane(target: Int) = if (target == Dock.TARGET_BAR) DockLayout.BAR else DockLayout.WINDOW

    /** Interseção do raio com o plano; devolve t (>0) ou -1. Preenche [uv] (0..1, origem no canto superior esquerdo). */
    private fun intersect(pl: DockLayout.Plane): Float {
        if (d[2] > -1e-4f) return -1f
        val t = (pl.cz - o[2]) / d[2]
        if (t <= 0f) return -1f
        val hx = o[0] + d[0] * t
        val hy = o[1] + d[1] * t
        uv[0] = (hx - pl.cx) / pl.w + 0.5f
        uv[1] = 0.5f - (hy - pl.cy) / pl.h
        return t
    }

    private fun inside() = uv[0] in 0f..1f && uv[1] in 0f..1f

    private fun tracked(h: HandPose) = h.orientationValid || h.positionValid

    fun update(
        dock: Dock,
        left: HandPose, right: HandPose,
        head: FloatArray,
        modelL: FloatArray, modelR: FloatArray,
        muzzleL: Float, muzzleR: Float,
        tapDown: Boolean
    ) {
        // PLUS: clique alterna ambiente <-> realidade mista
        val plus = right.buttons.pressed(JoyConButtons.PLUS)
        if (plus && !prevPlus) onPlusClick?.invoke()
        prevPlus = plus

        // MINUS: clique curto mostra/esconde o dock; segurar recentraliza tudo
        val minus = left.buttons.pressed(JoyConButtons.MINUS)
        val nowMs = System.currentTimeMillis()
        if (minus && !prevMinus) { minusSince = nowMs; minusFired = false }
        if (minus && !minusFired && nowMs - minusSince >= HOLD_MS) { minusFired = true; onMinusHold?.invoke() }
        if (!minus && prevMinus && !minusFired) dock.toggle()
        prevMinus = minus

        // B: fecha o jogo aberto; sem jogo, esconde o dock
        val bBtn = right.buttons.pressed(JoyConButtons.B) || left.buttons.pressed(JoyConButtons.B)
        if (bBtn && !prevB) {
            if (gameMode) onCloseGame?.invoke() else if (dock.visible) dock.toggle()
        }
        prevB = bBtn

        // fonte do ponteiro: mão direita rastreada > esquerda rastreada > olhar
        val src: HandPose?
        val m: FloatArray?
        val muzzle: Float
        when {
            tracked(right) -> { src = right; m = modelR; muzzle = muzzleR }
            tracked(left) -> { src = left; m = modelL; muzzle = muzzleL }
            else -> { src = null; m = null; muzzle = 0f }
        }
        if (m != null) {
            val handDirection = if (src === right) handDirectionRight else handDirectionLeft
            if (handDirection != null && handDirection.size >= 3) {
                // No modo mãos, o raio começa no centro da palma e segue o gesto espacial da mão.
                d[0] = handDirection[0]; d[1] = handDirection[1]; d[2] = handDirection[2]
                o[0] = m[12]; o[1] = m[13]; o[2] = m[14]
            } else {
                // frente = -Z local (coluna 2 da matriz)
                d[0] = -m[8]; d[1] = -m[9]; d[2] = -m[10]
                o[0] = m[12] + m[8] * muzzle; o[1] = m[13] + m[9] * muzzle; o[2] = m[14] + m[10] * muzzle
            }
        } else {
            d[0] = -head[8]; d[1] = -head[9]; d[2] = -head[10]
            o[0] = 0f; o[1] = 0f; o[2] = 0f
        }
        val len = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
        if (len < 1e-5f) { hasRay = false; return }
        d[0] /= len; d[1] /= len; d[2] /= len
        hasRay = true

        // clique vindo dos controles (botões)
        // ZR ou ZL selecionam o item sob o ponteiro, mesmo quando
        // o outro Joy-Con está fornecendo a orientação do apontador.
        val ctrlClick =
            right.buttons.pressed(JoyConButtons.ZR or JoyConButtons.R or JoyConButtons.A) ||
            left.buttons.pressed(JoyConButtons.ZL or JoyConButtons.L)

        lastClick = ctrlClick || tapDown
        if (!dock.visible && gameMode) {
            hasRay = false; hasHit = false
            if (wasDown && downTarget != Dock.TARGET_NONE) dock.postPointer(downTarget, lastX, lastY, PanelApp.UP)
            wasDown = false; downTarget = Dock.TARGET_NONE
            prevCtrlClick = ctrlClick
            suppress = true
            return
        }
        if (!dock.visible) {
            // dock fechado: só a linha; apertar o botão abre o menu de modelos
            hasHit = false
            rayLen = 1.5f
            if (wasDown && downTarget != Dock.TARGET_NONE) dock.postPointer(downTarget, lastX, lastY, PanelApp.UP)
            wasDown = false; downTarget = Dock.TARGET_NONE
            if (ctrlClick && !prevCtrlClick && !extBlock) {
                dock.postOpenApp("models")
                suppress = true
            }
            prevCtrlClick = ctrlClick
            if (!ctrlClick) suppress = false
            return
        }

        // dock aberto: ignora o clique que acabou de abrir o menu até soltar o botão
        if (suppress) {
            if (!ctrlClick) suppress = false
        }
        val click = !suppress && (tapDown || ctrlClick)
        prevCtrlClick = ctrlClick

        // barras de arrastar (acima da janela e acima da barra de apps)
        if (dragging != 0) {
            if (click) {
                val pl = handlePlane(dragging)
                if (hitAtZ(pl)) {
                    pl.cx = (hx - dragOffX).coerceIn(-2.5f, 2.5f)
                    pl.cy = (hy - dragOffY).coerceIn(-1.5f, 1.8f)
                }
                hasHit = false; rayLen = 2.5f
                return
            }
            dragging = 0; wasDown = false
        }
        hoverHandle = 0
        for (hid in HANDLES) {
            val pl = handlePlane(hid)
            if (hitAtZ(pl) && abs(hx - pl.cx) <= pl.w / 2f && abs(hy - handleY(pl)) <= HANDLE_H / 2f + 0.01f) {
                hoverHandle = hid
                break
            }
        }
        if (hoverHandle != 0) {
            val pl = handlePlane(hoverHandle)
            hasHit = true; rayLen = (pl.cz - o[2]) / d[2]
            hitPos[0] = hx; hitPos[1] = hy; hitPos[2] = pl.cz
            if (click && !wasDown) {
                dragging = hoverHandle
                dragOffX = hx - pl.cx; dragOffY = hy - pl.cy
                wasDown = true; downTarget = Dock.TARGET_NONE
            }
            return
        }

        // alvo atual: barra (mais perto) antes da janela
        var target = Dock.TARGET_NONE
        var px = 0f
        var py = 0f
        hasHit = false
        rayLen = 2.5f
        for (cand in TARGETS) {
            val pl = plane(cand)
            val t = intersect(pl)
            if (t > 0f && inside()) {
                target = cand
                px = uv[0] * pl.pxW
                py = uv[1] * pl.pxH
                rayLen = t
                hasHit = true
                hitPos[0] = o[0] + d[0] * t; hitPos[1] = o[1] + d[1] * t; hitPos[2] = o[2] + d[2] * t
                break
            }
        }

        if (click && !wasDown) {
            wasDown = true
            if (target != Dock.TARGET_NONE) {
                downTarget = target
                lastX = px; lastY = py
                dock.postPointer(target, px, py, PanelApp.DOWN)
            }
        } else if (click && wasDown) {
            if (downTarget != Dock.TARGET_NONE) {
                val pl = plane(downTarget)
                if (intersect(pl) > 0f) {
                    lastX = uv[0].coerceIn(0f, 1f) * pl.pxW
                    lastY = uv[1].coerceIn(0f, 1f) * pl.pxH
                }
                dock.postPointer(downTarget, lastX, lastY, PanelApp.MOVE)
            }
        } else if (!click && wasDown) {
            if (downTarget != Dock.TARGET_NONE) dock.postPointer(downTarget, lastX, lastY, PanelApp.UP)
            wasDown = false
            downTarget = Dock.TARGET_NONE
        } else {
            // sem botão: passar o mouse
            if (target != lastHoverTarget || abs(px - lastHoverX) > 0.5f || abs(py - lastHoverY) > 0.5f) {
                lastHoverTarget = target; lastHoverX = px; lastHoverY = py
                dock.postPointer(target, px, py, PanelApp.HOVER)
            }
        }

        // rolagem pelo analógico do controle que aponta
        if (target == Dock.TARGET_WINDOW) {
            val sy = (src ?: right).stick.second
            if (abs(sy) > 0.25f) dock.postScroll(-sy * 40f)
        }
    }

    fun draw(vp: FloatArray, dock: Dock) {
        if (dock.visible) {
            dock.windowSurface.consume { gl.uploadTexture(winTex, it) }
            dock.barSurface.consume { gl.uploadTexture(barTex, it) }
            quad(vp, DockLayout.WINDOW, winTex)
            quad(vp, DockLayout.BAR, barTex)
            for (hid in HANDLES) {
                val pl = handlePlane(hid)
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, pl.cx, handleY(pl), pl.cz)
                val on = hid == hoverHandle || hid == dragging
                val c = if (on) 0.95f else 0.55f
                gl.box(vp, model, pl.w, HANDLE_H, 0.006f, c * 0.6f, c * 0.75f, c, 0.95f)
                gl.box(vp, model, 0.14f, 0.012f, 0.008f, 0.1f, 0.12f, 0.2f, 1f)
            }
        }

        if (hasRay) {
            seg[0] = o[0]; seg[1] = o[1]; seg[2] = o[2]
            val rl = if (extRayLen > 0f) extRayLen else rayLen
            seg[3] = o[0] + d[0] * rl; seg[4] = o[1] + d[1] * rl; seg[5] = o[2] + d[2] * rl
            if (dock.visible) gl.lines(vp, ident, seg, 6, 1f, 0.95f, 0.4f, 0.9f, 2f)
            else gl.lines(vp, ident, seg, 6, 0.6f, 0.85f, 1f, 0.6f, 2f)
        }
        if (dock.visible && hasHit) {
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, hitPos[0], hitPos[1], hitPos[2])
            val c = if (wasDown) 1f else 0.9f
            gl.box(vp, model, 0.02f, 0.02f, 0.004f, c, if (wasDown) 0.4f else 0.95f, 0.3f, 1f)
        }
    }

    private fun quad(vp: FloatArray, pl: DockLayout.Plane, tex: Int) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, pl.cx, pl.cy, pl.cz)
        gl.texturedQuad(vp, model, pl.w, pl.h, tex, 0.96f)
    }

    private companion object {
        val TARGETS = intArrayOf(Dock.TARGET_BAR, Dock.TARGET_WINDOW)
        const val H_WIN = 10
        const val H_BAR = 11
        val HANDLES = intArrayOf(H_BAR, H_WIN)
        const val HANDLE_H = 0.05f
        const val HOLD_MS = 700L
    }
}
