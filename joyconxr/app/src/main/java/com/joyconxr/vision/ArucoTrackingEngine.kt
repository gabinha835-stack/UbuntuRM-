package com.joyconxr.vision

import com.joyconxr.core.Quaternion
import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.ArucoDetector
import org.opencv.objdetect.DetectorParameters
import org.opencv.objdetect.Objdetect
import org.opencv.objdetect.RefineParameters
import kotlin.math.sqrt

/**
 * Rastreio por marcador ArUco (DICT_4X4_50): id 0 = Joy-Con esquerdo, id 1 = direito.
 * Dá posição E orientação com só a câmera (solvePnP). Os marcadores são gerados por
 * tools/markers/make_markers.py e ficam em assets/markers/.
 *
 * O resultado vem como [TrackedBlob] (para entrar na mesma fusão de posição) com
 * [TrackedBlob.rotation]: matriz 3x3 linha-principal marcador -> câmera
 * (câmera: X direita, Y baixo, Z à frente; marcador: X direita, Y para o topo, Z para fora).
 */
class ArucoTrackingEngine(sideM: Float = SIDE_M) : AutoCloseable {

    /** Lado do quadrado preto impresso/desenhado, em metros. Pode mudar em execução. */
    @Volatile var sideM: Float = sideM
        set(v) { field = v; rebuildObj() }

    private val detector: ArucoDetector
    private val gray = Mat()
    private val camMat = Mat(3, 3, CvType.CV_64F)
    private val dist = MatOfDouble(0.0, 0.0, 0.0, 0.0)
    private var obj: MatOfPoint3f = MatOfPoint3f()
    private val rvec = Mat()
    private val tvec = Mat()
    private val rot = Mat()

    init {
        val params = DetectorParameters()
        params.set_cornerRefinementMethod(1)   // CORNER_REFINE_SUBPIX
        detector = ArucoDetector(Objdetect.getPredefinedDictionary(Objdetect.DICT_4X4_50), params, RefineParameters())
        rebuildObj()
    }

    private fun rebuildObj() {
        val h = sideM / 2.0
        // ordem dos cantos do ArUco: topo-esq, topo-dir, base-dir, base-esq
        obj = MatOfPoint3f(Point3(-h, h, 0.0), Point3(h, h, 0.0), Point3(h, -h, 0.0), Point3(-h, -h, 0.0))
    }

    /** Pair(esquerdo, direito). [focalPx]: focal da câmera em pixels (do campo de visão). */
    fun process(frameRgba: Mat, focalPx: Float): Pair<TrackedBlob?, TrackedBlob?> {
        if (frameRgba.empty()) return Pair(null, null)
        Imgproc.cvtColor(frameRgba, gray, Imgproc.COLOR_RGBA2GRAY)
        val corners = ArrayList<Mat>()
        val ids = Mat()
        try {
            detector.detectMarkers(gray, corners, ids)
            if (ids.empty()) return Pair(null, null)

            val w = gray.cols().toDouble(); val hgt = gray.rows().toDouble()
            camMat.put(0, 0, focalPx.toDouble(), 0.0, w / 2.0, 0.0, focalPx.toDouble(), hgt / 2.0, 0.0, 0.0, 1.0)

            var left: TrackedBlob? = null
            var right: TrackedBlob? = null
            for (i in 0 until ids.rows()) {
                val id = ids.get(i, 0)[0].toInt()
                if (id != 0 && id != 1) continue
                val f = FloatArray(8)
                corners[i].get(0, 0, f)
                val img = MatOfPoint2f(
                    Point(f[0].toDouble(), f[1].toDouble()), Point(f[2].toDouble(), f[3].toDouble()),
                    Point(f[4].toDouble(), f[5].toDouble()), Point(f[6].toDouble(), f[7].toDouble())
                )
                val ok = Calib3d.solvePnP(obj, img, camMat, dist, rvec, tvec, false, Calib3d.SOLVEPNP_IPPE_SQUARE)
                img.release()
                if (!ok) continue
                val t = DoubleArray(3); tvec.get(0, 0, t)
                if (t[2] <= 0.05) continue
                Calib3d.Rodrigues(rvec, rot)
                val r = DoubleArray(9); rot.get(0, 0, r)

                val u = focalPx * t[0] / t[2] + w / 2.0
                val v = focalPx * t[1] / t[2] + hgt / 2.0
                val blob = TrackedBlob(
                    xNorm = (u / w).toFloat().coerceIn(0f, 1f),
                    yNorm = (v / hgt).toFloat().coerceIn(0f, 1f),
                    // raio coerente com D/2 = lado/2 para a profundidade da fusão
                    radiusPx = (focalPx * (sideM / 2f) / t[2]).toFloat(),
                    confidence = 1f,
                    physicalDiameterM = sideM,
                    rotation = FloatArray(9) { r[it].toFloat() }
                )
                if (id == 0) left = blob else right = blob
            }
            return Pair(left, right)
        } finally {
            ids.release()
            corners.forEach { it.release() }
        }
    }

