package com.joyconxr.body

import com.joyconxr.net.BodyFrame

/**
 * Pose de pernas recebida do Dayly Body, no referencial do CORPO (já desfeito o giro dos quadris em relação à câmera).
 * [legs]: 4 vetores unitários (x,y,z), em ordem: coxa esquerda, canela esquerda, coxa direita, canela direita.
 * "Esquerda" = esquerda da pessoa = -X no espaço do avatar. Frente = -Z, cima = +Y.
 */
class BodyState {
    val legs = floatArrayOf(0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f)
    @Volatile var lastMs = 0L
        private set
    @Volatile var fps = 0
        private set
    @Volatile var hipsYawDeg = 0f
        private set
    private var count = 0
    private var t0 = 0L

    fun active() = System.currentTimeMillis() - lastMs < 700

    fun update(f: BodyFrame) {
        val p = f.p
        // giro dos quadris: vetor quadril esquerdo -> direito da pessoa (+X quando de frente)
        val vx = p[BodyFrame.R_HIP * 3] - p[BodyFrame.L_HIP * 3]
        val vz = p[BodyFrame.R_HIP * 3 + 2] - p[BodyFrame.L_HIP * 3 + 2]
        val th = Math.atan2(-vz.toDouble(), vx.toDouble()).toFloat()
        val c = Math.cos(th.toDouble()).toFloat(); val s = Math.sin(th.toDouble()).toFloat()
        hipsYawDeg = Math.toDegrees(th.toDouble()).toFloat()
        fun seg(a: Int, b: Int, out: Int) {
            if (f.vis[a] < 0.35f || f.vis[b] < 0.35f) return
            var dx = p[b * 3] - p[a * 3]; val dy = p[b * 3 + 1] - p[a * 3 + 1]; var dz = p[b * 3 + 2] - p[a * 3 + 2]
            val rx = dx * c - dz * s; val rz = dx * s + dz * c      // Ry(-th)
            dx = rx; dz = rz
            val l = Math.sqrt((dx * dx + dy * dy + dz * dz).toDouble()).toFloat()
            if (l < 0.05f) return
            val k = 0.5f
            legs[out] += (dx / l - legs[out]) * k
            legs[out + 1] += (dy / l - legs[out + 1]) * k
            legs[out + 2] += (dz / l - legs[out + 2]) * k
            // renormaliza
            val m = Math.sqrt((legs[out] * legs[out] + legs[out + 1] * legs[out + 1] + legs[out + 2] * legs[out + 2]).toDouble()).toFloat()
            if (m > 1e-4f) { legs[out] /= m; legs[out + 1] /= m; legs[out + 2] /= m }
        }
        seg(BodyFrame.L_HIP, BodyFrame.L_KNEE, 0); seg(BodyFrame.L_KNEE, BodyFrame.L_ANKLE, 3)
        seg(BodyFrame.R_HIP, BodyFrame.R_KNEE, 6); seg(BodyFrame.R_KNEE, BodyFrame.R_ANKLE, 9)
        val now = System.currentTimeMillis()
        lastMs = now
        count++
        if (now - t0 >= 1000) { fps = count; count = 0; t0 = now }
    }
}
