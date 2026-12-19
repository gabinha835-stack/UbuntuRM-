package com.joyconxr.sensors

import com.joyconxr.bluetooth.JoyConButtons
import com.joyconxr.bluetooth.JoyConProtocol
import com.joyconxr.bluetooth.JoyConSide
import com.joyconxr.bluetooth.JoyConTransport
import com.joyconxr.core.MadgwickFilter
import com.joyconxr.core.Quaternion
import com.joyconxr.core.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class JoyConState(
    val side: JoyConSide,
    val connected: Boolean,
    /** Orientação do corpo (X direita, Y frente, Z cima), yaw zerado em "centro". */
    val orientation: Quaternion,
    val buttons: JoyConButtons,
    val stick: Pair<Float, Float>,
    val battery: Int,
    /** Aceleração linear aproximada (g, gravidade removida pela orientação). */
    val linearAccelG: Vec3,
    val lastReportNanos: Long,
    val axesCalibrated: Boolean = false,
    val gyroBiasKnown: Boolean = false
)

/**
 * Liga um [JoyConTransport] ao parser e ao filtro de orientação de UM Joy-Con (use duas instâncias).
 *
 * Melhorias de estabilidade:
 *  - escala do giroscópio de 70 mdps/LSB;
 *  - tempo entre amostras corrigido quando pacotes são perdidos (Bluetooth);
 *  - bias do giroscópio: calibração com verificação de que o controle estava parado
 *    + ajuste lento automático sempre que o controle fica parado;
 *  - orientação inicial vinda da gravidade (sem esperar o filtro convergir);
 *  - aceleração forte (movimento brusco) não corrige a orientação;
 *  - eixos medidos pelo usuário ([AxisCalibration]) em vez de suposições.
 */
class JoyConSensorManager(private val transport: JoyConTransport) {

    private val filter = MadgwickFilter(beta = 0.04f)

    @Volatile var axes: AxisCalibration = AxisCalibration.IDENTITY
        set(value) { field = value; axesCalibrated = value !== AxisCalibration.IDENTITY; needsSeed = true }
    @Volatile private var axesCalibrated = false

    // bias do giroscópio no referencial BRUTO do sensor
    @Volatile private var gyroBias = Vec3()
    @Volatile private var biasKnown = false

    private var needsSeed = true
    private var packet = 0
    private var yawOffset = Quaternion.IDENTITY
    private var lastReportNs = 0L

    // calibração de bias
    private var biasRemaining = 0
    private val biasSum = DoubleArray(3)
    private val biasSumSq = DoubleArray(3)
    private var biasN = 0
    private var biasCb: ((Boolean) -> Unit)? = null

    // captura de aceleração média (calibração de eixos)
    private var capRemaining = 0
    private val capSum = DoubleArray(3)
    private var capN = 0
    private var capMoved = false
    private var capCb: ((Vec3?) -> Unit)? = null

    // ajuste automático do bias quando parado
    private var stillN = 0
    private var stillSum = Vec3()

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

    /**
     * Mantenha o controle PARADO por ~1,5 s. Estima o bias do giroscópio e avisa em [onDone]
     * se o controle estava de fato parado (false = mexeu, repita).
     */
    fun beginGyroCalibration(onDone: (Boolean) -> Unit) {
        synchronized(this) {
            biasSum.fill(0.0); biasSumSq.fill(0.0); biasN = 0
            biasCb = onDone
            biasRemaining = BIAS_SAMPLES
        }
    }

    /**
     * Mede a aceleração média por ~0,75 s (para achar os eixos). Entrega null se o controle mexeu.
     * Chamado na thread do transporte: quem recebe deve mudar para a thread de UI se precisar.
     */
    fun captureAccel(onDone: (Vec3?) -> Unit) {
        synchronized(this) {
            capSum.fill(0.0); capN = 0; capMoved = false
            capCb = onDone
            capRemaining = CAPTURE_SAMPLES
        }
    }

    /** Define a orientação atual como "frente" (zera o yaw). */
    fun recenterYaw() {
        val yaw = filter.q.toEuler().yaw * (Math.PI / 180.0).toFloat()
        val h = yaw / 2f
        yawOffset = Quaternion(cos(h), 0f, 0f, -sin(h))
    }

