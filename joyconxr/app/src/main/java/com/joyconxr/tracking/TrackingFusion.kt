package com.joyconxr.tracking

import com.joyconxr.core.Quaternion
import com.joyconxr.core.Vec3
import com.joyconxr.vision.TrackedBlob
import kotlin.math.tan

enum class PositionQuality {
    /** Marcador visto no frame atual: posição tem referência visual. */
    VISUAL,
    /** Visto há pouco tempo; posição congelada na última medida (não é extrapolada). */
    HELD,
    /** Sem referência visual: NÃO tratar [Pose6Dof.position] como válida. */
    NONE
}

data class Pose6Dof(
    val orientation: Quaternion,
    val hasOrientation: Boolean,
    /** Metros, referencial da câmera: X direita, Y baixo, Z à frente. */
    val position: Vec3,
    val positionQuality: PositionQuality
)

/** Parâmetros da câmera medidos na calibração. */
data class CameraModel(
    /** Campo de visão horizontal em graus. */
    val hFovDeg: Float,
    val imageWidthPx: Int,
    val imageHeightPx: Int,
    /** Diâmetro real do marcador colorido, em metros (medido pelo usuário). */
    val markerDiameterM: Float
) {
    val focalPx: Float get() = (imageWidthPx / 2f) / tan(Math.toRadians(hFovDeg / 2.0)).toFloat()
}

/**
 * Une a orientação (IMU) à posição (visão) de um controle.
 *
 *  - Orientação vem só do IMU (se houver transporte).
 *  - Posição vem só da visão. O IMU não integra posição: erro de aceleração
 *    duplamente integrada cresce com t² e inutiliza a medida em poucos segundos.
 *  - Quando o marcador some, a posição é mantida por [holdMs] como HELD e depois NONE.
 *
 * Suavização: filtro exponencial com alfa dependente da confiança do blob.
 */
class TrackingFusion(
    private val camera: CameraModel,
    var holdMs: Long = 300L
) {
    private var lastPos = Vec3()
    private var lastSeenMs = Long.MIN_VALUE
    private var hasPos = false

    fun update(
        nowMs: Long,
        orientation: Quaternion?,
        blob: TrackedBlob?
    ): Pose6Dof {
        if (blob != null && blob.radiusPx > 0f) {
            val f = camera.focalPx
            // Pinhole: Z = f * R_real / r_px ; diâmetro real / 2 = R_real
            val z = f * ((blob.physicalDiameterM ?: camera.markerDiameterM) / 2f) / blob.radiusPx
            val px = blob.xNorm * camera.imageWidthPx - camera.imageWidthPx / 2f
            val py = blob.yNorm * camera.imageHeightPx - camera.imageHeightPx / 2f
            val measured = Vec3(px * z / f, py * z / f, z)

            lastPos = if (!hasPos) measured else {
                val a = (0.25f + 0.55f * blob.confidence).coerceIn(0.1f, 0.8f)
                lastPos * (1f - a) + measured * a
            }
            hasPos = true
            lastSeenMs = nowMs
        }

        val quality = when {
            !hasPos -> PositionQuality.NONE
            nowMs - lastSeenMs == 0L && blob != null -> PositionQuality.VISUAL
            nowMs - lastSeenMs <= holdMs -> PositionQuality.HELD
            else -> PositionQuality.NONE
        }

        return Pose6Dof(
            orientation = orientation ?: Quaternion.IDENTITY,
            hasOrientation = orientation != null,
            position = if (quality == PositionQuality.NONE) Vec3() else lastPos,
            positionQuality = quality
        )
    }
}
