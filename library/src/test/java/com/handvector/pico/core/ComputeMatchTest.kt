package com.handvector.pico.core

import com.handvector.pico.GestureTarget
import com.handvector.pico.MatchSnapshot
import com.handvector.pico.MATCH_THRESHOLD
import com.handvector.pico.SimilarityMethod
import com.handvector.pico.computeMatchFromHands
import com.handvector.pico.core.math.Mat4
import com.handvector.pico.core.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for [computeMatchFromHands] — the SDK-free core of the matching pipeline.
 * Covers mirror mode, threshold behavior, FingerShape mode, and empty-targets edge
 * cases, which the public [com.handvector.pico.computeMatch] delegates to.
 */
class ComputeMatchTest {

    /** Build a synthetic straight-finger hand; same scheme as HVHandInfoMatchTest. */
    private fun openHand(chirality: HVChirality): HVHandInfo {
        val positions = HashMap<HVJointName, Vec3>()
        positions[HVJointName.WRIST] = Vec3(0f, 0f, 0f)
        positions[HVJointName.THUMB_KNUCKLE] = Vec3(0.03f, 0.01f, 0.02f)
        positions[HVJointName.THUMB_INTERMEDIATE_BASE] = Vec3(0.06f, 0.03f, 0.03f)
        positions[HVJointName.THUMB_INTERMEDIATE_TIP] = Vec3(0.08f, 0.05f, 0.035f)
        positions[HVJointName.THUMB_TIP] = Vec3(0.09f, 0.07f, 0.04f)
        positions[HVJointName.INDEX_METACARPAL] = Vec3(0.04f, 0.01f, 0.03f)
        positions[HVJointName.INDEX_KNUCKLE] = Vec3(0.05f, 0.05f, 0.04f)
        positions[HVJointName.INDEX_INTERMEDIATE_BASE] = Vec3(0.05f, 0.08f, 0.04f)
        positions[HVJointName.INDEX_INTERMEDIATE_TIP] = Vec3(0.05f, 0.11f, 0.04f)
        positions[HVJointName.INDEX_TIP] = Vec3(0.05f, 0.14f, 0.04f)
        positions[HVJointName.MIDDLE_METACARPAL] = Vec3(0.02f, 0.01f, 0.03f)
        positions[HVJointName.MIDDLE_KNUCKLE] = Vec3(0.02f, 0.05f, 0.04f)
        positions[HVJointName.MIDDLE_INTERMEDIATE_BASE] = Vec3(0.02f, 0.085f, 0.04f)
        positions[HVJointName.MIDDLE_INTERMEDIATE_TIP] = Vec3(0.02f, 0.12f, 0.04f)
        positions[HVJointName.MIDDLE_TIP] = Vec3(0.02f, 0.155f, 0.04f)
        positions[HVJointName.RING_METACARPAL] = Vec3(0f, 0.01f, 0.03f)
        positions[HVJointName.RING_KNUCKLE] = Vec3(0f, 0.05f, 0.04f)
        positions[HVJointName.RING_INTERMEDIATE_BASE] = Vec3(0f, 0.08f, 0.04f)
        positions[HVJointName.RING_INTERMEDIATE_TIP] = Vec3(0f, 0.11f, 0.04f)
        positions[HVJointName.RING_TIP] = Vec3(0f, 0.14f, 0.04f)
        positions[HVJointName.LITTLE_METACARPAL] = Vec3(-0.03f, 0.01f, 0.03f)
        positions[HVJointName.LITTLE_KNUCKLE] = Vec3(-0.04f, 0.045f, 0.04f)
        positions[HVJointName.LITTLE_INTERMEDIATE_BASE] = Vec3(-0.04f, 0.07f, 0.04f)
        positions[HVJointName.LITTLE_INTERMEDIATE_TIP] = Vec3(-0.04f, 0.095f, 0.04f)
        positions[HVJointName.LITTLE_TIP] = Vec3(-0.04f, 0.12f, 0.04f)

        val allJoints = HashMap<HVJointName, HVJointInfo>()
        for (name in HVJointName.ALL) {
            val pos = positions[name] ?: continue
            val parent = name.parent
            val transform = Mat4.fromBasisTranslation(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, pos)
            val parentPos = parent?.let { positions[it] } ?: Vec3.ZERO
            val toParent = Mat4.fromBasisTranslation(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, pos - parentPos)
            allJoints[name] = HVJointInfo(name, true, transform, toParent)
        }
        return HVHandInfo(chirality, allJoints, Mat4.IDENTITY)
    }

    private val leftTarget = GestureTarget.Builtin("L", "left-gesture", openHand(HVChirality.LEFT))

