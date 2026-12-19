package com.joyconxr.bluetooth

import com.joyconxr.core.Vec3

enum class JoyConSide { LEFT, RIGHT, UNKNOWN }

/** Uma amostra de IMU já convertida: aceleração em g, giroscópio em rad/s. */
data class ImuSample(val accelG: Vec3, val gyroRadS: Vec3)

data class JoyConButtons(val raw: Int) {
    // Byte 3 (direito): Y X B A SR SL R ZR  -> bits 0..7
    // Byte 4 (compartilhado): Minus Plus RStick LStick Home Capture - ChargingGrip
    // Byte 5 (esquerdo): Down Up Right Left SR SL L ZL
    fun pressed(mask: Int) = (raw and mask) != 0

    companion object {
        const val Y = 0x000001; const val X = 0x000002
        const val B = 0x000004; const val A = 0x000008
        const val R_SR = 0x000010; const val R_SL = 0x000020
        const val R = 0x000040; const val ZR = 0x000080
        const val MINUS = 0x000100; const val PLUS = 0x000200
        const val R_STICK = 0x000400; const val L_STICK = 0x000800
        const val HOME = 0x001000; const val CAPTURE = 0x002000
        const val DOWN = 0x010000; const val UP = 0x020000
        const val RIGHT = 0x040000; const val LEFT = 0x080000
        const val L_SR = 0x100000; const val L_SL = 0x200000
        const val L = 0x400000; const val ZL = 0x800000
    }
}

data class JoyConReport(
    val timer: Int,
    val battery: Int,
    val buttons: JoyConButtons,
    /** Stick normalizado em -1..1 (sem calibração de fábrica; centro nominal 2048). */
    val leftStick: Pair<Float, Float>,
    val rightStick: Pair<Float, Float>,
    /** Normalmente 3 amostras (cada ~5 ms). */
    val imu: List<ImuSample>
)

/**
 * Parser/gerador do protocolo HID dos Joy-Cons (reverse-engineered pela comunidade;
 * ver dekuNukem/Nintendo_Switch_Reverse_Engineering).
 *
 * Escalas padrão de fábrica (±8 g, ±2000 dps). Os valores reais variam levemente por
 * unidade e dependem dos dados de calibração em SPI flash; aqui usamos as escalas
 * nominais e um bias de giroscópio estimado em repouso (JoyConSensorManager).
 */
object JoyConProtocol {
    const val REPORT_STANDARD = 0x30
    const val REPORT_SUBCOMMAND_REPLY = 0x21

    private const val ACCEL_G_PER_LSB = 0.000244f          // 16000/65535 mg
    private const val GYRO_DPS_PER_LSB = 0.070f            // ±2000 dps, 70 mdps/LSB (LSM6DS3)
    private const val DEG_TO_RAD = (Math.PI / 180.0).toFloat()

    /** Bytes de rumble "neutro" exigidos no output report. */
    private val NEUTRAL_RUMBLE = byteArrayOf(0, 1, 0x40, 0x40, 0, 1, 0x40, 0x40)

    fun enableImuCommand(packetNumber: Int): ByteArray =
        subcommand(packetNumber, 0x40, byteArrayOf(0x01))

    fun setStandardReportModeCommand(packetNumber: Int): ByteArray =
        subcommand(packetNumber, 0x03, byteArrayOf(0x30))

    private fun subcommand(packet: Int, id: Int, args: ByteArray): ByteArray {
        val out = ByteArray(1 + 1 + 8 + 1 + args.size)
        out[0] = 0x01                      // output report 0x01
        out[1] = (packet and 0x0F).toByte()
        NEUTRAL_RUMBLE.copyInto(out, 2)
        out[10] = id.toByte()
        args.copyInto(out, 11)
        return out
    }

    /** Retorna null se o report não for do tipo 0x30 ou estiver curto demais. */
    fun parseStandardReport(data: ByteArray): JoyConReport? {
        if (data.size < 49) return null
        if ((data[0].toInt() and 0xFF) != REPORT_STANDARD) return null

        val timer = data[1].toInt() and 0xFF
        val battery = (data[2].toInt() and 0xFF) ushr 4
        val buttons = (u8(data, 3)) or (u8(data, 4) shl 8) or (u8(data, 5) shl 16)

        val lx = u8(data, 6) or ((u8(data, 7) and 0x0F) shl 8)
        val ly = (u8(data, 7) ushr 4) or (u8(data, 8) shl 4)
        val rx = u8(data, 9) or ((u8(data, 10) and 0x0F) shl 8)
        val ry = (u8(data, 10) ushr 4) or (u8(data, 11) shl 4)

        val samples = ArrayList<ImuSample>(3)
        for (i in 0 until 3) {
            val o = 13 + i * 12
            val ax = s16(data, o) * ACCEL_G_PER_LSB
            val ay = s16(data, o + 2) * ACCEL_G_PER_LSB
            val az = s16(data, o + 4) * ACCEL_G_PER_LSB
            val gx = s16(data, o + 6) * GYRO_DPS_PER_LSB * DEG_TO_RAD
            val gy = s16(data, o + 8) * GYRO_DPS_PER_LSB * DEG_TO_RAD
            val gz = s16(data, o + 10) * GYRO_DPS_PER_LSB * DEG_TO_RAD
            samples += ImuSample(Vec3(ax, ay, az), Vec3(gx, gy, gz))
        }

        return JoyConReport(
            timer = timer,
            battery = battery,
            buttons = JoyConButtons(buttons),
            leftStick = Pair(norm12(lx), norm12(ly)),
            rightStick = Pair(norm12(rx), norm12(ry)),
            imu = samples
        )
    }

    private fun norm12(v: Int) = ((v - 2048) / 2048f).coerceIn(-1f, 1f)
    private fun u8(d: ByteArray, i: Int) = d[i].toInt() and 0xFF
    private fun s16(d: ByteArray, i: Int): Int =
        ((d[i + 1].toInt() shl 8) or (d[i].toInt() and 0xFF)).toShort().toInt()
}
