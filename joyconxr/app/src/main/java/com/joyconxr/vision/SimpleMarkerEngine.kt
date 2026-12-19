package com.joyconxr.vision

import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Marcador SIMPLES, fácil de desenhar à mão: um quadrado de borda grossa com 1 ou 2 bolinhas
 * pretas dentro, na metade de cima.
 *   1 bolinha  = Joy-Con esquerdo
 *   2 bolinhas = Joy-Con direito
 * A metade com as bolinhas é o TOPO (a frente do controle). Não precisa de perfeição:
 * traço torto, espessura irregular e bolinhas de tamanhos diferentes são aceitos.
 *
 * Detecção: binariza (adaptativo, depois Otsu), acha contornos com hierarquia
 * (borda externa -> buraco -> bolinhas), exige um quadrilátero convexo, conta as bolinhas e
 * usa os 4 cantos externos para solvePnP (posição e orientação).
 * Resultado no mesmo formato de [ArucoTrackingEngine] (cantos TL, TR, BR, BL; Z para fora).
 */
class SimpleMarkerEngine(@Volatile var sideM: Float = 0.05f) : AutoCloseable {

    private val gray = Mat()
    private val blur = Mat()
    private val bin = Mat()
    private val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
    private val camMat = Mat(3, 3, CvType.CV_64F)
    private val dist = MatOfDouble(0.0, 0.0, 0.0, 0.0)
    private val rvec = Mat()
    private val tvec = Mat()
    private val rot = Mat()

    private class Cand(val id: Int, val area: Double, val corners: Array<Point>)

    fun process(frameRgba: Mat, focalPx: Float): Pair<TrackedBlob?, TrackedBlob?> {
        if (frameRgba.empty()) return Pair(null, null)
        Imgproc.cvtColor(frameRgba, gray, Imgproc.COLOR_RGBA2GRAY)
        Imgproc.GaussianBlur(gray, blur, Size(5.0, 5.0), 0.0)

        var cands: List<Cand> = emptyList()
        for (pass in 0..1) {
            if (pass == 0) {
                var block = (minOf(gray.cols(), gray.rows()) / 8) or 1
                if (block < 31) block = 31
                Imgproc.adaptiveThreshold(blur, bin, 255.0, Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                    Imgproc.THRESH_BINARY_INV, block, 14.0)
            } else {
                Imgproc.threshold(blur, bin, 0.0, 255.0, Imgproc.THRESH_BINARY_INV or Imgproc.THRESH_OTSU)
            }
            Imgproc.morphologyEx(bin, bin, Imgproc.MORPH_CLOSE, kernel)   // fecha as falhas do lápis
            cands = find()
            if (cands.isNotEmpty()) break
        }
        if (cands.isEmpty()) return Pair(null, null)

        val w = gray.cols().toDouble(); val h = gray.rows().toDouble()
        camMat.put(0, 0, focalPx.toDouble(), 0.0, w / 2.0, 0.0, focalPx.toDouble(), h / 2.0, 0.0, 0.0, 1.0)
        var left: TrackedBlob? = null
        var right: TrackedBlob? = null
        for (id in 1..2) {
            val c = cands.filter { it.id == id }.maxByOrNull { it.area } ?: continue
            val blob = pose(c.corners, focalPx, w, h) ?: continue
            if (id == 1) left = blob else right = blob
        }
        return Pair(left, right)
    }

