package com.handvector.pico.core

import com.handvector.pico.core.math.Mat4
import com.handvector.pico.core.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the FingerShape *parameterization* (not matching). FingerShape does not
 * compare two hands — it turns one hand into per-finger curl/pinch/spread scalars.
 * These tests verify those scalars are finite, in range, and respond to joint
 * position changes. (Curl/spread depend on joint rotation; because the synthetic
 * test hands use identity rotation, we focus the response tests on pinch, which is
 * derived from joint *distance* and therefore works without rotation data.)
 */
class HVFingerShapeTest {

    private fun buildHand(positions: Map<HVJointName, Vec3>, chirality: HVChirality = HVChirality.RIGHT): HVHandInfo {
        val allJoints = HashMap<HVJointName, HVJointInfo>()
        for (name in HVJointName.ALL) {
            val pos = positions.getValue(name)
            val parent = name.parent
            val transform = Mat4.fromBasisTranslation(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, pos)
            val parentPos = parent?.let { positions[it] } ?: Vec3.ZERO
            val toParent = Mat4.fromBasisTranslation(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, pos - parentPos)
            allJoints[name] = HVJointInfo(name, true, transform, toParent)
        }
        return HVHandInfo(chirality, allJoints, Mat4.IDENTITY)
    }

    private fun openHand(): HVHandInfo = buildHand(
        mapOf(
            HVJointName.WRIST to Vec3(0f, 0f, 0f),
            HVJointName.THUMB_KNUCKLE to Vec3(0.03f, 0.01f, 0.02f),
            HVJointName.THUMB_INTERMEDIATE_BASE to Vec3(0.06f, 0.03f, 0.03f),
            HVJointName.THUMB_INTERMEDIATE_TIP to Vec3(0.08f, 0.05f, 0.035f),
            HVJointName.THUMB_TIP to Vec3(0.09f, 0.07f, 0.04f),
            HVJointName.INDEX_METACARPAL to Vec3(0.04f, 0.01f, 0.03f),
            HVJointName.INDEX_KNUCKLE to Vec3(0.05f, 0.05f, 0.04f),
            HVJointName.INDEX_INTERMEDIATE_BASE to Vec3(0.05f, 0.08f, 0.04f),
            HVJointName.INDEX_INTERMEDIATE_TIP to Vec3(0.05f, 0.11f, 0.04f),
            HVJointName.INDEX_TIP to Vec3(0.05f, 0.14f, 0.04f),
            HVJointName.MIDDLE_METACARPAL to Vec3(0.02f, 0.01f, 0.03f),
            HVJointName.MIDDLE_KNUCKLE to Vec3(0.02f, 0.05f, 0.04f),
            HVJointName.MIDDLE_INTERMEDIATE_BASE to Vec3(0.02f, 0.085f, 0.04f),
            HVJointName.MIDDLE_INTERMEDIATE_TIP to Vec3(0.02f, 0.12f, 0.04f),
            HVJointName.MIDDLE_TIP to Vec3(0.02f, 0.155f, 0.04f),
            HVJointName.RING_METACARPAL to Vec3(0f, 0.01f, 0.03f),
            HVJointName.RING_KNUCKLE to Vec3(0f, 0.05f, 0.04f),
            HVJointName.RING_INTERMEDIATE_BASE to Vec3(0f, 0.08f, 0.04f),
            HVJointName.RING_INTERMEDIATE_TIP to Vec3(0f, 0.11f, 0.04f),
            HVJointName.RING_TIP to Vec3(0f, 0.14f, 0.04f),
            HVJointName.LITTLE_METACARPAL to Vec3(-0.03f, 0.01f, 0.03f),
            HVJointName.LITTLE_KNUCKLE to Vec3(-0.04f, 0.045f, 0.04f),
            HVJointName.LITTLE_INTERMEDIATE_BASE to Vec3(-0.04f, 0.07f, 0.04f),
            HVJointName.LITTLE_INTERMEDIATE_TIP to Vec3(-0.04f, 0.095f, 0.04f),
            HVJointName.LITTLE_TIP to Vec3(-0.04f, 0.12f, 0.04f),
            HVJointName.FOREARM_WRIST to Vec3(0f, 0f, 0f),
            HVJointName.FOREARM_ARM to Vec3(0f, -0.15f, 0f),
        )
    )

