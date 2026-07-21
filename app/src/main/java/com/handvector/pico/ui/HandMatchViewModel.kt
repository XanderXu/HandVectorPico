package com.handvector.pico.ui

import com.handvector.pico.adapter.PicoHandAdapter
import com.handvector.pico.core.HVChirality
import com.handvector.pico.core.HVFingerShape
import com.handvector.pico.core.HVHandInfo
import com.handvector.pico.core.HVJointOfFinger
import com.handvector.pico.core.averageAndEachSimilarities
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingData
import kotlin.math.abs

internal const val MATCH_THRESHOLD = 0.85f

/**
 * Convert a [HandTrackingData] snapshot into a [MatchSnapshot] for the UI. Pure
 * function — no Compose, no SDK lifecycle — so it's testable and can run inside the
 * Stage's per-frame update without allocating providers.
 *
 * Both hands are always computed (the result window shows them side by side). Two
 * modes, selected by [method]:
 *   - [SimilarityMethod.COSINE]: match each hand against the gesture set by bone-vector
 *     cosine similarity, with per-finger breakdown. If [mirror] is on, also compare
 *     against the chirality-flipped version of each target and keep the higher score.
 *   - [SimilarityMethod.FINGER_SHAPE]: parameterize each hand into per-finger
 *     curl/pinch/spread (no gesture matching). ([targets] is ignored.)
 */
fun computeMatch(
    data: HandTrackingData,
    targets: List<GestureTarget>,
    method: SimilarityMethod,
    mirror: Boolean,
    status: String = "",
): MatchSnapshot {
    val left = data.left?.toHV(HVChirality.LEFT)
    val right = data.right?.toHV(HVChirality.RIGHT)
    return MatchSnapshot(
        left = left.toView(targets, method, mirror),
        right = right.toView(targets, method, mirror),
        status = status,
    )
}

private fun HVHandInfo?.toView(
    targets: List<GestureTarget>,
    method: SimilarityMethod,
    mirror: Boolean,
): HandView {
    if (this == null) return HandView(present = false)
    return when (method) {
        SimilarityMethod.FINGER_SHAPE -> HandView(
            present = true,
            fingerShapes = computeFingerShapeRows(),
        )
        SimilarityMethod.COSINE -> HandView(
            present = true,
            scores = computeGestureScores(targets, mirror),
        )
    }
}

/** Per-gesture cosine scores with per-finger breakdown, honoring mirror mode. */
private fun HVHandInfo.computeGestureScores(
    targets: List<GestureTarget>,
    mirror: Boolean,
): List<GestureScore> =
    targets.map { target ->
        // Direct comparison.
        val direct = averageAndEachSimilarities(HVJointOfFinger.FIVE_FINGERS, target.hand)
        // Mirror comparison: flip the target's chirality so a left-stored gesture can
        // match a live right hand (and vice versa). Keep whichever scores higher.
        if (mirror) {
            val mirroredTarget = target.hand.reversedChirality()
            val mirrored = averageAndEachSimilarities(HVJointOfFinger.FIVE_FINGERS, mirroredTarget)
            pickBetter(direct, mirrored, target)
        } else {
            toScore(target, direct)
        }
    }.sortedByDescending { it.score }

/** Keep the result (direct vs mirrored) with the higher average; tag the label. */
private fun HVHandInfo.pickBetter(
    direct: com.handvector.pico.core.MatchResult,
    mirrored: com.handvector.pico.core.MatchResult,
    target: GestureTarget,
): GestureScore {
    val dAvg = abs(direct.average)
    val mAvg = abs(mirrored.average)
    return if (mAvg > dAvg) {
        toScore(target, mirrored).copy(score = mAvg)
    } else {
        toScore(target, direct)
    }
}

private fun HVHandInfo.toScore(
    target: GestureTarget,
    result: com.handvector.pico.core.MatchResult,
): GestureScore {
    val mag = if (result.average.isFinite()) abs(result.average) else 0f
    return GestureScore(
        key = target.key,
        label = target.label,
        score = mag,
        matched = mag >= MATCH_THRESHOLD,
        eachFinger = result.eachFinger.mapKeys { it.key }
            .mapValues { if (it.value.isFinite()) abs(it.value) else 0f },
    )
}

/** Parameterize this hand's five fingers into display rows. */
private fun HVHandInfo.computeFingerShapeRows(): List<FingerShapeRow> =
    HVJointOfFinger.FIVE_FINGERS.map { finger ->
        val s = HVFingerShape.fromJoints(finger, allJoints)
        FingerShapeRow(
            finger = finger,
            baseCurl = s.baseCurl,
            tipCurl = s.tipCurl,
            fullCurl = s.fullCurl,
            pinch = s.pinch,
            spread = s.spread,
        )
    }

private fun HandPose.toHV(chirality: HVChirality): HVHandInfo? =
    PicoHandAdapter.toHVHandInfo(this, chirality)
