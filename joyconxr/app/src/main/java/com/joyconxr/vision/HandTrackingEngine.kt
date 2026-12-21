package com.joyconxr.vision

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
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
    private var lastRunMs = 0L
    private var lastResult: Pair<TrackedBlob?, TrackedBlob?> = Pair(null, null)
    private var smL: TrackedBlob? = null
    private var smR: TrackedBlob? = null
    private var missL = 0
    private var missR = 0

    /** Pontos da(s) mão(s) do último quadro: cada mão = 21 pares (x, y) normalizados. Usado pela aura neon. */
    @Volatile var landmarks: List<FloatArray> = emptyList()
        private set
    /** Gestos no mesmo quadro e na mesma ordem dos resultados do MediaPipe. */
        private set
    private var missAny = 0

    /** Pontos (21 pares x,y normalizados) da mão esquerda/direita do USUÁRIO, na mesma decisão usada para os blobs. */
    @Volatile var lmLeft: FloatArray? = null
        private set
    @Volatile var lmRight: FloatArray? = null
        private set
    private var curLmL: FloatArray? = null
    private var curLmR: FloatArray? = null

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
        // limita a ~20 quadros/s: poupa o celular e reaproveita o último resultado
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastRunMs < MIN_INTERVAL_MS) return lastResult
        lastRunMs = nowMs
        var bmp = bitmap
        if (bmp == null || bmp.width != frameRgba.cols() || bmp.height != frameRgba.rows() || bmp.isRecycled) {
            if (bmp != null && !bmp.isRecycled) bmp.recycle()
            bmp = Bitmap.createBitmap(frameRgba.cols(), frameRgba.rows(), Bitmap.Config.ARGB_8888)
            bitmap = bmp
        }

        // Evita Utils.matToBitmap: em alguns aparelhos Android ele falha em
        // AndroidBitmap_lockPixels mesmo com Mat RGBA_8888 válido.
        // Copia RGBA do OpenCV para pixels ARGB via API pública do Bitmap.
        val rgbaBytes = ByteArray(frameRgba.cols() * frameRgba.rows() * 4)
        frameRgba.get(0, 0, rgbaBytes)
        val argbPixels = IntArray(frameRgba.cols() * frameRgba.rows())
        var src = 0
        for (i in argbPixels.indices) {
            val red = rgbaBytes[src++].toInt() and 0xFF
            val green = rgbaBytes[src++].toInt() and 0xFF
            val blue = rgbaBytes[src++].toInt() and 0xFF
            val alpha = rgbaBytes[src++].toInt() and 0xFF
            argbPixels[i] = (alpha shl 24) or (red shl 16) or (green shl 8) or blue
        }
        bmp.setPixels(argbPixels, 0, frameRgba.cols(), 0, 0, frameRgba.cols(), frameRgba.rows())

        val image = BitmapImageBuilder(bmp).build()
        val now = SystemClock.uptimeMillis().coerceAtLeast(lastTimestampMs + 1)
        lastTimestampMs = now
        val result = try {
            landmarker.detectForVideo(image, now)
        } finally {
            image.close()
        }
        val found = result.landmarks().filter { it.size >= 21 }
        if (found.isNotEmpty()) {
            missAny = 0
            landmarks = found.map { pts -> FloatArray(42) { i -> if (i % 2 == 0) pts[i / 2].x() else pts[i / 2].y() } }
        } else if (++missAny > 3) {
            landmarks = emptyList()
        }
        val raw = convert(result, frameRgba.cols(), frameRgba.rows())
        // suaviza o tremor e só solta a mão depois de alguns quadros sem detecção
        missL = if (raw.first == null) missL + 1 else 0
        missR = if (raw.second == null) missR + 1 else 0
        smL = smooth(smL, raw.first, missL)
        smR = smooth(smR, raw.second, missR)
        lmLeft = if (curLmL != null) curLmL else if (missL <= 3) lmLeft else null
        lmRight = if (curLmR != null) curLmR else if (missR <= 3) lmRight else null
        lastResult = Pair(smL, smR)
        return lastResult
    }

    private fun smooth(prev: TrackedBlob?, cur: TrackedBlob?, miss: Int): TrackedBlob? {
        if (cur == null) return if (miss <= 3) prev else null
        if (prev == null) return cur
        val a = 0.55f
        return cur.copy(
            xNorm = prev.xNorm + (cur.xNorm - prev.xNorm) * a,
            yNorm = prev.yNorm + (cur.yNorm - prev.yNorm) * a,
            radiusPx = prev.radiusPx + (cur.radiusPx - prev.radiusPx) * a
        )
    }

    private fun convert(
        result: HandLandmarkerResult,
        width: Int,
        height: Int
    ): Pair<TrackedBlob?, TrackedBlob?> {
        var left: TrackedBlob? = null
        var right: TrackedBlob? = null
        curLmL = null; curLmR = null
        val all = result.landmarks()
        val labels = result.handedness()

        class Det(val blob: TrackedBlob, val labelLeft: Boolean?, val score: Float, val lm: FloatArray)
        val dets = ArrayList<Det>()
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

            val cat = labels.getOrNull(i)?.firstOrNull()
            // O MediaPipe assume imagem espelhada (selfie). A câmera traseira não é
            // espelhada, então o rótulo vem invertido: "Left" = mão direita do usuário.
            val labelLeft = when {
                cat?.categoryName().equals("Left", ignoreCase = true) -> false
                cat?.categoryName().equals("Right", ignoreCase = true) -> true
                else -> null
            }
            dets += Det(
                TrackedBlob(
                    xNorm = cx.coerceIn(0f, 1f),
                    yNorm = cy.coerceIn(0f, 1f),
                    radiusPx = radius,
                    confidence = 0.82f,
                    physicalDiameterM = PALM_WIDTH_METERS
                ),
                labelLeft, cat?.score() ?: 0f,
                FloatArray(42) { k -> if (k % 2 == 0) points[k / 2].x() else points[k / 2].y() }
            )
        }
        // no máximo duas mãos
        val top = dets.sortedByDescending { it.score }.take(2)
        when (top.size) {
            2 -> {
                // com duas mãos, a posição na imagem decide (mais confiável que o rótulo)
                val (a, b) = if (top[0].blob.xNorm <= top[1].blob.xNorm) Pair(top[0], top[1]) else Pair(top[1], top[0])
                left = a.blob; right = b.blob
                curLmL = a.lm; curLmR = b.lm
            }
            1 -> {
                val d = top[0]
                val isLeft = d.labelLeft ?: (d.blob.xNorm < 0.5f)
                if (isLeft) { left = d.blob; curLmL = d.lm } else { right = d.blob; curLmR = d.lm }
            }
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
        private const val MIN_INTERVAL_MS = 50L
    }
}
