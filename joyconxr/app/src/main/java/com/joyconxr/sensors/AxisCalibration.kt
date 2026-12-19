package com.joyconxr.sensors

import com.joyconxr.core.Vec3

/**
 * Rotação fixa do referencial do sensor (como o Joy-Con reporta) para o referencial do corpo
 * usado pelo filtro: X = direita, Y = frente (ponta dos gatilhos), Z = cima (face dos botões).
 *
 * Em vez de confiar em convenções de eixo/sinal de cada lado (L/R), a base é medida:
 *   1. controle parado e plano, botões para cima  -> gravidade = eixo "cima"
 *   2. ponta dos gatilhos levantada               -> componente perpendicular = eixo "frente"
 * O mesmo giro vale para acelerômetro e giroscópio (mesmo chip, mesmos eixos).
 */
class AxisCalibration(val right: Vec3, val forward: Vec3, val up: Vec3) {

    fun toBody(v: Vec3) = Vec3(v dot right, v dot forward, v dot up)

    fun encode(): String = listOf(right, forward, up).joinToString(",") { "${it.x};${it.y};${it.z}" }

    companion object {
        val IDENTITY = AxisCalibration(Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f))

        /** Inclinação mínima (ângulo entre as duas poses) para achar a frente: ~20°. */
        private const val MIN_TILT = 0.34f

        /**
         * [flat]: aceleração média com o controle plano; [noseUp]: com a ponta da frente levantada.
         * Devolve null se a inclinação foi pequena demais.
         */
        fun fromAccel(flat: Vec3, noseUp: Vec3): AxisCalibration? {
            val u = flat.normalized()
            if (u.length() < 0.5f) return null
            val a2 = noseUp.normalized()
            val perp = a2 - u * (a2 dot u)
            if (perp.length() < MIN_TILT) return null
            val f = perp.normalized()
            val r = (f cross u).normalized()
            return AxisCalibration(r, f, u)
        }

        fun decode(s: String?): AxisCalibration? {
            if (s.isNullOrEmpty()) return null
            val vs = s.split(',').mapNotNull { part ->
                val c = part.split(';').mapNotNull { it.toFloatOrNull() }
                if (c.size == 3) Vec3(c[0], c[1], c[2]) else null
            }
            return if (vs.size == 3) AxisCalibration(vs[0], vs[1], vs[2]) else null
        }
    }
}