    @Test
    fun fromJoints_producesFiniteScalars() {
        val hand = openHand()
        for (finger in HVJointOfFinger.FIVE_FINGERS) {
            val shape = HVFingerShape.fromJoints(finger, hand.allJoints)
            assertTrue("baseCurl NaN for $finger", shape.baseCurl.isFinite())
            assertTrue("tipCurl NaN for $finger", shape.tipCurl.isFinite())
            assertTrue("fullCurl out of range for $finger", shape.fullCurl in 0f..1f)
            assertTrue("baseCurl out of range for $finger", shape.baseCurl in 0f..1f)
            assertTrue("tipCurl out of range for $finger", shape.tipCurl in 0f..1f)
            // pinch present for non-thumb, null for thumb
            if (finger == HVJointOfFinger.THUMB) {
                assertEquals(null, shape.pinch)
            } else {
                assertTrue("pinch should be non-null for $finger", shape.pinch != null)
                assertTrue("pinch out of range for $finger", shape.pinch!! in 0f..1f)
            }
        }
    }

    @Test
    fun littleFinger_hasNullSpread() {
        val hand = openHand()
        val little = HVFingerShape.fromJoints(HVJointOfFinger.LITTLE_FINGER, hand.allJoints)
        assertEquals(null, little.spread)
    }

    @Test
    fun thumb_hasNullPinch_andNonNullSpread() {
        val hand = openHand()
        val thumb = HVFingerShape.fromJoints(HVJointOfFinger.THUMB, hand.allJoints)
        assertEquals(null, thumb.pinch)
        assertTrue("thumb spread should be non-null", thumb.spread != null)
    }

    @Test
    fun pinch_respondsToThumbDistance() {
        // pinch = 1 - clamp((dist - minPinch) / (maxPinch - minPinch)); smaller thumb→tip
        // distance → higher pinch. Move the thumb tip toward the index tip and the
        // index pinch should increase. (pinch depends on positions, not rotation.)
        val hand = openHand()
        val baseline = HVFingerShape.fromJoints(HVJointOfFinger.INDEX_FINGER, hand.allJoints).pinch!!

        val nearThumb = hand.withThumbTip(Vec3(0.052f, 0.139f, 0.04f)) // ~on the index tip
        val near = HVFingerShape.fromJoints(HVJointOfFinger.INDEX_FINGER, nearThumb.allJoints).pinch!!

        assertTrue("pinch should rise as thumb approaches fingertip: baseline=$baseline near=$near",
            near > baseline)
    }

    @Test
    fun spread_isIndependentOfJointTranslation() {
        val hand = openHand()
        fun spreadWithOffset(offset: Vec3): Float {
            val joints = hand.allJoints.mapValues { (name, joint) ->
                val xAxis = when (name) {
                    HVJointName.INDEX_KNUCKLE -> Vec3(0.9848077f, 0f, -0.17364818f)
                    HVJointName.MIDDLE_KNUCKLE -> Vec3(0.9848077f, 0f, 0.17364818f)
                    else -> joint.transform.basisX
                }
                joint.copy(transform = Mat4.fromBasisTranslation(
                    xAxis, joint.transform.basisY, joint.transform.basisZ,
                    joint.transform.translation + offset,
                ))
            }
            return HVFingerShape.fromJoints(
                HVJointOfFinger.INDEX_FINGER,
                joints,
                setOf(HVFingerShape.FingerShapeType.SPREAD),
            ).spread!!
        }

        val local = spreadWithOffset(Vec3.ZERO)
        val shifted = spreadWithOffset(Vec3(10f, -5f, 3f))
        assertTrue("spread should be measurable without clamping: $local", local in 0.1f..0.9f)
        assertEquals(local, shifted, 1e-5f)
    }

    private fun HVHandInfo.withThumbTip(pos: Vec3): HVHandInfo {
        val joints = allJoints.toMutableMap()
        val old = joints.getValue(HVJointName.THUMB_TIP)
        val parentPos = HVJointName.THUMB_TIP.parent?.let { allJoints.getValue(it).position } ?: Vec3.ZERO
        joints[HVJointName.THUMB_TIP] = HVJointInfo(
            old.name, old.isTracked,
            Mat4.fromBasisTranslation(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, pos),
            Mat4.fromBasisTranslation(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, pos - parentPos),
        )
        return HVHandInfo(chirality, joints, transform)
    }
}
