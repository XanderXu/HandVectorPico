package com.handvector.pico.core

import com.handvector.pico.core.math.Mat4
import com.handvector.pico.core.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Mat4Test {

    private fun approx(a: Float, b: Float, eps: Float = 1e-4f): Boolean =
        kotlin.math.abs(a - b) < eps

    @Test
    fun identity_isIdentity() {
        val m = Mat4.IDENTITY
        for (i in 0..3) {
            for (j in 0..3) {
                assertEquals(if (i == j) 1f else 0f, m[i, j], 0f)
            }
        }
    }

    @Test
    fun translation_isColumn3() {
        val m = Mat4.fromBasisTranslation(
            Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z,
            Vec3(1f, 2f, 3f),
        )
        assertEquals(Vec3(1f, 2f, 3f), m.translation)
        assertEquals(Vec3(1f, 0f, 0f), m.basisX)
    }

    @Test
    fun inverse_roundTrips() {
        // arbitrary invertible matrix
        val orig = Mat4.fromBasisTranslation(
            Vec3(0.8802f, 0.4104f, 0.2378f),
            Vec3(0.1813f, 0.1720f, -0.9682f),
            Vec3(-0.4383f, 0.8954f, 0.0769f),
            Vec3(0.0248f, 0.0113f, -0.0206f),
        )
        val inv = orig.inverse()
        val product = orig.mul(inv)
        // A * A^-1 == I
        for (i in 0..3) {
            for (j in 0..3) {
                assertTrue("($i,$j) not identity: ${product[i, j]}",
                    approx(if (i == j) 1f else 0f, product[i, j]))
            }
        }
    }

    @Test
    fun mulDir_ignoresTranslation() {
        val m = Mat4.fromBasisTranslation(
            Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z,
            Vec3(100f, 200f, 300f),
        )
        // identity rotation, so dir is unchanged despite big translation
        val d = m.mulDir(Vec3(1f, 2f, 3f))
        assertEquals(Vec3(1f, 2f, 3f), d)
    }

    @Test
    fun mulPoint_appliesTranslation() {
        val m = Mat4.fromBasisTranslation(
            Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z,
            Vec3(10f, 20f, 30f),
        )
        assertEquals(Vec3(11f, 22f, 33f), m.mulPoint(Vec3(1f, 2f, 3f)))
    }

    @Test
    fun fromColumnsArray_roundTrips() {
        val cols = listOf(
            listOf(1f, 2f, 3f, 0f),
            listOf(4f, 5f, 6f, 0f),
            listOf(7f, 8f, 9f, 0f),
            listOf(10f, 11f, 12f, 1f),
        )
        val m = Mat4.fromColumnsArray(cols)
        // column 0 is first list
        assertEquals(Vec3(1f, 2f, 3f), m.basisX)
        assertEquals(Vec3(10f, 11f, 12f), m.translation)
        // serialize back
        assertEquals(cols, Mat4.toColumnsArray(m))
    }
}
