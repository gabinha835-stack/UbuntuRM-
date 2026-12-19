package com.joyconxr.core

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun length() = sqrt(x * x + y * y + z * z)
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun normalized(): Vec3 {
        val l = length()
        return if (l < 1e-9f) Vec3() else Vec3(x / l, y / l, z / l)
    }
}

/** Ângulos em graus. */
data class Euler(val pitch: Float, val yaw: Float, val roll: Float)

data class Quaternion(
    val w: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f
) {
    operator fun times(o: Quaternion) = Quaternion(
        w * o.w - x * o.x - y * o.y - z * o.z,
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w
    )

    fun conjugate() = Quaternion(w, -x, -y, -z)

    fun normalized(): Quaternion {
        val n = sqrt(w * w + x * x + y * y + z * z)
        return if (n < 1e-9f) IDENTITY else Quaternion(w / n, x / n, y / n, z / n)
    }

    /** Rotaciona um vetor por este quaternion (assumindo unitário). */
    fun rotate(v: Vec3): Vec3 {
        val p = Quaternion(0f, v.x, v.y, v.z)
        val r = this * p * conjugate()
        return Vec3(r.x, r.y, r.z)
    }

    /**
     * Convenção ZYX: yaw em torno de Z, pitch em torno de Y, roll em torno de X.
     * Saída em graus.
     */
    fun toEuler(): Euler {
        val sinr = 2f * (w * x + y * z)
        val cosr = 1f - 2f * (x * x + y * y)
        val roll = atan2(sinr, cosr)

        val sinp = (2f * (w * y - z * x)).coerceIn(-1f, 1f)
        val pitch = asin(sinp)

        val siny = 2f * (w * z + x * y)
        val cosy = 1f - 2f * (y * y + z * z)
        val yaw = atan2(siny, cosy)

        val k = (180.0 / Math.PI).toFloat()
        return Euler(pitch * k, yaw * k, roll * k)
    }

    companion object {
        val IDENTITY = Quaternion(1f, 0f, 0f, 0f)

        /** Rotações em radianos, ordem ZYX (yaw em Z, pitch em Y, roll em X). */
        fun fromEuler(roll: Float, pitch: Float, yaw: Float): Quaternion {
            val cr = kotlin.math.cos(roll / 2f); val sr = kotlin.math.sin(roll / 2f)
            val cp = kotlin.math.cos(pitch / 2f); val sp = kotlin.math.sin(pitch / 2f)
            val cy = kotlin.math.cos(yaw / 2f); val sy = kotlin.math.sin(yaw / 2f)
            return Quaternion(
                cr * cp * cy + sr * sp * sy,
                sr * cp * cy - cr * sp * sy,
                cr * sp * cy + sr * cp * sy,
                cr * cp * sy - sr * sp * cy
            ).normalized()
        }

        /** Orientação (yaw = 0) a partir da gravidade medida no referencial do corpo (Z para cima). */
        fun fromAccel(a: Vec3): Quaternion {
            if (a.length() < 1e-6f) return IDENTITY
            val roll = atan2(a.y, a.z)
            val pitch = atan2(-a.x, sqrt(a.y * a.y + a.z * a.z))
            return fromEuler(roll, pitch, 0f)
        }
    }
}
