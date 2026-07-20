package com.handvector.pico.core.math

import kotlin.math.sqrt
import kotlin.math.abs

/**
 * 3D vector, mirroring Swift's SIMD3<Float> used throughout HandVector.
 * Pure Kotlin (no SDK dependency) so the algorithm module is unit-testable.
 */
data class Vec3(val x: Float, val y: Float, val z: Float) {

    operator fun plus(o: Vec3): Vec3 = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3): Vec3 = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float): Vec3 = Vec3(x * s, y * s, z * s)
    operator fun div(s: Float): Vec3 = Vec3(x / s, y / s, z / s)
    operator fun unaryMinus(): Vec3 = Vec3(-x, -y, -z)

    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z

    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x,
    )

    fun length(): Float = sqrt(dot(this))

    fun lengthSquared(): Float = dot(this)

    /** Returns the unit vector, or zero vector if length is ~0 (avoids NaN). */
    fun normalize(): Vec3 {
        val len = length()
        return if (len > EPSILON) this / len else ZERO
    }

    fun isFinite(): Boolean = x.isFinite() && y.isFinite() && z.isFinite()

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        val UNIT_X = Vec3(1f, 0f, 0f)
        val UNIT_Y = Vec3(0f, 1f, 0f)
        val UNIT_Z = Vec3(0f, 0f, 1f)
        private const val EPSILON = 1e-8f

        fun dot(a: Vec3, b: Vec3): Float = a.dot(b)
        fun cross(a: Vec3, b: Vec3): Vec3 = a.cross(b)

        /** Linearly map value from [lowerBound, upperBound] to [0, 1], clamped. */
        fun linearInterpolate(lowerBound: Float, upperBound: Float, value: Float): Float {
            if (abs(upperBound - lowerBound) < EPSILON) return 0f
            val t = (value - lowerBound) / (upperBound - lowerBound)
            return t.coerceIn(0f, 1f)
        }
    }
}
