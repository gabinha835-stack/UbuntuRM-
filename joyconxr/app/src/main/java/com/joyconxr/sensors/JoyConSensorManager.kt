package com.joyconxr.sensors

import com.joyconxr.bluetooth.JoyConButtons
import com.joyconxr.bluetooth.JoyConProtocol
import com.joyconxr.bluetooth.JoyConSide
import com.joyconxr.bluetooth.JoyConTransport
import com.joyconxr.core.MadgwickFilter
import com.joyconxr.core.Quaternion
import com.joyconxr.core.Vec3

data class JoyConState(
    val side: JoyConSide,
    val connected: Boolean,
    val orientation: Quaternion,
    val buttons: JoyConButtons,
    val stick: Pair<Float, Float>,
    val battery: Int,
    /** Aceleração linear aproximada (g, gravidade removida pela orientação). */
    val linearAccelG: Vec3,
    val lastReportNanos: Long
)

/**
 * Liga um [JoyConTransport] ao parser e ao filtro de orientação de UM Joy-Con.
 * Use duas instâncias (esquerdo e direito).
 *
 * Intervalo entre amostras: o Joy-Con envia 3 amostras por report a ~200 Hz
 * (5 ms por amostra) no modo 0x30.
 */
class JoyConSensorManager(private val transport: JoyConTransport) {

    private val filter = MadgwickFilter(beta = 0.05f)
    private var gyroBias = Vec3()
    private var biasSamples = 0
    private var biasSum = Vec3()
    private var calibratingBias = false
    private var packet = 0
    private var yawOffset = Quaternion.IDENTITY

    @Volatile
    var state: JoyConState = JoyConState(
        transport.side, false, Quaternion.IDENTITY, JoyConButtons(0),
        Pair(0f, 0f), 0, Vec3(), 0L
    )
        private set

    var onUpdate: ((JoyConState) -> Unit)? = null

    fun start() {
        transport.setListener(::onReport)
        transport.start()
        if (transport.isConnected) initializeController()
    }

    fun stop() = transport.stop()

    /** Habilita o IMU e o modo de report padrão. Chamar após conectar. */
    fun initializeController() {
        transport.write(JoyConProtocol.setStandardReportModeCommand(packet++))
        transport.write(JoyConProtocol.enableImuCommand(packet++))
    }

    /** Mantenha o controle parado ~1,5 s. Estima o bias do giroscópio. */
    fun beginGyroCalibration() {
        biasSum = Vec3(); biasSamples = 0; calibratingBias = true
    }

    /** Define a orientação atual como "frente" (zera o yaw). */
    fun recenterYaw() {
        val yaw = filter.q.toEuler().yaw * (Math.PI / 180.0).toFloat()
        val h = yaw / 2f
        yawOffset = Quaternion(kotlin.math.cos(h), 0f, 0f, -kotlin.math.sin(h))
    }

    private fun onReport(data: ByteArray) {
        val report = JoyConProtocol.parseStandardReport(data) ?: return
        val dt = 0.005f

        for (s in report.imu) {
            if (calibratingBias) {
                biasSum += s.gyroRadS; biasSamples++
                if (biasSamples >= 300) {
                    gyroBias = biasSum * (1f / biasSamples)
                    calibratingBias = false
                }
                continue
            }
            val g = s.gyroRadS - gyroBias
            filter.update(g.x, g.y, g.z, s.accelG.x, s.accelG.y, s.accelG.z, dt)
        }

        val q = (yawOffset * filter.q).normalized()
        val last = report.imu.lastOrNull()
        val linear = last?.let {
            // gravidade no referencial do sensor = conj(q) rotaciona (0,0,1)
            val gravity = filter.q.conjugate().rotate(Vec3(0f, 0f, 1f))
            it.accelG - gravity
        } ?: Vec3()

        state = JoyConState(
            side = transport.side,
            connected = transport.isConnected,
            orientation = q,
            buttons = report.buttons,
            stick = if (transport.side == JoyConSide.LEFT) report.leftStick else report.rightStick,
            battery = report.battery,
            linearAccelG = linear,
            lastReportNanos = System.nanoTime()
        )
        onUpdate?.invoke(state)
    }
}
