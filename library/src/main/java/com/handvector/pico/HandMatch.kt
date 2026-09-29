package com.handvector.pico

import com.handvector.pico.adapter.PicoHandAdapter
import com.handvector.pico.core.HVChirality
import com.handvector.pico.core.HVFingerShape
import com.handvector.pico.core.HVHandInfo
import com.handvector.pico.core.HVJointOfFinger
import com.handvector.pico.core.averageAndEachSimilarities
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingData

/** Default similarity score above which a gesture counts as "matched". */
public const val MATCH_THRESHOLD: Float = 0.85f

/** Which hand to capture when recording. */
public enum class ActiveHand { LEFT, RIGHT }

/**
 * A uniform gesture target usable by the cosine matcher — either a built-in
 * gesture or a user recording.
 */
public sealed interface GestureTarget {
    public val key: String
    public val label: String
    public val hand: HVHandInfo

    public data class Builtin(override val key: String, override val label: String, override val hand: HVHandInfo) : GestureTarget
    public data class Recorded(override val key: String, override val label: String, override val hand: HVHandInfo) : GestureTarget
}

/** A recorded gesture added at runtime (lives in app memory + optionally on disk). */
public data class RecordedGesture(val key: String, val label: String, val hand: HVHandInfo)

/** Convenience: wrap a [BuiltinGestures.Entry] as a target. */
public fun BuiltinGestures.Entry.asTarget(): GestureTarget.Builtin =
    GestureTarget.Builtin(key, label, hand)

/** Convenience: wrap a [RecordedGesture] as a target. */
public fun RecordedGesture.asTarget(): GestureTarget.Recorded =
    GestureTarget.Recorded(key, label, hand)

/** One gesture's match result with per-finger breakdown. */
public data class GestureScore(
    val key: String,
    val label: String,
    val score: Float,
    val matched: Boolean,
    val eachFinger: Map<HVJointOfFinger, Float> = emptyMap(),
)

/** One finger's shape scalars for display (null where not applicable). */
public data class FingerShapeRow(
    val finger: HVJointOfFinger,
    val baseCurl: Float,
    val tipCurl: Float,
    val fullCurl: Float,
    val pinch: Float?,
    val spread: Float?,
)

/** One hand's view of a match snapshot. */
public data class HandView(
    val present: Boolean = false,
    val scores: List<GestureScore> = emptyList(),
    val fingerShapes: List<FingerShapeRow> = emptyList(),
)

/** A per-frame snapshot: left + right hand views plus a status line. */
public data class MatchSnapshot(
    val left: HandView = HandView(),
    val right: HandView = HandView(),
    val status: String = "",
)

/**
 * Which similarity method to use. Kept here (not in the demo) so the library's
 * [computeMatch] API is self-describing.
 */
public enum class SimilarityMethod(public val label: String, public val hint: String) {
    COSINE("余弦相似度", "匹配内置/录制手势，显示每指分数"),
    FINGER_SHAPE("FingerShape", "显示各指弯曲/捏合/分离度"),
}

/**
 * Convert a [HandTrackingData] snapshot into a [MatchSnapshot] for the UI. Pure
 * function — no Compose, no SDK lifecycle. Both hands are always computed.
 *
 * Two modes:
 *   - [SimilarityMethod.COSINE]: match each hand against the gesture set by bone-vector
 *     cosine similarity, with per-finger breakdown. If [mirror] is on, a target of
 *     the opposite chirality is mirrored before comparison.
 *   - [SimilarityMethod.FINGER_SHAPE]: parameterize each hand into per-finger
 *     curl/pinch/spread (no gesture matching).
 */
public fun computeMatch(
    data: HandTrackingData,
    targets: List<GestureTarget>,
    method: SimilarityMethod,
    mirror: Boolean,
    threshold: Float = MATCH_THRESHOLD,
    status: String = "",
): MatchSnapshot {
    val left = data.left?.toHV(HVChirality.LEFT)
    val right = data.right?.toHV(HVChirality.RIGHT)
    return computeMatchFromHands(left, right, targets, method, mirror, threshold, status)
}

/**
 * Pure, SDK-free overload of [computeMatch] for testing. Takes already-converted
 * [HVHandInfo] hands directly, so unit tests can exercise the mirror/threshold/score
 * logic without constructing PICO SDK types.
 */
@Suppress("unused")
internal fun computeMatchFromHands(
    left: HVHandInfo?,
    right: HVHandInfo?,
    targets: List<GestureTarget>,
    method: SimilarityMethod,
    mirror: Boolean,
    threshold: Float = MATCH_THRESHOLD,
    status: String = "",
): MatchSnapshot = MatchSnapshot(
    left = left.toView(targets, method, mirror, threshold),
    right = right.toView(targets, method, mirror, threshold),
    status = status,
)

private fun HVHandInfo?.toView(
    targets: List<GestureTarget>,
    method: SimilarityMethod,
    mirror: Boolean,
    threshold: Float,
): HandView {
    if (this == null) return HandView(present = false)
    return when (method) {
        SimilarityMethod.FINGER_SHAPE -> HandView(
            present = true,
            fingerShapes = computeFingerShapeRows(),
        )
        SimilarityMethod.COSINE -> HandView(
            present = true,
            scores = computeGestureScores(targets, mirror, threshold),
        )
    }
}

/** Per-gesture cosine scores with per-finger breakdown, honoring mirror mode. */
private fun HVHandInfo.computeGestureScores(
    targets: List<GestureTarget>,
    mirror: Boolean,
    threshold: Float,
): List<GestureScore> =
    targets.map { target ->
        val comparableHand = when {
            chirality == target.hand.chirality -> target.hand
            mirror -> target.hand.reversedChirality()
            else -> null
        }
        if (comparableHand == null) {
            GestureScore(target.key, target.label, score = 0f, matched = false)
        } else {
            val result = averageAndEachSimilarities(HVJointOfFinger.FIVE_FINGERS, comparableHand)
            toScore(target, result, threshold)
        }
    }.sortedByDescending { it.score }

private fun toScore(
    target: GestureTarget,
    result: com.handvector.pico.core.MatchResult,
    threshold: Float,
): GestureScore {
    val score = if (result.average.isFinite()) result.average.coerceIn(0f, 1f) else 0f
    return GestureScore(
        key = target.key,
        label = target.label,
        score = score,
        matched = score >= threshold,
        eachFinger = result.eachFinger.mapValues {
            if (it.value.isFinite()) it.value.coerceIn(0f, 1f) else 0f
        },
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
