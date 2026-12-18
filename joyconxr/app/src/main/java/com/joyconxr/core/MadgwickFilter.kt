package com.joyconxr.core

import kotlin.math.sqrt

/**
 * Filtro de Madgwick, variante IMU (giroscópio + acelerômetro, sem magnetômetro).
 *
 * Sem magnetômetro o yaw não tem referência absoluta e deriva lentamente;
 * pitch e roll são corrigidos pela gravidade. Use [reset] ou recentralização
 * (CalibrationManager) para zerar o yaw.
 *
 * Entradas: giroscópio em rad/s, acelerômetro em qualquer unidade (é normalizado).
 */
class MadgwickFilter(var beta: Float = 0.1f) {

    var q: Quaternion = Quaternion.IDENTITY
        private set

    fun reset(initial: Quaternion = Quaternion.IDENTITY) {
        q = initial.normalized()
    }

    fun update(gx: Float, gy: Float, gz: Float, ax: Float, ay: Float, az: Float, dt: Float) {
        if (dt <= 0f) return
        var q0 = q.w
        var q1 = q.x
        var q2 = q.y
        var q3 = q.z

        // Derivada do quaternion pelo giroscópio
        var qDot1 = 0.5f * (-q1 * gx - q2 * gy - q3 * gz)
        var qDot2 = 0.5f * (q0 * gx + q2 * gz - q3 * gy)
        var qDot3 = 0.5f * (q0 * gy - q1 * gz + q3 * gx)
        var qDot4 = 0.5f * (q0 * gz + q1 * gy - q2 * gx)

        val aNorm = sqrt(ax * ax + ay * ay + az * az)
        if (aNorm > 1e-6f) {
            val nax = ax / aNorm
            val nay = ay / aNorm
            val naz = az / aNorm

            // Função objetivo (gravidade estimada vs medida) e gradiente
            val f1 = 2f * (q1 * q3 - q0 * q2) - nax
            val f2 = 2f * (q0 * q1 + q2 * q3) - nay
            val f3 = 2f * (0.5f - q1 * q1 - q2 * q2) - naz

            var s0 = -2f * q2 * f1 + 2f * q1 * f2
            var s1 = 2f * q3 * f1 + 2f * q0 * f2 - 4f * q1 * f3
            var s2 = -2f * q0 * f1 + 2f * q3 * f2 - 4f * q2 * f3
            var s3 = 2f * q1 * f1 + 2f * q2 * f2

            val sNorm = sqrt(s0 * s0 + s1 * s1 + s2 * s2 + s3 * s3)
            if (sNorm > 1e-9f) {
                s0 /= sNorm; s1 /= sNorm; s2 /= sNorm; s3 /= sNorm
                qDot1 -= beta * s0
                qDot2 -= beta * s1
                qDot3 -= beta * s2
                qDot4 -= beta * s3
            }
        }

        q0 += qDot1 * dt
        q1 += qDot2 * dt
        q2 += qDot3 * dt
        q3 += qDot4 * dt
        q = Quaternion(q0, q1, q2, q3).normalized()
    }
}
