package com.joyconxr.vision

import kotlin.math.hypot

/**
 * Gestos a partir dos 21 pontos do MediaPipe (só 2D, então tudo é medido em proporção ao tamanho da mão):
 *  - PAZ (indicador e médio abertos em V, anelar e mínimo fechados) segurado ~0,45 s: dispara [update] = true (liga/desliga o modo mãos);
 *  - 👆 (só o indicador aberto e apontando para cima) segurado ~0,5 s: [pointUpL]/[pointUpR] ficam ligados até soltar (com 1,2 s de tolerância);
 *  - PINÇA (polegar encostando no indicador), com histerese: [pinchL]/[pinchR].
 */
class HandGestures {
    @Volatile var pinchL = false; private set
    @Volatile var pinchR = false; private set
    @Volatile var pointUpL = false; private set
    @Volatile var pointUpR = false; private set

    private class Side {
        var pinch = false
        var upSince = 0L
        var upLast = 0L
        var up = false
    }
    private val l = Side()
    private val r = Side()
    private var peaceSince = 0L
    private var peaceArmed = true
    private var lastPeaceFire = 0L
    private var notPeaceSince = 0L

    private class Feat(val peace: Boolean, val pointUp: Boolean, val pinchDist: Float)

    private fun feat(lm: FloatArray, aspect: Float): Feat {
        fun x(i: Int) = lm[i * 2] * aspect
        fun y(i: Int) = lm[i * 2 + 1]
        fun d(a: Int, b: Int) = hypot((x(a) - x(b)).toDouble(), (y(a) - y(b)).toDouble()).toFloat()
        val scale = d(0, 9).coerceAtLeast(1e-4f)
        fun ext(tip: Int, pip: Int) = d(tip, 0) > d(pip, 0) * 1.15f
        val idx = ext(8, 6); val mid = ext(12, 10); val rng = ext(16, 14); val pnk = ext(20, 18)
        val peace = idx && mid && !rng && !pnk && d(8, 12) > 0.30f * scale
        val vertical = (y(5) - y(8)) > 0.70f * d(5, 8)       // ponta acima da base do dedo
        val up = idx && !mid && !rng && !pnk && vertical
        return Feat(peace, up, d(4, 8) / scale)
    }

    /** Devolve true uma vez quando o sinal de paz foi confirmado. */
    fun update(lmL: FloatArray?, lmR: FloatArray?, nowMs: Long, aspect: Float = 4f / 3f): Boolean {
        val fl = lmL?.let { feat(it, aspect) }
        val fr = lmR?.let { feat(it, aspect) }
        side(l, fl, nowMs); side(r, fr, nowMs)
        pinchL = l.pinch; pinchR = r.pinch
        pointUpL = l.up; pointUpR = r.up

        val peaceNow = fl?.peace == true || fr?.peace == true
        var fire = false
        if (peaceNow) {
            if (peaceSince == 0L) peaceSince = nowMs
            if (peaceArmed && nowMs - peaceSince >= 450L && nowMs - lastPeaceFire > 1500L) {
                fire = true; peaceArmed = false; lastPeaceFire = nowMs
            }
            notPeaceSince = 0L
        } else {
            peaceSince = 0L
            if (notPeaceSince == 0L) notPeaceSince = nowMs
            if (nowMs - notPeaceSince > 600L) peaceArmed = true     // precisa desfazer o gesto antes de poder repetir
        }
        return fire
    }

    private fun side(s: Side, f: Feat?, now: Long) {
        if (f == null) { s.pinch = false; s.upSince = 0L; if (now - s.upLast > 1200L) s.up = false; return }
        s.pinch = if (s.pinch) f.pinchDist < 0.42f else f.pinchDist < 0.27f
        if (f.pointUp) {
            if (s.upSince == 0L) s.upSince = now
            s.upLast = now
            if (now - s.upSince >= 500L) s.up = true
        } else {
            s.upSince = 0L
            if (now - s.upLast > 1200L) s.up = false
        }
    }

    fun reset() {
        for (s in arrayOf(l, r)) { s.pinch = false; s.up = false; s.upSince = 0L }
        pinchL = false; pinchR = false; pointUpL = false; pointUpR = false
        peaceSince = 0L; peaceArmed = false; lastPeaceFire = System.currentTimeMillis()
    }
}
