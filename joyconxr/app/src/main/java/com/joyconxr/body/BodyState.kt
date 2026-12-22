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
    // ---- braços (referencial câmera/avatar: X direita da pessoa, Y cima, frente -Z), relativos ao meio das orelhas
    /** Posição do pulso (x,y,z) e direção da mão/antebraço (x,y,z) de [esquerda, direita] da PESSOA. */
    val wristPos = arrayOf(FloatArray(3), FloatArray(3))
    val armDir = arrayOf(floatArrayOf(0f, 0f, -1f), floatArrayOf(0f, 0f, -1f))
    @Volatile var armSeen = longArrayOf(0L, 0L)
    private val armInit = booleanArrayOf(false, false)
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
        updateArms(f)
        val now = System.currentTimeMillis()
        lastMs = now
        count++
        if (now - t0 >= 1000) { fps = count; count = 0; t0 = now }
    }

    /** O braço [side] (0 = esquerdo, 1 = direito) está sendo visto agora? */
    fun armValid(side: Int) = System.currentTimeMillis() - armSeen[side] < 400

    private fun updateArms(f: BodyFrame) {
        val p = f.p
        // referência da cabeça: meio das orelhas (ou nariz)
        val ref = FloatArray(3)
        if (f.vis[7] >= 0.3f && f.vis[8] >= 0.3f) for (k in 0..2) ref[k] = (p[7 * 3 + k] + p[8 * 3 + k]) / 2f
        else if (f.vis[0] >= 0.3f) for (k in 0..2) ref[k] = p[k]
        else return
        for (side in 0..1) {
            val sh = if (side == 0) 11 else 12; val el = if (side == 0) 13 else 14
            val wr = if (side == 0) 15 else 16; val ix = if (side == 0) 19 else 20
            if (f.vis[wr] < 0.45f || f.vis[el] < 0.4f || f.vis[sh] < 0.3f) continue
            val e = FloatArray(3); val u1 = FloatArray(3); val u2 = FloatArray(3)
            for (k in 0..2) { e[k] = p[wr * 3 + k] - ref[k]; u1[k] = p[wr * 3 + k] - p[el * 3 + k] }
            norm3(u1)
            if (f.vis[ix] >= 0.3f) { for (k in 0..2) u2[k] = p[ix * 3 + k] - p[wr * 3 + k]; norm3(u2) } else for (k in 0..2) u2[k] = u1[k]
            val d = FloatArray(3) { u1[it] * 0.6f + u2[it] * 0.4f }; norm3(d)
            if (!armInit[side]) { for (k in 0..2) { wristPos[side][k] = e[k]; armDir[side][k] = d[k] }; armInit[side] = true }
            else for (k in 0..2) {
                wristPos[side][k] += (e[k] - wristPos[side][k]) * 0.55f
                armDir[side][k] += (d[k] - armDir[side][k]) * 0.5f
            }
            norm3(armDir[side])
            armSeen[side] = System.currentTimeMillis()
        }
    }

    private fun norm3(a: FloatArray) {
        val l = Math.sqrt((a[0] * a[0] + a[1] * a[1] + a[2] * a[2]).toDouble()).toFloat()
        if (l > 1e-5f) { a[0] /= l; a[1] /= l; a[2] /= l }
    }
}
