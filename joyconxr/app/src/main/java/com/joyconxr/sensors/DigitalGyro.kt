package com.joyconxr.sensors

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * "Giroscópio digital" para celulares SEM giroscópio físico: calcula a orientação da cabeça
 * a partir do acelerômetro (inclinação, gravidade) e do magnetômetro (direção / bússola).
 *
 * Limites reais, por não haver giroscópio:
 *  - mais lento e mais ruidoso que um giroscópio de verdade (filtro passa-baixa suaviza, mas atrasa);
 *  - movimentos bruscos confundem o acelerômetro por um instante;
 *  - metal, ímãs e a caixa do VR Box perturbam o magnetômetro (use CENTRO para acertar o "frente");
 *  - sem magnetômetro só inclinação (pitch e roll) é confiável: o giro para os lados fica parado.
 *
 * Entrega uma matriz 4x4 (linha-principal, dispositivo -> mundo ENU), no mesmo formato de
 * [SensorManager.getRotationMatrix], para entrar no mesmo caminho do giroscópio real.
 */
class DigitalGyro(
    private val sm: SensorManager,
    private val onMatrix: (FloatArray) -> Unit
) : SensorEventListener {

    private val accel: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val mag: Sensor? = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    val available: Boolean get() = accel != null
    val hasCompass: Boolean get() = mag != null

    private val g = FloatArray(3)
    private val m = FloatArray(3)
    private var haveG = false
    private var haveM = false
    private val r = FloatArray(16)
    private val r2 = FloatArray(16)

    fun start() {
        accel?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        mag?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        sm.unregisterListener(this)
        haveG = false; haveM = false
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val n = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                // sacudida/aceleração forte: a gravidade não está mais ali; ignora a amostra em vez de dar um tranco
                if (haveG && abs(n - SensorManager.GRAVITY_EARTH) > 3.0f) return
                lowPass(g, e.values, if (haveG) 0.20f else 1f)
                haveG = true
                emit()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                val n = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                if (n < 15f || n > 90f) return   // leitura implausível (ímã/interferência)
                lowPass(m, e.values, if (haveM) 0.10f else 1f)
                haveM = true
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun lowPass(dst: FloatArray, src: FloatArray, a: Float) {
        for (i in 0..2) dst[i] += (src[i] - dst[i]) * a
    }

    private fun emit() {
        if (!haveG) return
        val ok = haveM && SensorManager.getRotationMatrix(r2, null, g, m)
        if (ok) System.arraycopy(r2, 0, r, 0, 16)
        else if (!haveM) fromGravityOnly()
        else return   // bússola com leitura ruim neste instante: mantém a última orientação (sem pular o giro lateral)
        onMatrix(r)
    }

    /** Sem bússola: "norte" = eixo Y do aparelho projetado na horizontal; o giro lateral não é medido. */
    private fun fromGravityOnly() {
        val gn = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2])
        if (gn < 1e-3f) return
        val ux = g[0] / gn; val uy = g[1] / gn; val uz = g[2] / gn   // "cima" no referencial do aparelho
        // candidato a norte: Y do aparelho; se o aparelho estiver deitado de lado, usa -Z
        var nx = 0f - uy * ux; var ny = 1f - uy * uy; var nz = 0f - uy * uz
        var nl = sqrt(nx * nx + ny * ny + nz * nz)
        if (nl < 0.2f) {
            nx = 0f + uz * ux; ny = 0f + uz * uy; nz = -1f + uz * uz
            nl = sqrt(nx * nx + ny * ny + nz * nz)
        }
        if (nl < 1e-3f) return
        nx /= nl; ny /= nl; nz /= nl
        // leste = norte x cima
        val ex = ny * uz - nz * uy
        val ey = nz * ux - nx * uz
        val ez = nx * uy - ny * ux
        java.util.Arrays.fill(r, 0f)
        r[0] = ex; r[1] = ey; r[2] = ez
        r[4] = nx; r[5] = ny; r[6] = nz
        r[8] = ux; r[9] = uy; r[10] = uz
        r[15] = 1f
    }

    @Suppress("unused")
    private fun near(a: Float, b: Float) = abs(a - b) < 1e-4f
}
