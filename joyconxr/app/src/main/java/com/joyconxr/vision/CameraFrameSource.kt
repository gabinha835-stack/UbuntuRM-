package com.joyconxr.vision

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import org.opencv.core.CvType
import org.opencv.core.Core
import org.opencv.core.Mat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.atan

/**
 * Entrega frames RGBA (já "em pé" para a tela em paisagem) da câmera traseira,
 * em ~640x480, descartando frames antigos (baixa latência).
 * O [Mat] entregue é reutilizado: não guarde referência fora do callback.
 */
class CameraFrameSource(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val onFrame: (Mat) -> Unit
) {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var mat: Mat? = null
    private var rotated: Mat? = null
    private var bytes = ByteArray(0)

    fun start() {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val p = future.get()
            provider = p
            val analysis = ImageAnalysis.Builder()
                .setTargetResolution(Size(640, 480))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            analysis.setAnalyzer(executor) { image -> analyze(image) }
            p.unbindAll()
            p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
        }, ContextCompat.getMainExecutor(context))
    }

    fun stop() {
        provider?.unbindAll()
        executor.shutdown()
        mat?.release(); rotated?.release()
    }

    private fun analyze(image: ImageProxy) {
        try {
            val w = image.width
            val h = image.height
            val plane = image.planes[0]
            val buffer = plane.buffer
            val rowStride = plane.rowStride

            var m = mat
            if (m == null || m.cols() != w || m.rows() != h) {
                m?.release()
                m = Mat(h, w, CvType.CV_8UC4)
                mat = m
                bytes = ByteArray(w * h * 4)
            }

            buffer.rewind()
            if (rowStride == w * 4) {
                buffer.get(bytes, 0, w * h * 4)
            } else {
                for (row in 0 until h) {
                    buffer.position(row * rowStride)
                    buffer.get(bytes, row * w * 4, w * 4)
                }
            }
            m.put(0, 0, bytes)

            val rot = image.imageInfo.rotationDegrees
            if (rot == 0) {
                onFrame(m)
            } else {
                val r = rotated ?: Mat().also { rotated = it }
                val code = when (rot) {
                    90 -> Core.ROTATE_90_CLOCKWISE
                    180 -> Core.ROTATE_180
                    else -> Core.ROTATE_90_COUNTERCLOCKWISE
                }
                Core.rotate(m, r, code)
                onFrame(r)
            }
        } finally {
            image.close()
        }
    }

    companion object {
        /** Campo de visão horizontal (graus) da câmera traseira, pelas características do sensor. */
        fun horizontalFovDeg(context: Context, fallback: Float = 65f): Float = try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            }
            if (id == null) fallback else {
                val c = cm.getCameraCharacteristics(id)
                val size = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
                if (size == null || focal == null || focal <= 0f) fallback
                else Math.toDegrees(2.0 * atan(size.width / (2.0 * focal))).toFloat()
            }
        } catch (_: Exception) {
            fallback
        }
    }
}
