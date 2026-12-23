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
    private var hipsInit = false
    /** Giro da cabeça visto pela câmera (graus, mesma convenção dos quadris) e se está fresco. */
    @Volatile var earYawDeg = 0f
        private set
    private var earInit = false
    @Volatile private var earSeenMs = 0L
    fun earYawValid() = System.currentTimeMillis() - earSeenMs < 300
    /** Chegou corpo nos últimos [ms]? (usado para segurar o modo braços durante pequenas perdas) */
    fun recent(ms: Long) = lastMs != 0L && System.currentTimeMillis() - lastMs < ms
    private var armLastMs = longArrayOf(0L, 0L)
    private val glitch = intArrayOf(0, 0)
    // ---- braços (referencial câmera/avatar: X direita da pessoa, Y cima, frente -Z), relativos ao meio das orelhas
    /** Posição do pulso (x,y,z) e direção da mão/antebraço (x,y,z) de [esquerda, direita] da PESSOA. */
    val wristPos = arrayOf(FloatArray(3), FloatArray(3))
    val armDir = arrayOf(floatArrayOf(0f, 0f, -1f), floatArrayOf(0f, 0f, -1f))
    @Volatile var armSeen = longArrayOf(0L, 0L)
    private val armInit = booleanArrayOf(false, false)
    /** Suavização do receptor (filtro One Euro nos 33 pontos): 0 desligado, 1 leve, 2 médio, 3 forte. */
    @Volatile var smoothLevel = 2
    private val sx = FloatArray(BodyFrame.N * 3)
    private val sdx = FloatArray(BodyFrame.N * 3)
    private var sInit = false
    private var sLastT = 0L

    private fun alphaFor(cutoff: Float, dt: Float): Float { val tau = 1f / (2f * Math.PI.toFloat() * cutoff); return 1f / (1f + tau / dt) }

    /**
     * One Euro: parado, corta forte (some a tremedeira); em movimento rápido, abre (sem atraso).
     * Roda no quadro recebido, antes de calcular braços e pernas, então tudo que sai daqui fica mais firme.
     */
    private fun smooth(f: BodyFrame) {
        val lv = smoothLevel
        if (lv <= 0) { sInit = false; return }
        val (minC, beta) = when (lv) { 1 -> 3.0f to 15f; 2 -> 1.5f to 8f; else -> 0.8f to 4f }
        val t = if (f.timeMs > 0L) f.timeMs else System.currentTimeMillis()
        val dt = ((t - sLastT).coerceIn(5L, 200L)) / 1000f
        if (!sInit || t < sLastT - 2000) {
            System.arraycopy(f.p, 0, sx, 0, sx.size); java.util.Arrays.fill(sdx, 0f); sInit = true; sLastT = t; return
        }
        sLastT = t
        val ad = alphaFor(1.0f, dt)
        for (i in sx.indices) {
            // pontos pouco visíveis seguem mais devagar para não "arrastar" lixo
            val d = (f.p[i] - sx[i]) / dt
            sdx[i] += (d - sdx[i]) * ad
            val cutoff = minC + beta * Math.abs(sdx[i])
            sx[i] += (f.p[i] - sx[i]) * alphaFor(cutoff, dt)
            f.p[i] = sx[i]
        }
    }

    private var count = 0
    private var t0 = 0L

    fun active() = System.currentTimeMillis() - lastMs < 700

    fun update(f: BodyFrame) {
        smooth(f)
        val p = f.p
        // giro dos quadris: vetor quadril esquerdo -> direito da pessoa (+X quando de frente)
        if (f.vis[BodyFrame.L_HIP] >= 0.5f && f.vis[BodyFrame.R_HIP] >= 0.5f) {
            val vx = p[BodyFrame.R_HIP * 3] - p[BodyFrame.L_HIP * 3]
            val vz = p[BodyFrame.R_HIP * 3 + 2] - p[BodyFrame.L_HIP * 3 + 2]
            if (vx * vx + vz * vz > 0.0025f) {   // quadris de lado: o giro é indefinido, mantém o último
                val raw = Math.toDegrees(Math.atan2(-vz.toDouble(), vx.toDouble())).toFloat()
                hipsYawDeg = if (hipsInit) wrapDeg(hipsYawDeg + wrapDeg(raw - hipsYawDeg) * 0.35f) else raw
                hipsInit = true
            }
        }
        // giro da cabeça pelas orelhas (só quando as duas aparecem bem; o visor pode escondê-las)
        if (f.vis[7] >= 0.6f && f.vis[8] >= 0.6f) {
            val ex = p[8 * 3] - p[7 * 3]; val ez = p[8 * 3 + 2] - p[7 * 3 + 2]
            if (ex * ex + ez * ez > 0.0016f) {
                val raw = Math.toDegrees(Math.atan2(-ez.toDouble(), ex.toDouble())).toFloat()
                earYawDeg = if (earInit) wrapDeg(earYawDeg + wrapDeg(raw - earYawDeg) * 0.3f) else raw
                earInit = true; earSeenMs = System.currentTimeMillis()
            }
        }
        val th = Math.toRadians(hipsYawDeg.toDouble())
        val c = Math.cos(th).toFloat(); val s = Math.sin(th).toFloat()
        fun seg(a: Int, b: Int, out: Int) {
            if (f.vis[a] < 0.35f || f.vis[b] < 0.35f) return
            var dx = p[b * 3] - p[a * 3]; val dy = p[b * 3 + 1] - p[a * 3 + 1]; var dz = p[b * 3 + 2] - p[a * 3 + 2]
            val rx = dx * c - dz * s; val rz = dx * s + dz * c      // Ry(-th)
            dx = rx; dz = rz
            val l = Math.sqrt((dx * dx + dy * dy + dz * dz).toDouble()).toFloat()
            if (l < 0.05f) return
            val k = if (smoothLevel > 0) 0.85f else 0.5f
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
    fun armValid(side: Int) = System.currentTimeMillis() - armSeen[side] < 800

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
            // braço esticado para a câmera: pulso/cotovelo ficam escondidos e a visibilidade cai; aceita bem menos confiança
            // (antes 0.45/0.4 descartava justamente o golpe com o braço à frente)
            if (f.vis[wr] < 0.2f || f.vis[sh] < 0.2f) continue
            val elbowOk = f.vis[el] >= 0.2f
            val e = FloatArray(3); val u1 = FloatArray(3); val u2 = FloatArray(3)
            for (k in 0..2) { e[k] = p[wr * 3 + k] - ref[k]; u1[k] = p[wr * 3 + k] - p[(if (elbowOk) el else sh) * 3 + k] }
            norm3(u1)
            if (f.vis[ix] >= 0.3f) { for (k in 0..2) u2[k] = p[ix * 3 + k] - p[wr * 3 + k]; norm3(u2) } else for (k in 0..2) u2[k] = u1[k]
            val d = FloatArray(3) { u1[it] * 0.6f + u2[it] * 0.4f }; norm3(d)
            if (!armInit[side]) { for (k in 0..2) { wristPos[side][k] = e[k]; armDir[side][k] = d[k] }; armInit[side] = true }
            else {
                val now = System.currentTimeMillis()
                val dt = ((now - armLastMs[side]).coerceIn(5L, 200L)) / 1000f
                val dx = e[0] - wristPos[side][0]; val dy = e[1] - wristPos[side][1]; val dz = e[2] - wristPos[side][2]
                val dist = Math.sqrt((dx * dx + dy * dy + dz * dz).toDouble()).toFloat()
                // salto absurdo (troca esquerda/direita, detecção errada): ignora até 4 quadros seguidos; se persistir, aceita
                if (dist > 0.5f && glitch[side] < 4 && armValid(side)) { glitch[side]++; continue }
                glitch[side] = 0
                // suavização adaptativa: parado = estável, rápido = sem atraso
                val a = if (smoothLevel > 0) 0.9f else (0.25f + (dist / dt) * 0.35f).coerceIn(0.25f, 0.9f)
                for (k in 0..2) { wristPos[side][k] += (e[k] - wristPos[side][k]) * a; armDir[side][k] += (d[k] - armDir[side][k]) * a }
            }
            armLastMs[side] = System.currentTimeMillis()
            norm3(armDir[side])
            armSeen[side] = System.currentTimeMillis()
        }
    }

    private fun wrapDeg(a: Float): Float { var x = a; while (x > 180f) x -= 360f; while (x < -180f) x += 360f; return x }

    private fun norm3(a: FloatArray) {
        val l = Math.sqrt((a[0] * a[0] + a[1] * a[1] + a[2] * a[2]).toDouble()).toFloat()
        if (l > 1e-5f) { a[0] /= l; a[1] /= l; a[2] /= l }
    }
}
