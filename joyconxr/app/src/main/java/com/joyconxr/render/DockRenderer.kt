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
    private var prevToggle = false
    private var prevCtrlClick = false
    private var suppress = false
    /** true durante o Beat Saber com o dock fechado: sem linha de apontar e sem abrir o menu. */
    @Volatile var gameMode = false

    private val uv = FloatArray(2)
    private val model = FloatArray(16)
    private val ident = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val seg = FloatArray(6)

    fun init() {
        winTex = gl.createTexture()
        barTex = gl.createTexture()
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
        // MINUS (esq) / PLUS (dir) mostram/escondem o dock
        val toggle = left.buttons.pressed(JoyConButtons.MINUS) || right.buttons.pressed(JoyConButtons.PLUS)
        if (toggle && !prevToggle) dock.toggle()
        prevToggle = toggle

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
            // frente = -Z local (coluna 2 da matriz)
            d[0] = -m[8]; d[1] = -m[9]; d[2] = -m[10]
            o[0] = m[12] + m[8] * muzzle; o[1] = m[13] + m[9] * muzzle; o[2] = m[14] + m[10] * muzzle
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
            if (ctrlClick && !prevCtrlClick) {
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
        }

        if (hasRay) {
            seg[0] = o[0]; seg[1] = o[1]; seg[2] = o[2]
            seg[3] = o[0] + d[0] * rayLen; seg[4] = o[1] + d[1] * rayLen; seg[5] = o[2] + d[2] * rayLen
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
    }
}
