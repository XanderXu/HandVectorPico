package com.handvector.pico.ui

import com.handvector.pico.core.HVChirality
import com.handvector.pico.core.HVFingerShape
import com.handvector.pico.core.HVHandInfo
import com.handvector.pico.core.HVJointOfFinger
import com.handvector.pico.core.similarityFiveFingers
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingData
import kotlin.math.abs

/** A single gesture's label and its live match score in [0,1], with a matched flag. */
data class GestureScore(val key: String, val label: String, val score: Float, val matched: Boolean)

/** Which hand drives the scores shown in the UI. */
enum class ActiveHand { LEFT, RIGHT, AUTO }

internal const val MATCH_THRESHOLD = 0.85f

/** A uniform gesture target usable by either similarity method. */
sealed interface GestureTarget {
    val key: String
    val label: String
    val hand: HVHandInfo

    data class Builtin(override val key: String, override val label: String, override val hand: HVHandInfo) : GestureTarget
    data class Recorded(override val key: String, override val label: String, override val hand: HVHandInfo) : GestureTarget
}

/** Convenience: wrap a [BuiltinGestures.Entry] as a target. */
fun BuiltinGestures.Entry.asTarget(): GestureTarget.Builtin =
    GestureTarget.Builtin(key, label, hand)

/** Convenience: wrap a [RecordedGesture] as a target. */
fun RecordedGesture.asTarget(): GestureTarget.Recorded =
    GestureTarget.Recorded(key, label, hand)

/**
 * Convert a [HandTrackingData] snapshot into a [MatchSnapshot] for the UI. Pure
 * function — no Compose, no SDK lifecycle — so it's testable and can be called from
 * inside the Stage's per-frame update without allocating providers.
 *
 * Two modes, selected by [method]:
 *   - [SimilarityMethod.COSINE]: match the tracked hand against [targets] (the 8
 *     emoji gestures + any recordings) via bone-vector cosine similarity. Fills
 *     [MatchSnapshot.scores].
 *   - [SimilarityMethod.FINGER_SHAPE]: don't match gestures at all — instead
 *     parameterize the live hand into per-finger curl/pinch/spread scalars for
 *     display. Fills [MatchSnapshot.fingerShapes]. ([targets] is ignored.)
 *
 * @param status optional status line passed through to the snapshot
 */
fun computeMatch(
    data: HandTrackingData,
    targets: List<GestureTarget>,
    method: SimilarityMethod,
    activeHand: ActiveHand,
    status: String = "",
): MatchSnapshot {
    val left = data.left?.toHV(HVChirality.LEFT)
    val right = data.right?.toHV(HVChirality.RIGHT)
    val hand = when (activeHand) {
        ActiveHand.LEFT -> left
        ActiveHand.RIGHT -> right
        ActiveHand.AUTO -> chooseBetterPresentHand(left, right, targets, method)
    }

    val scores: List<GestureScore>
    val fingerShapes: List<FingerShapeRow>
    if (method == SimilarityMethod.FINGER_SHAPE) {
        scores = emptyList()
        fingerShapes = if (hand != null) hand.computeFingerShapeRows() else emptyList()
    } else {
        fingerShapes = emptyList()
        scores = if (hand != null) {
            targets.map { g ->
                val raw = hand.similarityFiveFingers(g.hand)
                val mag = if (raw.isFinite()) abs(raw) else 0f
                GestureScore(g.key, g.label, mag, mag >= MATCH_THRESHOLD)
            }.sortedByDescending { it.score }
        } else {
            targets.map { g -> GestureScore(g.key, g.label, 0f, false) }
        }
    }
    return MatchSnapshot(
        leftPresent = left != null,
        rightPresent = right != null,
        scores = scores,
        fingerShapes = fingerShapes,
        status = status,
    )
}

/** Parameterize this hand's five fingers into display rows. */
private fun HVHandInfo.computeFingerShapeRows(): List<FingerShapeRow> =
    HVJointOfFinger.FIVE_FINGERS.map { finger ->
        val s = HVFingerShape.fromJoints(finger, allJoints)
        FingerShapeRow(
            finger = fingerLabel(finger),
            baseCurl = s.baseCurl,
            tipCurl = s.tipCurl,
            fullCurl = s.fullCurl,
            pinch = s.pinch,
            spread = s.spread,
        )
    }

private fun fingerLabel(finger: HVJointOfFinger): String = when (finger) {
    HVJointOfFinger.THUMB -> "拇指"
    HVJointOfFinger.INDEX_FINGER -> "食指"
    HVJointOfFinger.MIDDLE_FINGER -> "中指"
    HVJointOfFinger.RING_FINGER -> "无名指"
    HVJointOfFinger.LITTLE_FINGER -> "小指"
    else -> ""
}

/**
 * For AUTO hand mode, pick whichever present hand has the higher best-match score
 * against the gesture set (cosine mode). In finger-shape mode this falls back to
 * the right hand if present, else left — there's no gesture set to compare against.
 */
private fun chooseBetterPresentHand(
    left: HVHandInfo?,
    right: HVHandInfo?,
    targets: List<GestureTarget>,
    method: SimilarityMethod,
): HVHandInfo? {
    if (left == null) return right
    if (right == null) return left
    if (method == SimilarityMethod.FINGER_SHAPE) return right
    val leftBest = targets.maxOfOrNull { g -> abs(left.similarityFiveFingers(g.hand)) } ?: 0f
    val rightBest = targets.maxOfOrNull { g -> abs(right.similarityFiveFingers(g.hand)) } ?: 0f
    return if (rightBest > leftBest) right else left
}

private fun HandPose.toHV(chirality: HVChirality): HVHandInfo? =
    com.handvector.pico.adapter.PicoHandAdapter.toHVHandInfo(this, chirality)