    private fun find(): List<Cand> {
        val contours = ArrayList<MatOfPoint>()
        val hier = Mat()
        Imgproc.findContours(bin, contours, hier, Imgproc.RETR_TREE, Imgproc.CHAIN_APPROX_SIMPLE)
        val out = ArrayList<Cand>()
        try {
            if (hier.empty()) return out
            val n = contours.size
            val areas = DoubleArray(n) { Imgproc.contourArea(contours[it]) }
            val hv = Array(n) { hier.get(0, it) }   // [next, prev, firstChild, parent]
            for (i in 0 until n) {
                val area = areas[i]
                if (area < 500.0) continue
                val child = hv[i][2].toInt()
                if (child < 0) continue
                // o primeiro filho pode não ser o buraco certo: escolhe o maior filho direto
                var hole = child
                var j = child
                while (j >= 0) { if (areas[j] > areas[hole]) hole = j; j = hv[j][0].toInt() }
                val ratio = areas[hole] / area
                if (ratio < 0.25 || ratio > 0.85) continue

                val c2f = MatOfPoint2f(*contours[i].toArray())
                val approx = MatOfPoint2f()
                Imgproc.approxPolyDP(c2f, approx, 0.04 * Imgproc.arcLength(c2f, true), true)
                val pts = approx.toArray()
                val convex = pts.size == 4 && Imgproc.isContourConvex(MatOfPoint(*pts))
                c2f.release(); approx.release()
                if (!convex) continue
                // formato aproximadamente quadrado (perspectiva tolerada)
                val sides = DoubleArray(4) { hypot(pts[it].x - pts[(it + 1) % 4].x, pts[it].y - pts[(it + 1) % 4].y) }
                if (sides.max() / sides.min().coerceAtLeast(1.0) > 2.2) continue

                // bolinhas: contornos filhos diretos do buraco, de tamanho razoável
                val dots = ArrayList<Point>()
                var d = hv[hole][2].toInt()
                while (d >= 0) {
                    val a = areas[d]
                    if (a > 0.008 * areas[hole] && a < 0.18 * areas[hole]) {
                        val m = Imgproc.moments(contours[d])
                        if (m.m00 > 0) dots += Point(m.m10 / m.m00, m.m01 / m.m00)
                    }
                    d = hv[d][0].toInt()
                }
                if (dots.size != 1 && dots.size != 2) continue

                val ordered = orient(pts, dots) ?: continue
                out += Cand(dots.size, area, ordered)
            }
        } finally {
            hier.release(); contours.forEach { it.release() }
        }
        return out
    }

    /** Ordena os cantos como TL, TR, BR, BL tendo o TOPO voltado para as bolinhas. */
    private fun orient(p: Array<Point>, dots: List<Point>): Array<Point>? {
        // sentido horário na imagem (y para baixo): soma de shoelace positiva
        var s = 0.0
        for (i in 0 until 4) { val a = p[i]; val b = p[(i + 1) % 4]; s += a.x * b.y - b.x * a.y }
        val q = if (s >= 0) p.copyOf() else p.reversedArray()
        val cx = dots.map { it.x }.average(); val cy = dots.map { it.y }.average()
        var best = -1; var bestD = Double.MAX_VALUE
        for (k in 0 until 4) {
            val a = q[k]; val b = q[(k + 1) % 4]
            val dd = hypot((a.x + b.x) / 2 - cx, (a.y + b.y) / 2 - cy)
            if (dd < bestD) { bestD = dd; best = k }
        }
        if (best < 0) return null
        return Array(4) { q[(best + it) % 4] }
    }

    private fun pose(corners: Array<Point>, focalPx: Float, w: Double, h: Double): TrackedBlob? {
        val hs = sideM / 2.0
        val obj = MatOfPoint3f(Point3(-hs, hs, 0.0), Point3(hs, hs, 0.0), Point3(hs, -hs, 0.0), Point3(-hs, -hs, 0.0))
        val img = MatOfPoint2f(*corners)
        val ok = Calib3d.solvePnP(obj, img, camMat, dist, rvec, tvec, false, Calib3d.SOLVEPNP_IPPE_SQUARE)
        obj.release(); img.release()
        if (!ok) return null
        val t = DoubleArray(3); tvec.get(0, 0, t)
        if (t[2] <= 0.05) return null
        Calib3d.Rodrigues(rvec, rot)
        val r = DoubleArray(9); rot.get(0, 0, r)
        val u = focalPx * t[0] / t[2] + w / 2.0
        val v = focalPx * t[1] / t[2] + h / 2.0
        return TrackedBlob(
            xNorm = (u / w).toFloat().coerceIn(0f, 1f),
            yNorm = (v / h).toFloat().coerceIn(0f, 1f),
            radiusPx = (focalPx * (sideM / 2f) / t[2]).toFloat(),
            confidence = 0.9f,
            physicalDiameterM = sideM,
            rotation = FloatArray(9) { r[it].toFloat() }
        )
    }

    override fun close() {
        gray.release(); blur.release(); bin.release(); camMat.release()
        rvec.release(); tvec.release(); rot.release(); kernel.release()
    }

    @Suppress("unused")
    private fun near(a: Double, b: Double) = abs(a - b) < 1e-6
}
