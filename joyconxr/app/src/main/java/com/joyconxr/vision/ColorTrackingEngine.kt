package com.joyconxr.vision

import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** Faixa HSV do OpenCV: H 0..179, S/V 0..255. Se hMin > hMax, a faixa cruza o vermelho. */
data class HsvRange(
    val hMin: Int, val hMax: Int,
    val sMin: Int, val sMax: Int,
    val vMin: Int, val vMax: Int
) {
    companion object {
        /**
         * Cria uma faixa em torno de uma cor amostrada (toque na prévia da câmera).
         * Os pisos de saturação e brilho acompanham a amostra (metade dela): cor neon exige
         * saturação alta (parede, pele e sombra ficam de fora), cor pastel aceita saturação baixa.
         */
        fun around(h: Int, s: Int, v: Int, hTol: Int = 8, sTol: Int = 60, vTol: Int = 70): HsvRange {
            val tol = if (s < 150) hTol + 3 else hTol   // matiz é mais ruidoso em cor pouco saturada
            val lo = (h - tol + 180) % 180
            val hi = (h + tol) % 180
            return HsvRange(
                lo, hi,
                (s / 2).coerceAtLeast(30), 255,
                (v / 2).coerceAtLeast(40), 255
            )
        }
    }
}

/** Resultado em coordenadas normalizadas da imagem (0..1), origem no canto superior esquerdo. */
data class TrackedBlob(
    val xNorm: Float,
    val yNorm: Float,
    val radiusPx: Float,
    /** 0..1: circularidade × preenchimento. Baixo = provavelmente não é o marcador. */
    val confidence: Float,
    /** Diâmetro físico estimado da referência rastreada, em metros. */
    val physicalDiameterM: Float? = null,
    /** Marcador ArUco: matriz 3x3 linha-principal marcador -> câmera. Null para cor e mão. */
    val rotation: FloatArray? = null
)

/**
 * Rastreamento por cor com OpenCV. Cada instância serve a um controle; use duas.
 * Não é thread-safe: chame sempre da mesma thread de análise do CameraX.
 *
 * O frame deve chegar já em RGBA ou RGB (converta o YUV do CameraX antes).
 * Processa em resolução reduzida (largura máxima [workWidth]) para caber no Moto G20.
 */
