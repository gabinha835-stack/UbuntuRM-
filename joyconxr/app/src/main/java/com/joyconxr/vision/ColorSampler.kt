package com.joyconxr.vision

import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Amostra a cor (HSV OpenCV) de um quadrado no centro do frame RGBA. */
object ColorSampler {
    data class Hsv(val h: Int, val s: Int, val v: Int)

    fun sampleCenter(frameRgba: Mat, half: Int = 10): Hsv? {
        val cx = frameRgba.cols() / 2
        val cy = frameRgba.rows() / 2
        if (cx < half || cy < half) return null
        val patch = Mat(frameRgba, Rect(cx - half, cy - half, half * 2 + 1, half * 2 + 1))
        val hsv = Mat()
        try {
            Imgproc.cvtColor(patch, hsv, Imgproc.COLOR_RGB2HSV)
            val n = hsv.rows() * hsv.cols()
            val data = ByteArray(n * 3)
            hsv.get(0, 0, data)

            // Média circular do matiz (o vermelho cruza H=0/179)
            var sx = 0.0; var sy = 0.0; var ss = 0.0; var sv = 0.0
            for (i in 0 until n) {
                val h = (data[i * 3].toInt() and 0xFF) * 2.0 * Math.PI / 180.0 // 0..2π
                sx += cos(h); sy += sin(h)
                ss += data[i * 3 + 1].toInt() and 0xFF
                sv += data[i * 3 + 2].toInt() and 0xFF
            }
            var ang = atan2(sy, sx)
            if (ang < 0) ang += 2 * Math.PI
            val h = ((ang * 180.0 / Math.PI) / 2.0).toInt().coerceIn(0, 179)
            return Hsv(h, (ss / n).toInt(), (sv / n).toInt())
        } finally {
            hsv.release()
        }
    }
}