    override fun close() {
        gray.release(); camMat.release(); rvec.release(); tvec.release(); rot.release(); obj.release()
    }

    companion object {
        /** Lado do quadrado preto impresso, em metros (a folha gerada usa 50 mm). */
        const val SIDE_M = 0.05f

        private val QM = Quaternion(0.70710677f, -0.70710677f, 0f, 0f)

        /**
         * Orientação do marcador -> quaternion no referencial do IMU/mundo usado pelo renderer.
         * [m]: 3x3 linha-principal marcador->câmera. [head]: matriz 4x4 coluna-principal cabeça->mundo (GL).
         * Marcador colado com o topo para a frente do controle e Z para fora dos botões
         * equivale ao corpo do Joy-Con (X direita, Y frente, Z cima).
         */
        fun toWorldImuQuat(m: FloatArray, head: FloatArray): Quaternion {
            // câmera (X dir, Y baixo, Z frente) -> cabeça GL (X dir, Y cima, -Z frente): diag(1,-1,-1)
            val h = FloatArray(9)
            for (c in 0..2) { h[c] = m[c]; h[3 + c] = -m[3 + c]; h[6 + c] = -m[6 + c] }
            // mundo = head3x3 * h   (head é coluna-principal)
            val hr = FloatArray(9)
            for (r in 0..2) for (c in 0..2) {
                hr[r * 3 + c] = head[r] * h[c] + head[4 + r] * h[3 + c] + head[8 + r] * h[6 + c]
            }
            val qGl = fromMatrix(hr)
            // renderer: q_gl = QM * q_imu * QM^-1  ->  q_imu = QM^-1 * q_gl * QM
            return QM.conjugate() * qGl * QM
        }

        private fun fromMatrix(m: FloatArray): Quaternion {
            val tr = m[0] + m[4] + m[8]
            val q = if (tr > 0f) {
                val s = sqrt(tr + 1f) * 2f
                Quaternion(0.25f * s, (m[7] - m[5]) / s, (m[2] - m[6]) / s, (m[3] - m[1]) / s)
            } else if (m[0] > m[4] && m[0] > m[8]) {
                val s = sqrt(1f + m[0] - m[4] - m[8]) * 2f
                Quaternion((m[7] - m[5]) / s, 0.25f * s, (m[1] + m[3]) / s, (m[2] + m[6]) / s)
            } else if (m[4] > m[8]) {
                val s = sqrt(1f + m[4] - m[0] - m[8]) * 2f
                Quaternion((m[2] - m[6]) / s, (m[1] + m[3]) / s, 0.25f * s, (m[5] + m[7]) / s)
            } else {
                val s = sqrt(1f + m[8] - m[0] - m[4]) * 2f
                Quaternion((m[3] - m[1]) / s, (m[2] + m[6]) / s, (m[5] + m[7]) / s, 0.25f * s)
            }
            return q.normalized()
        }
    }
}
