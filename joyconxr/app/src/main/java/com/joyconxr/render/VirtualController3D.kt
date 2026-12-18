package com.joyconxr.render

import android.opengl.Matrix
import com.joyconxr.bluetooth.JoyConButtons
import com.joyconxr.bluetooth.JoyConSide
import com.joyconxr.tracking.HandPose

/**
 * Modelo 3D de um Joy-Con feito de caixas. Eixos locais: X direita, Y para cima
 * (face dos botões), Z ao longo do comprimento. Botões afundam e acendem ao serem pressionados.
 */
class VirtualController3D(val side: JoyConSide) {

    @Volatile var pose: HandPose? = null

    /** Cor do corpo (RGB 0..1). Padrão: azul (esq) / vermelho (dir). */
    @Volatile var bodyRgb: FloatArray =
        if (side == JoyConSide.LEFT) floatArrayOf(0.10f, 0.65f, 0.90f) else floatArrayOf(0.90f, 0.25f, 0.25f)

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
        0f, 0f, 0f, 0f, 0f, 0.07f
    )
    private val axis = FloatArray(6)

    private data class Btn(val x: Float, val z: Float, val mask: Int)

    private val buttons: List<Btn> =
        if (side == JoyConSide.RIGHT) listOf(
            Btn(0.011f, -0.015f, JoyConButtons.A),
            Btn(0f, -0.004f, JoyConButtons.B),
            Btn(0f, -0.026f, JoyConButtons.X),
            Btn(-0.011f, -0.015f, JoyConButtons.Y)
        ) else listOf(
            Btn(0f, 0.031f, JoyConButtons.UP),
            Btn(0f, 0.009f, JoyConButtons.DOWN),
            Btn(-0.011f, 0.020f, JoyConButtons.LEFT),
            Btn(0.011f, 0.020f, JoyConButtons.RIGHT)
        )

    private val stickZ = if (side == JoyConSide.RIGHT) 0.025f else -0.020f

    fun draw(gl: GlDraw, vp: FloatArray, model: FloatArray) {
        val p = pose ?: return
        val rgb = bodyRgb
        val br = rgb[0]; val bg = rgb[1]; val bb = rgb[2]
        val k = if (p.orientationValid || p.positionValid) 1f else 0.45f   // cinza = sem rastreio
        val a = if (p.orientationValid || p.positionValid) 1f else 0.7f
        val gray = 0.35f

        // corpo
        gl.box(vp, model, 0.035f, 0.014f, 0.10f,
            gray + (br - gray) * k, gray + (bg - gray) * k, gray + (bb - gray) * k, a)

        // botões
        val b = p.buttons
        for (btn in buttons) {
            val pressed = b.pressed(btn.mask)
            val y = if (pressed) 0.0068f else 0.0085f
            Matrix.translateM(part, 0, model, 0, btn.x, y, btn.z)
            val c = if (pressed) 1f else 0.15f
            gl.box(vp, part, 0.008f, 0.004f, 0.008f, c, c, if (pressed) 0.4f else 0.15f)
        }

        // analógico
        val sx = p.stick.first * 0.006f
        val sz = p.stick.second * 0.006f
        val stickPressed = if (side == JoyConSide.RIGHT) b.pressed(JoyConButtons.R_STICK) else b.pressed(JoyConButtons.L_STICK)
        Matrix.translateM(part, 0, model, 0, sx, if (stickPressed) 0.0095f else 0.0105f, stickZ + sz)
        gl.box(vp, part, 0.012f, 0.006f, 0.012f, 0.1f, 0.1f, 0.1f)

        // gatilhos (ZL/L ou ZR/R)
        val trig = if (side == JoyConSide.RIGHT) (JoyConButtons.ZR or JoyConButtons.R) else (JoyConButtons.ZL or JoyConButtons.L)
        val trigPressed = b.pressed(trig)
        Matrix.translateM(part, 0, model, 0, 0f, if (trigPressed) 0.0f else 0.004f, 0.054f)
        val tc = if (trigPressed) 1f else 0.2f
        gl.box(vp, part, 0.030f, 0.008f, 0.006f, tc, tc, if (trigPressed) 0.4f else 0.2f)

        // eixos locais (indicador de rotação): X vermelho, Y verde, Z azul
        for (i in 0 until 3) {
            System.arraycopy(axes, i * 6, axis, 0, 6)
            val (r, g, bl) = when (i) { 0 -> Triple(1f, 0.2f, 0.2f); 1 -> Triple(0.2f, 1f, 0.2f); else -> Triple(0.3f, 0.5f, 1f) }
            gl.lines(vp, model, axis, 6, r, g, bl, 1f, 3f)
        }
    }
}
