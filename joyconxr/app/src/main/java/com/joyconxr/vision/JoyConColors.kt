package com.joyconxr.vision

import android.graphics.Color
import kotlin.math.abs
import kotlin.math.min

/**
 * Cor de um Joy-Con (ou de um marcador colorido preso nele).
 * [argb] é o valor aproximado para mostrar na interface; unidades reais variam com
 * o lote e a iluminação, então a câmera ainda deve ser usada para refinar (COR ESQ/DIR).
 */
data class JoyConColor(
    val name: String,
    val argb: Int,
    /** false = cor de baixa saturação/difícil: o rastreio tende a se confundir com o ambiente. */
    val reliable: Boolean = true,
    private val override: HsvRange? = null
) {
    /** Referência em HSV do OpenCV (H 0..179, S/V 0..255). */
    val h: Int
    val s: Int
    val v: Int

    init {
        val hsv = FloatArray(3)
        Color.colorToHSV(argb, hsv)
        h = (hsv[0] / 2f).toInt().coerceIn(0, 179)
        s = (hsv[1] * 255f).toInt().coerceIn(0, 255)
        v = (hsv[2] * 255f).toInt().coerceIn(0, 255)
    }

    val range: HsvRange get() = override ?: HsvRange.around(h, s, v)
}

object JoyConColors {
    val all: List<JoyConColor> = listOf(
        JoyConColor("Azul neon", 0xFF0AB9E6.toInt()),
        JoyConColor("Vermelho neon", 0xFFFF3C28.toInt()),
        JoyConColor("Verde neon", 0xFF1EDC00.toInt()),
        JoyConColor("Rosa neon", 0xFFFF3278.toInt()),
        JoyConColor("Roxo neon", 0xFFB400E6.toInt()),
        JoyConColor("Laranja neon", 0xFFFF6A00.toInt()),
        JoyConColor("Amarelo neon", 0xFFE6FF00.toInt()),
        JoyConColor("Azul pastel", 0xFF96DCFF.toInt(), reliable = false),
        JoyConColor("Rosa pastel", 0xFFFFB4DC.toInt(), reliable = false),
        JoyConColor("Verde pastel", 0xFFB4F0B4.toInt(), reliable = false),
        // Edição Animal Crossing (medido numa foto): menta H≈85 S≈100, azul-céu H≈92 S≈140
        JoyConColor("Menta (Animal Crossing)", 0xFF7DC8BE.toInt(),
            override = HsvRange(77, 93, 40, 200, 55, 255)),
        JoyConColor("Azul-céu (Animal Crossing)", 0xFF64CDD7.toInt(),
            override = HsvRange(87, 103, 70, 255, 55, 255)),
        JoyConColor("Cinza", 0xFF828282.toInt(), reliable = false,
            override = HsvRange(0, 179, 0, 60, 60, 200))
    )

    fun get(index: Int): JoyConColor? = all.getOrNull(index)

    /** Cor mais próxima da amostra HSV; devolve (índice, distância). Distância < ~40 = boa correspondência. */
    fun nearest(h: Int, s: Int, v: Int): Pair<Int, Float> {
        var best = 0
        var bestD = Float.MAX_VALUE
        for ((i, c) in all.withIndex()) {
            val dh = abs(h - c.h).let { min(it, 180 - it) }
            // para cores pouco saturadas o matiz quase não importa
            val hueWeight = if (c.s < 70 || s < 70) 0.3f else 2f
            val d = dh * hueWeight + abs(s - c.s) * 0.3f + abs(v - c.v) * 0.2f
            if (d < bestD) { bestD = d; best = i }
        }
        return Pair(best, bestD)
    }

    /** Cor RGB (0..1) a partir de HSV do OpenCV, para pintar o modelo 3D. */
    fun hsvToArgb(h: Int, s: Int, v: Int): Int =
        Color.HSVToColor(floatArrayOf(h * 2f, s / 255f, v / 255f))
}