    private fun onReport(data: ByteArray) {
        val report = JoyConProtocol.parseStandardReport(data) ?: return
        val nowNs = System.nanoTime()
        val n = report.imu.size.coerceAtLeast(1)

        // 5 ms por amostra; se pacotes se perderam, distribui o tempo real entre as amostras
        var dt = NOMINAL_DT
        if (lastReportNs != 0L) {
            val gap = (nowNs - lastReportNs) / 1e9f
            if (gap > NOMINAL_DT * n * 1.5f && gap < 0.2f) dt = (gap / n).coerceIn(NOMINAL_DT, 0.02f)
        }
        lastReportNs = nowNs

        for (s in report.imu) processSample(s.accelG, s.gyroRadS, dt)

        val q = (yawOffset * filter.q).normalized()
        val last = report.imu.lastOrNull()
        val linear = last?.let {
            val gravity = filter.q.conjugate().rotate(Vec3(0f, 0f, 1f))
            axes.toBody(it.accelG) - gravity
        } ?: Vec3()

        state = JoyConState(
            side = transport.side,
            connected = transport.isConnected,
            orientation = q,
            buttons = report.buttons,
            stick = if (transport.side == JoyConSide.LEFT) report.leftStick else report.rightStick,
            battery = report.battery,
            linearAccelG = linear,
            lastReportNanos = nowNs,
            axesCalibrated = axesCalibrated,
            gyroBiasKnown = biasKnown
        )
        onUpdate?.invoke(state)
    }

    private fun processSample(rawA: Vec3, rawG: Vec3, dt: Float) {
        synchronized(this) {
            // --- calibração do bias do giroscópio
            if (biasRemaining > 0) {
                val gx = rawG.x.toDouble(); val gy = rawG.y.toDouble(); val gz = rawG.z.toDouble()
                biasSum[0] = biasSum[0] + gx; biasSum[1] = biasSum[1] + gy; biasSum[2] = biasSum[2] + gz
                biasSumSq[0] = biasSumSq[0] + gx * gx; biasSumSq[1] = biasSumSq[1] + gy * gy; biasSumSq[2] = biasSumSq[2] + gz * gz
                biasN++
                if (--biasRemaining == 0) finishBias()
                return
            }
            // --- captura de aceleração (eixos)
            if (capRemaining > 0) {
                if ((rawG - gyroBias).length() > MOVE_THRESHOLD) capMoved = true
                capSum[0] = capSum[0] + rawA.x.toDouble(); capSum[1] = capSum[1] + rawA.y.toDouble(); capSum[2] = capSum[2] + rawA.z.toDouble()
                capN++
                if (--capRemaining == 0) {
                    val cb = capCb; capCb = null
                    val result = if (capMoved || capN == 0) null
                    else Vec3((capSum[0] / capN).toFloat(), (capSum[1] / capN).toFloat(), (capSum[2] / capN).toFloat())
                    cb?.invoke(result)
                }
            }
        }

        val g = axes.toBody(rawG - gyroBias)
        var a = axes.toBody(rawA)

        if (needsSeed) {
            filter.reset(Quaternion.fromAccel(a))
            needsSeed = false
        }
        // aceleração muito diferente de 1 g = movimento brusco: não deixa a gravidade "corrigir" o filtro
        if (abs(a.length() - 1f) > 0.35f) a = Vec3()
        filter.update(g.x, g.y, g.z, a.x, a.y, a.z, dt)

        // --- ajuste lento do bias quando o controle está parado
        val still = (rawG - gyroBias).length() < STILL_GYRO && abs(rawA.length() - 1f) < 0.05f
        if (still && biasKnown) {
            stillSum += rawG; stillN++
            if (stillN >= 100) {
                val mean = stillSum * (1f / stillN)
                gyroBias = gyroBias * 0.9f + mean * 0.1f
                stillN = 0; stillSum = Vec3()
            }
        } else {
            stillN = 0; stillSum = Vec3()
        }
    }

    private fun finishBias() {
        val cb = biasCb; biasCb = null
        if (biasN == 0) { cb?.invoke(false); return }
        val mean = Vec3((biasSum[0] / biasN).toFloat(), (biasSum[1] / biasN).toFloat(), (biasSum[2] / biasN).toFloat())
        var maxStd = 0.0
        for (i in 0..2) {
            val m = biasSum[i] / biasN
            val v = (biasSumSq[i] / biasN - m * m).coerceAtLeast(0.0)
            maxStd = maxOf(maxStd, sqrt(v))
        }
        val ok = maxStd < MAX_BIAS_STD && mean.length() < 0.5f
        if (ok) {
            gyroBias = mean
            biasKnown = true
            needsSeed = true
        }
        cb?.invoke(ok)
    }

    companion object {
        private const val NOMINAL_DT = 0.005f
        private const val BIAS_SAMPLES = 300          // ~1,5 s
        private const val CAPTURE_SAMPLES = 150       // ~0,75 s
        private const val MAX_BIAS_STD = 0.03          // rad/s ≈ 1,7 °/s
        private const val MOVE_THRESHOLD = 0.2f        // rad/s
        private const val STILL_GYRO = 0.04f           // rad/s
    }
}