class ColorTrackingEngine(
    @Volatile var range: HsvRange,
    private val workWidth: Int = 320,
    private val minRadiusPx: Float = 4f
) {
    private val small = Mat()
    private val hsv = Mat()
    private val mask = Mat()
    private val mask2 = Mat()
    private val bg = Mat()
    @Volatile private var learnBg = false
    @Volatile var hasBackground = false
        private set
    private var lastX = -1f
    private var lastY = -1f
    private var seen = 0
    private var missed = 0
    private val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))

    /** Máscara da última chamada (para depuração visual). Não liberar. */
    val lastMask: Mat get() = mask

    /**
     * Memoriza como "ambiente" tudo que hoje casa com a faixa de cor. Chame com o
     * controle fora da imagem; esses pontos passam a ser ignorados.
     */
    fun learnBackground() { learnBg = true }
    fun clearBackground() { learnBg = false; hasBackground = false; bg.release() }

    fun process(frameRgba: Mat): TrackedBlob? {
        val b = processInner(frameRgba)
        if (b == null) {
            seen = 0
            if (++missed > 8) { lastX = -1f; lastY = -1f }
            return null
        }
        // exige 2 quadros seguidos perto um do outro antes de aceitar (corta lampejos)
        val near = lastX >= 0f && Math.hypot((b.xNorm - lastX).toDouble(), (b.yNorm - lastY).toDouble()) < 0.25
        lastX = b.xNorm; lastY = b.yNorm
        seen = if (near || seen == 0) seen + 1 else 1
        missed = 0
        return if (seen >= 2) b else null
    }

    private fun processInner(frameRgba: Mat): TrackedBlob? {
        val scale = workWidth.toDouble() / frameRgba.cols()
        val h = (frameRgba.rows() * scale).toInt().coerceAtLeast(1)
        Imgproc.resize(frameRgba, small, Size(workWidth.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
        Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)
        Imgproc.cvtColor(small, hsv, Imgproc.COLOR_RGB2HSV)  // RGBA também é aceito pelo OpenCV aqui

        applyRange(range)
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)

        if (learnBg) {
            learnBg = false
            bg.release()
            Imgproc.dilate(mask, bg, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(13.0, 13.0)))
            hasBackground = true
        }
        if (hasBackground && !bg.empty() && bg.size() == mask.size()) {
            val inv = Mat()
            Core.bitwise_not(bg, inv)
            Core.bitwise_and(mask, inv, mask)
            inv.release()
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)
        }

        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        val maskCopy = mask.clone()
        Imgproc.findContours(maskCopy, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        maskCopy.release()
        hierarchy.release()

        // escolhe o contorno mais "sólido" e grande; descarta manchas esparsas,
        // minúsculas ou que ocupam boa parte da imagem (parede, céu, roupa)
        val frameArea = small.cols().toDouble() * small.rows()
        var best: MatOfPoint? = null
        var bestArea = 0.0
        var bestScore = 0.0
        for (c in contours) {
            val a = Imgproc.contourArea(c)
            if (a < 12.0 || a > frameArea * 0.30) continue
            val hull = org.opencv.core.MatOfInt()
            Imgproc.convexHull(c, hull)
            val pts = c.toArray()
            val hp = Array(hull.rows()) { pts[hull.get(it, 0)[0].toInt()] }
            val hullMat = MatOfPoint(*hp)
            val hullArea = Imgproc.contourArea(hullMat)
            hull.release(); hullMat.release()
            val solidity = if (hullArea > 0) a / hullArea else 0.0
            if (solidity < 0.70) continue
            var score = a * solidity * solidity
            if (lastX >= 0f) {
                val m = Imgproc.moments(c)
                if (m.m00 > 0) {
                    val d = Math.hypot(m.m10 / m.m00 / small.cols() - lastX, m.m01 / m.m00 / small.rows() - lastY)
                    if (d < 0.2) score *= 1.5  // prefere o que já estava sendo seguido
                }
            }
            if (score > bestScore) { bestScore = score; bestArea = a; best = c }
        }
        if (best == null) { contours.forEach { it.release() }; return null }

        val c2f = MatOfPoint2f(*best.toArray())
        val center = Point()
        val radius = FloatArray(1)
        Imgproc.minEnclosingCircle(c2f, center, radius)
        val perimeter = Imgproc.arcLength(c2f, true)
        c2f.release()
        contours.forEach { it.release() }

        // Raio no frame original (não no reduzido), usado para a profundidade.
        val radiusFull = radius[0] / scale.toFloat()
        if (radiusFull < minRadiusPx) return null

        val circularity = if (perimeter > 0) (4.0 * Math.PI * bestArea / (perimeter * perimeter)).toFloat() else 0f
        val fill = (bestArea / (Math.PI * radius[0] * radius[0])).toFloat()
        val conf = (circularity.coerceIn(0f, 1f) * 0.5f + fill.coerceIn(0f, 1f) * 0.5f)

        return TrackedBlob(
            xNorm = (center.x / small.cols()).toFloat(),
            yNorm = (center.y / small.rows()).toFloat(),
            radiusPx = radiusFull,
            confidence = conf
        )
    }

    private fun applyRange(r: HsvRange) {
        if (r.hMin <= r.hMax) {
            Core.inRange(hsv, Scalar(r.hMin.toDouble(), r.sMin.toDouble(), r.vMin.toDouble()),
                Scalar(r.hMax.toDouble(), r.sMax.toDouble(), r.vMax.toDouble()), mask)
        } else {
            // faixa que cruza H=0 (vermelho): duas máscaras unidas
            Core.inRange(hsv, Scalar(r.hMin.toDouble(), r.sMin.toDouble(), r.vMin.toDouble()),
                Scalar(179.0, r.sMax.toDouble(), r.vMax.toDouble()), mask)
            Core.inRange(hsv, Scalar(0.0, r.sMin.toDouble(), r.vMin.toDouble()),
                Scalar(r.hMax.toDouble(), r.sMax.toDouble(), r.vMax.toDouble()), mask2)
            Core.bitwise_or(mask, mask2, mask)
        }
    }

    fun release() {
        small.release(); bg.release(); hsv.release(); mask.release(); mask2.release(); kernel.release()
    }
}
