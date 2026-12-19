package com.joyconxr.tracking

import com.joyconxr.bluetooth.JoyConButtons
import com.joyconxr.bluetooth.JoyConSide
import com.joyconxr.core.Quaternion
import com.joyconxr.core.Vec3
import com.joyconxr.sensors.JoyConState
import com.joyconxr.vision.TrackedBlob

enum class TrackingMode(val label: String) {
    AUTO("AUTO"),
    DOF3("3DoF"),
    DOF6("6DoF"),
    COLOR("COLOR"),
    HYBRID("HÍBRIDO")
}

/** Em que referencial a posição está. */
enum class Anchor { HEAD, WORLD }

/**
 * Pose final de uma mão, pronta para o renderer.
 *
 * Posição: metros, referencial da cabeça no estilo OpenGL (X direita, Y cima, -Z à frente).
 * Orientação: quaternion no referencial do IMU/Madgwick (Z para cima); o renderer converte.
 */
data class HandPose(
    val side: JoyConSide,
    val orientation: Quaternion,
    val orientationValid: Boolean,
    val position: Vec3,
    val positionValid: Boolean,
    val positionQuality: PositionQuality,
    val anchor: Anchor,
    val buttons: JoyConButtons,
    val stick: Pair<Float, Float>
)

/**
 * Decide, por modo, de onde vêm orientação e posição de cada mão:
 *
 *  AUTO   : o que estiver disponível: orientação do IMU (se houver) + posição pela cor assim que
 *           o marcador aparecer; some da câmera => segura 0,6 s e volta para a posição padrão.
 *  DOF3   : orientação do IMU; posição fixa (relativa à cabeça ou ao mundo). Sem câmera.
 *  DOF6   : orientação do IMU + posição visual. Sem visão => posição padrão marcada inválida.
 *  COLOR  : só posição visual; orientação inválida (identidade).
 *  HYBRID : como DOF6, mas segura a última posição visual por mais tempo (1 s) quando o
 *           marcador some. Nada de dupla integração do acelerômetro (deriva em segundos).
 *
 * Chamar de uma única thread (a do renderer).
 */
class MotionTrackingEngine(camera: CameraModel) {

    var mode: TrackingMode = TrackingMode.AUTO
    var fixedAnchor: Anchor = Anchor.HEAD

    var camera: CameraModel = camera
        set(value) {
            field = value
            fusionL = TrackingFusion(value); fusionR = TrackingFusion(value)
        }

    private var fusionL = TrackingFusion(camera)
    private var fusionR = TrackingFusion(camera)

    fun update(
        nowMs: Long,
        left: JoyConState?,
        right: JoyConState?,
        blobL: TrackedBlob?,
        blobR: TrackedBlob?
    ): Pair<HandPose, HandPose> {
        val hold = when (mode) {
            TrackingMode.HYBRID -> 1000L
            TrackingMode.AUTO -> 600L
            else -> 300L
        }
        fusionL.holdMs = hold
        fusionR.holdMs = hold
        val useVision = mode != TrackingMode.DOF3
        val useImu = mode != TrackingMode.COLOR

        return Pair(
            buildHand(JoyConSide.LEFT, nowMs, left, if (useVision) blobL else null, useImu, fusionL),
            buildHand(JoyConSide.RIGHT, nowMs, right, if (useVision) blobR else null, useImu, fusionR)
        )
    }

    private fun buildHand(
        side: JoyConSide,
        nowMs: Long,
        state: JoyConState?,
        blob: TrackedBlob?,
        useImu: Boolean,
        fusion: TrackingFusion
    ): HandPose {
        val imuFresh = state != null && state.connected &&
            (System.nanoTime() - state.lastReportNanos) < 300_000_000L
        val orientation = if (useImu && imuFresh) state!!.orientation else null

        val fused = fusion.update(nowMs, orientation, blob)

        val visionMode = mode != TrackingMode.DOF3
        val visualOk = visionMode && fused.positionQuality != PositionQuality.NONE
        val default = defaultPosition(side)

        val position: Vec3
        val anchor: Anchor
        if (visualOk) {
            // câmera: X direita, Y baixo, Z à frente  ->  GL cabeça: X direita, Y cima, -Z à frente
            position = Vec3(fused.position.x, -fused.position.y, -fused.position.z)
            anchor = Anchor.HEAD
        } else {
            position = default
            anchor = fixedAnchor
        }

        return HandPose(
            side = side,
            orientation = fused.orientation,
            orientationValid = fused.hasOrientation,
            position = position,
            positionValid = visualOk,
            positionQuality = if (visionMode) fused.positionQuality else PositionQuality.NONE,
            anchor = anchor,
            buttons = state?.buttons ?: JoyConButtons(0),
            stick = state?.stick ?: Pair(0f, 0f)
        )
    }

    private fun defaultPosition(side: JoyConSide) = when (side) {
        JoyConSide.LEFT -> Vec3(-0.18f, -0.25f, -0.45f)
        else -> Vec3(0.18f, -0.25f, -0.45f)
    }
}
