package com.joyconxr.render

import android.opengl.Matrix
import com.joyconxr.bluetooth.JoyConButtons
import com.joyconxr.bluetooth.JoyConSide
import com.joyconxr.tracking.HandPose

/**
 * Controle virtual. Eixos locais (mão direita, como o OpenGL): X direita, Y para cima
 * (face dos botões), FRENTE = -Z. O padrão é um Joy-Con feito de caixas; se [model] estiver
 * definido, desenha a malha GLB no lugar (tingida pela cor do corpo escolhida).
 */
class VirtualController3D(val side: JoyConSide) {

    @Volatile var pose: HandPose? = null

    /** Cor do corpo (RGB 0..1). Padrão: azul (esq) / vermelho (dir). */
    @Volatile var bodyRgb: FloatArray =
        if (side == JoyConSide.LEFT) floatArrayOf(0.10f, 0.65f, 0.90f) else floatArrayOf(0.90f, 0.25f, 0.25f)

    /** Modelo GLB; null = Joy-Con padrão. */
    @Volatile var model: GlbModel? = null

    /** Posição Z da ponta da frente (negativa), de onde sai a linha de apontar. */
    val muzzleZ: Float get() = model?.muzzleZ ?: DEFAULT_MUZZLE_Z

    fun setBodyColor(argb: Int) {
        bodyRgb = floatArrayOf(
            android.graphics.Color.red(argb) / 255f,
            android.graphics.Color.green(argb) / 255f,
            android.graphics.Color.blue(argb) / 255f
        )
    }

    private val part = FloatArray(16)
    private val axes = floatArrayOf(
        0f, 0f, 0f, 0.07f, 0f, 0f,
        0f, 0f, 0f, 0f, 0.07f, 0f,
        0f, 0f, 0f, 0f, 0f, -0.07f   // azul = frente
    )
    private val axis = FloatArray(6)

    private class Btn(val x: Float, val z: Float, val mask: Int)

    // z negativo = para a frente
    private val buttons: List<Btn> =
        if (side == JoyConSide.RIGHT) listOf(
            Btn(0.011f, 0.015f, JoyConButtons.A),
            Btn(0f, 0.004f, JoyConButtons.B),
            Btn(0f, 0.026f, JoyConButtons.X),
            Btn(-0.011f, 0.015f, JoyConButtons.Y)
        ) else listOf(
            Btn(0f, -0.031f, JoyConButtons.UP),
            Btn(0f, -0.009f, JoyConButtons.DOWN),
            Btn(-0.011f, -0.020f, JoyConButtons.LEFT),
            Btn(0.011f, -0.020f, JoyConButtons.RIGHT)
        )

    private val stickZ = if (side == JoyConSide.RIGHT) -0.025f else 0.020f

    private val anyMask: Int =
        if (side == JoyConSide.RIGHT)
            JoyConButtons.A or JoyConButtons.B or JoyConButtons.X or JoyConButtons.Y or
                JoyConButtons.ZR or JoyConButtons.R or JoyConButtons.R_STICK
        else
            JoyConButtons.UP or JoyConButtons.DOWN or JoyConButtons.LEFT or JoyConButtons.RIGHT or
                JoyConButtons.ZL or JoyConButtons.L or JoyConButtons.L_STICK

    fun draw(gl: GlDraw, vp: FloatArray, modelMatrix: FloatArray) {
        val p = pose ?: return
        val rgb = bodyRgb
        val br = rgb[0]; val bg = rgb[1]; val bb = rgb[2]
        val tracked = p.orientationValid || p.positionValid
        val k = if (tracked) 1f else 0.45f   // cinza = sem rastreio
        val a = if (tracked) 1f else 0.7f
        val gray = 0.35f

        val glb = model
        if (glb != null) {
            val flash = if (p.buttons.pressed(anyMask)) 0.35f else 0f
            gl.mesh(
                vp, modelMatrix, glb,
                (gray + (br - gray) * k + flash).coerceAtMost(1f),
                (gray + (bg - gray) * k + flash).coerceAtMost(1f),
                (gray + (bb - gray) * k + flash).coerceAtMost(1f), a
            )
        } else {
            drawJoyCon(gl, vp, modelMatrix, p, br, bg, bb, k, a, gray)
        }

        // eixos locais (indicador de rotação): X vermelho, Y verde, frente azul
        for (i in 0 until 3) {
            System.arraycopy(axes, i * 6, axis, 0, 6)
            val (r, g, bl) = when (i) { 0 -> Triple(1f, 0.2f, 0.2f); 1 -> Triple(0.2f, 1f, 0.2f); else -> Triple(0.3f, 0.5f, 1f) }
            gl.lines(vp, modelMatrix, axis, 6, r, g, bl, 1f, 3f)
        }
    }

    private fun drawJoyCon(
        gl: GlDraw, vp: FloatArray, modelMatrix: FloatArray, p: HandPose,
        br: Float, bg: Float, bb: Float, k: Float, a: Float, gray: Float
    ) {
        // corpo
        gl.box(vp, modelMatrix, 0.035f, 0.014f, 0.10f,
            gray + (br - gray) * k, gray + (bg - gray) * k, gray + (bb - gray) * k, a)

        // botões
        val b = p.buttons
        for (btn in buttons) {
            val pressed = b.pressed(btn.mask)
            val y = if (pressed) 0.0068f else 0.0085f
            Matrix.translateM(part, 0, modelMatrix, 0, btn.x, y, btn.z)
            val c = if (pressed) 1f else 0.15f
            gl.box(vp, part, 0.008f, 0.004f, 0.008f, c, c, if (pressed) 0.4f else 0.15f)
        }

        // analógico (cima no analógico = para a frente)
        val sx = p.stick.first * 0.006f
        val sz = -p.stick.second * 0.006f
        val stickPressed = if (side == JoyConSide.RIGHT) b.pressed(JoyConButtons.R_STICK) else b.pressed(JoyConButtons.L_STICK)
        Matrix.translateM(part, 0, modelMatrix, 0, sx, if (stickPressed) 0.0095f else 0.0105f, stickZ + sz)
        gl.box(vp, part, 0.012f, 0.006f, 0.012f, 0.1f, 0.1f, 0.1f)

        // gatilhos (ZL/L ou ZR/R) na ponta da frente
        val trig = if (side == JoyConSide.RIGHT) (JoyConButtons.ZR or JoyConButtons.R) else (JoyConButtons.ZL or JoyConButtons.L)
        val trigPressed = b.pressed(trig)
        Matrix.translateM(part, 0, modelMatrix, 0, 0f, if (trigPressed) 0.0f else 0.004f, -0.054f)
        val tc = if (trigPressed) 1f else 0.2f
        gl.box(vp, part, 0.030f, 0.008f, 0.006f, tc, tc, if (trigPressed) 0.4f else 0.2f)
    }

    companion object {
        const val DEFAULT_MUZZLE_Z = -0.057f
    }
}
