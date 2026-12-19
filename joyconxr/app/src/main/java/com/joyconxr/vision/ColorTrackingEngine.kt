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
        /** Cria uma faixa em torno de uma cor amostrada (toque na prévia da câmera). */
        fun around(h: Int, s: Int, v: Int, hTol: Int = 12, sTol: Int = 70, vTol: Int = 80): HsvRange {
            val lo = (h - hTol + 180) % 180
            val hi = (h + hTol) % 180
            return HsvRange(
                lo, hi,
                (s - sTol).coerceAtLeast(40), (s + sTol).coerceAtMost(255),
                (v - vTol).coerceAtLeast(40), (v + vTol).coerceAtMost(255)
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
    val physicalDiameterM: Float? = null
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
    private val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))

    /** Máscara da última chamada (para depuração visual). Não liberar. */
    val lastMask: Mat get() = mask

    fun process(frameRgba: Mat): TrackedBlob? {
        val scale = workWidth.toDouble() / frameRgba.cols()
        val h = (frameRgba.rows() * scale).toInt().coerceAtLeast(1)
        Imgproc.resize(frameRgba, small, Size(workWidth.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
        Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)
        Imgproc.cvtColor(small, hsv, Imgproc.COLOR_RGB2HSV)  // RGBA também é aceito pelo OpenCV aqui

        applyRange(range)
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)

        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        val maskCopy = mask.clone()
        Imgproc.findContours(maskCopy, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        maskCopy.release()
        hierarchy.release()

        var best: MatOfPoint? = null
        var bestArea = 0.0
        for (c in contours) {
            val a = Imgproc.contourArea(c)
            if (a > bestArea) { bestArea = a; best = c }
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
        small.release(); hsv.release(); mask.release(); mask2.release(); kernel.release()
    }
}
