package com.joyconxr.vision

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import org.opencv.android.Utils
import org.opencv.core.Mat
import kotlin.math.hypot

/**
 * Rastreamento de até duas mãos com MediaPipe Tasks.
 * Retorna blobs compatíveis com o pipeline de fusão do JoyConXR.
 * A cor continua tendo prioridade; a mão é usada como fallback.
 */
class HandTrackingEngine(context: Context) : AutoCloseable {
    private val landmarker: HandLandmarker
    private var bitmap: Bitmap? = null
    private var lastTimestampMs = 0L

    init {
        val base = BaseOptions.builder()
            .setModelAssetPath("hand_landmarker.task")
            .build()
        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(base)
            .setRunningMode(RunningMode.VIDEO)
            .setNumHands(2)
            .setMinHandDetectionConfidence(0.55f)
            .setMinHandPresenceConfidence(0.55f)
            .setMinTrackingConfidence(0.55f)
            .build()
        landmarker = HandLandmarker.createFromOptions(context, options)
    }

    /** Pair(left, right), em coordenadas normalizadas da câmera. */
    fun process(frameRgba: Mat): Pair<TrackedBlob?, TrackedBlob?> {
        if (frameRgba.empty()) return Pair(null, null)
        var bmp = bitmap
        if (bmp == null || bmp.width != frameRgba.cols() || bmp.height != frameRgba.rows()) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(frameRgba.cols(), frameRgba.rows(), Bitmap.Config.ARGB_8888)
            bitmap = bmp
        }
        Utils.matToBitmap(frameRgba, bmp)

        val image = BitmapImageBuilder(bmp).build()
        val now = SystemClock.uptimeMillis().coerceAtLeast(lastTimestampMs + 1)
        lastTimestampMs = now
        val result = try {
            landmarker.detectForVideo(image, now)
        } finally {
            image.close()
        }
        return convert(result, frameRgba.cols(), frameRgba.rows())
    }

    private fun convert(
        result: HandLandmarkerResult,
        width: Int,
        height: Int
    ): Pair<TrackedBlob?, TrackedBlob?> {
        var left: TrackedBlob? = null
        var right: TrackedBlob? = null
        val all = result.landmarks()
        val labels = result.handedness()

        for (i in all.indices) {
            val points = all[i]
            if (points.size < 18) continue

            // Centro da palma: média do pulso e das articulações MCP.
            val palmIndices = intArrayOf(0, 5, 9, 13, 17)
            val cx = palmIndices.map { points[it].x() }.average().toFloat()
            val cy = palmIndices.map { points[it].y() }.average().toFloat()

            // Largura da palma (MCP do indicador ao MCP do mínimo).
            val dx = (points[5].x() - points[17].x()) * width
            val dy = (points[5].y() - points[17].y()) * height
            val radius = (hypot(dx.toDouble(), dy.toDouble()) * 0.5).toFloat()
            if (radius < 5f) continue

            val label = labels.getOrNull(i)?.firstOrNull()?.categoryName().orEmpty()
            val isLeft = when {
                label.equals("Left", ignoreCase = true) -> true
                label.equals("Right", ignoreCase = true) -> false
                else -> cx < 0.5f
            }
            val blob = TrackedBlob(
                xNorm = cx.coerceIn(0f, 1f),
                yNorm = cy.coerceIn(0f, 1f),
                radiusPx = radius,
                confidence = 0.82f,
                physicalDiameterM = PALM_WIDTH_METERS
            )
            if (isLeft) left = blob else right = blob
        }
        return Pair(left, right)
    }

    override fun close() {
        landmarker.close()
        bitmap?.recycle()
        bitmap = null
    }

    companion object {
        // Largura média aproximada da palma; a distância é apenas estimativa visual.
        private const val PALM_WIDTH_METERS = 0.085f
    }
}
