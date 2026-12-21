package com.joyconxr.vision

import kotlin.math.hypot

/**
 * Reconhecimento de gestos a partir dos 21 landmarks do MediaPipe.
 * Coordenadas normalizadas da imagem; não depende de dedo indicador apontando
 * para controlar o ponteiro.
 */
data class HandGestureState(
    val peace: Boolean = false,
    val pinch: Boolean = false,
    val pistol: Boolean = false,
    val palmX: Float = 0.5f,
    val palmY: Float = 0.5f
)

object HandGestureController {
    fun classify(points: FloatArray): HandGestureState {
        if (points.size < 42) return HandGestureState()
        fun x(i: Int) = points[i * 2]
        fun y(i: Int) = points[i * 2 + 1]
        fun distance(a: Int, b: Int): Float =
            hypot((x(a) - x(b)).toDouble(), (y(a) - y(b)).toDouble()).toFloat()

        // Extensão relativa ao pulso, mais estável que comparar somente o eixo Y.
        fun extended(tip: Int, pip: Int): Boolean = distance(0, tip) > distance(0, pip) * 1.12f
        val index = extended(8, 6)
        val middle = extended(12, 10)
        val ring = extended(16, 14)
        val little = extended(20, 18)
        val peace = index && middle && !ring && !little

        // Pinça entre a ponta do polegar e a ponta do indicador.
        val pinch = distance(4, 8) < 0.055f

        // Pistola: indicador e polegar estendidos, demais dedos recolhidos.
        // A orientação (cima/frente/trás) não altera o reconhecimento.
        val thumb = distance(0, 4) > distance(0, 3) * 1.08f
        val pistol = index && thumb && !middle && !ring && !little && !pinch

        // Centro da palma: média do pulso e das articulações MCP.
        val palmX = (x(0) + x(5) + x(9) + x(13) + x(17)) / 5f
        val palmY = (y(0) + y(5) + y(9) + y(13) + y(17)) / 5f
        return HandGestureState(peace, pinch, pistol, palmX, palmY)
    }
}
