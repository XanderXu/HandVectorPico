package com.handvector.pico.core

import com.handvector.pico.core.math.Mat4
import com.handvector.pico.core.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the world-direction helpers. They sign-flip the wrist transform's basis
 * columns by chirality, so the key invariant is: left vs right give opposite
 * directions for the same transform.
 */
class HVHandInfoDirectionTest {

    /** Build a minimal hand with identity joints + a given wrist transform. */
    private fun handWithTransform(transform: Mat4, chirality: HVChirality): HVHandInfo {
        val joints = HashMap<HVJointName, HVJointInfo>()
        for (name in HVJointName.ALL) {
            joints[name] = HVJointInfo(name, true, Mat4.IDENTITY, Mat4.IDENTITY)
        }
        return HVHandInfo(chirality, joints, transform)
    }

    @Test
    fun fingersExtendedDirection_signFlipsByChirality() {
        val t = Mat4.fromBasisTranslation(Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f), Vec3.ZERO)
        val left = handWithTransform(t, HVChirality.LEFT)
        val right = handWithTransform(t, HVChirality.RIGHT)
        // Left returns +basisX, right returns -basisX. (Compare by coordinate to
        // tolerate the -0.0 sign bit that negation introduces on zero components.)
        assertVecApprox(Vec3(1f, 0f, 0f), left.fingersExtendedDirection)
        assertVecApprox(Vec3(-1f, 0f, 0f), right.fingersExtendedDirection)
    }

    @Test
    fun palmAndThumbDirections_signFlipByChirality() {
        val t = Mat4.fromBasisTranslation(Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f), Vec3.ZERO)
        val left = handWithTransform(t, HVChirality.LEFT)
        val right = handWithTransform(t, HVChirality.RIGHT)
        // palm = ±basisY, thumb = ∓basisZ
        assertVecApprox(Vec3(0f, 1f, 0f), left.palmDirection)
        assertVecApprox(Vec3(0f, -1f, 0f), right.palmDirection)
        assertVecApprox(Vec3(0f, 0f, -1f), left.thumbExtendedDirection)
        assertVecApprox(Vec3(0f, 0f, 1f), right.thumbExtendedDirection)
    }

    /** Compare componentwise, treating +0.0 and -0.0 as equal. */
    private fun assertVecApprox(expected: Vec3, actual: Vec3) {
        org.junit.Assert.assertEquals(expected.x, actual.x, 1e-6f)
        org.junit.Assert.assertEquals(expected.y, actual.y, 1e-6f)
        org.junit.Assert.assertEquals(expected.z, actual.z, 1e-6f)
    }

    @Test
    fun fingerPositionDirection_returnsTipPositionAndKnuckleToTipDir() {
        // Place index tip above the knuckle in wrist-local space; with an identity
        // wrist transform the world direction is straight up.
        val joints = HashMap<HVJointName, HVJointInfo>()
        for (name in HVJointName.ALL) {
            joints[name] = HVJointInfo(name, true, Mat4.IDENTITY, Mat4.IDENTITY)
        }
        // index knuckle group = [INDEX_KNUCKLE, INTERMEDIATE_BASE, INTERMEDIATE_TIP, TIP]
        joints[HVJointName.INDEX_KNUCKLE] = HVJointInfo(HVJointName.INDEX_KNUCKLE, true, Mat4.IDENTITY, Mat4.IDENTITY)
            .let { HVJointInfo(it.name, true, Mat4.fromBasisTranslation(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, Vec3(0f, 0f, 0f)), it.transformToParent) }
        joints[HVJointName.INDEX_TIP] = HVJointInfo(HVJointName.INDEX_TIP, true, Mat4.IDENTITY, Mat4.IDENTITY)
            .let { HVJointInfo(it.name, true, Mat4.fromBasisTranslation(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, Vec3(0f, 1f, 0f)), it.transformToParent) }
        val hand = HVHandInfo(HVChirality.LEFT, joints, Mat4.IDENTITY)

        val r = hand.fingerPositionDirection(HVJointOfFinger.INDEX_FINGER)
        assertEquals(Vec3(0f, 1f, 0f), r.position)
        // knuckle(0,0,0) → tip(0,1,0): direction is +Y, normalized.
        assertTrue("direction y should be ~1, got ${r.direction}", kotlin.math.abs(r.direction.y - 1f) < 1e-5f)
    }
}