    @Test
    fun selfMatch_scoresOne() {
        val hand = openHand(HVChirality.LEFT)
        val snap = computeMatchFromHands(
            left = hand, right = null,
            targets = listOf(leftTarget),
            method = SimilarityMethod.COSINE,
            mirror = false,
        )
        // Same hand vs itself → score ~1.0, matched true.
        assertTrue("left present", snap.left.present)
        assertFalse("right absent", snap.right.present)
        assertEquals(1, snap.left.scores.size)
        assertEquals(1.0f, snap.left.scores[0].score, 1e-4f)
        assertTrue("should be matched", snap.left.scores[0].matched)
    }

    @Test
    fun mirrorMode_onlyAllowsOppositeHandWhenEnabled() {
        val rightHand = leftTarget.hand.reversedChirality()
        val direct = computeMatchFromHands(
            left = null, right = rightHand,
            targets = listOf(leftTarget),
            method = SimilarityMethod.COSINE,
            mirror = false,
        )
        val mirrored = computeMatchFromHands(
            left = null, right = rightHand,
            targets = listOf(leftTarget),
            method = SimilarityMethod.COSINE,
            mirror = true,
        )
        val directScore = direct.right.scores[0].score
        val mirrorScore = mirrored.right.scores[0].score
        assertEquals(0f, directScore, 0f)
        assertFalse(direct.right.scores[0].matched)
        assertEquals(1f, mirrorScore, 1e-4f)
        assertTrue(mirrored.right.scores[0].matched)
        mirrored.right.scores[0].eachFinger.values.forEach { score ->
            assertEquals(1f, score, 1e-4f)
        }
    }

    @Test
    fun mirrorMode_keepsSameHandMatch() {
        val hand = leftTarget.hand
        val snap = computeMatchFromHands(
            left = hand, right = null,
            targets = listOf(leftTarget),
            method = SimilarityMethod.COSINE,
            mirror = true,
        )
        assertEquals(1f, snap.left.scores[0].score, 1e-4f)
        assertTrue(snap.left.scores[0].matched)
    }

    @Test
    fun negativeCosineDoesNotBecomePositiveDisplayScore() {
        val inverted = leftTarget.hand.reversedChirality().copy(chirality = HVChirality.LEFT)
        val snap = computeMatchFromHands(
            left = inverted, right = null,
            targets = listOf(leftTarget),
            method = SimilarityMethod.COSINE,
            mirror = false,
        )
        assertEquals(0f, snap.left.scores[0].score, 0f)
        assertFalse(snap.left.scores[0].matched)
        snap.left.scores[0].eachFinger.values.forEach { score ->
            assertEquals(0f, score, 0f)
        }
    }

    @Test
    fun threshold_controlsMatchedFlag() {
        val hand = openHand(HVChirality.LEFT)
        // Score is ~1.0 against itself; set threshold above it → not matched.
        val strict = computeMatchFromHands(
            left = hand, right = null,
            targets = listOf(leftTarget),
            method = SimilarityMethod.COSINE,
            mirror = false,
            threshold = 1.5f, // impossible to reach
        )
        assertEquals(1.0f, strict.left.scores[0].score, 1e-4f)
        assertFalse("score below threshold should not be matched", strict.left.scores[0].matched)

        // Loose threshold → matched.
        val loose = computeMatchFromHands(
            left = hand, right = null,
            targets = listOf(leftTarget),
            method = SimilarityMethod.COSINE,
            mirror = false,
            threshold = 0.5f,
        )
        assertTrue("score above threshold should be matched", loose.left.scores[0].matched)
    }

    @Test
    fun defaultThresholdIs0_85() {
        assertEquals(0.85f, MATCH_THRESHOLD, 0f)
    }

    @Test
    fun fingerShapeMode_producesFiveRowsAndIgnoresTargets() {
        val hand = openHand(HVChirality.LEFT)
        val snap = computeMatchFromHands(
            left = hand, right = null,
            targets = emptyList(), // ignored in finger-shape mode
            method = SimilarityMethod.FINGER_SHAPE,
            mirror = false,
        )
        assertTrue(snap.left.present)
        assertEquals(5, snap.left.fingerShapes.size) // 5 fingers
        assertTrue("scores should be empty in finger-shape mode", snap.left.scores.isEmpty())
    }

    @Test
    fun emptyTargets_cosineReturnsEmptyScores() {
        val hand = openHand(HVChirality.LEFT)
        val snap = computeMatchFromHands(
            left = hand, right = null,
            targets = emptyList(),
            method = SimilarityMethod.COSINE,
            mirror = false,
        )
        assertTrue(snap.left.present)
        assertTrue("no targets → no scores", snap.left.scores.isEmpty())
    }

    @Test
    fun nullHands_absentViews() {
        val snap: MatchSnapshot = computeMatchFromHands(
            left = null, right = null,
            targets = listOf(leftTarget),
            method = SimilarityMethod.COSINE,
            mirror = true,
        )
        assertFalse(snap.left.present)
        assertFalse(snap.right.present)
    }
}
