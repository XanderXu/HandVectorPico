package com.handvector.pico.ui

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.handvector.pico.core.HVHandInfo

/**
 * Cross-container shared state. PICO spatial apps split UI across a default window,
 * a Stage, and companion windows; they can't share Compose state via the usual
 * composition tree. Instead the Stage writes per-frame results here and the result
 * window reads them — all via [androidx.compose.runtime.mutableStateOf], which is
 * observable across containers.
 *
 * Config flows the other way: the result window writes [config] (method, hand) and
 * the Stage reads it next frame.
 */
object MatchStore {

    /** Which similarity algorithm to use. */
    val method: MutableState<SimilarityMethod> = mutableStateOf(SimilarityMethod.COSINE)

    /** Which hand drives the scores shown in the result window. */
    val activeHand: MutableState<ActiveHand> = mutableStateOf(ActiveHand.RIGHT)

    /** Latest per-frame snapshot, written by the Stage. */
    val snapshot: MutableState<MatchSnapshot> = mutableStateOf(MatchSnapshot())

    /**
     * Pending record request. The result window sets [recordRequested] to true;
     * the Stage observes it, captures the current hand, runs the countdown, and
     * adds the result via [addRecordedGesture].
     */
    val recordRequested: MutableState<Boolean> = mutableStateOf(false)

    /** Built-in gesture targets, populated once by [BuiltinGestures.load]. */
    internal val builtinTargets: MutableState<List<GestureTarget>> = mutableStateOf(emptyList())

    /** Recorded gesture targets added at runtime. */
    internal val recordedTargets: MutableState<List<GestureTarget>> = mutableStateOf(emptyList())

    /** Add a freshly recorded gesture so the next frame's matching includes it. */
    fun addRecordedGesture(gesture: RecordedGesture) {
        recordedTargets.value = recordedTargets.value + gesture.asTarget()
    }

    /** The full active gesture set (built-ins + recordings). */
    fun targets(): List<GestureTarget> = builtinTargets.value + recordedTargets.value
}

/** Which similarity algorithm to use for matching. */
enum class SimilarityMethod(val label: String, val hint: String) {
    /** Match against the 8 emoji gestures by bone-vector cosine similarity. */
    COSINE("余弦相似度", "匹配 8 个内置手势"),

    /** Parameterize the live hand into per-finger curl/pinch/spread (no gesture matching). */
    FINGER_SHAPE("手指形状", "显示各指弯曲/分离度"),
}

/** A recorded gesture added at runtime (lives in app memory + optionally on disk). */
data class RecordedGesture(val key: String, val label: String, val hand: HVHandInfo)

/**
 * A per-frame snapshot, consumed by the result window. Carries two alternative views
 * of the tracked hand:
 *   - [scores]: gesture-match scores (cosine mode)
 *   - [fingerShapes]: per-finger curl/pinch/spread scalars (finger-shape mode)
 * Only the view matching the current [MatchStore.method] is populated each frame;
 * the other is left empty to save work.
 */
data class MatchSnapshot(
    val leftPresent: Boolean = false,
    val rightPresent: Boolean = false,
    /** Per-gesture scores for the tracked hand, sorted high→low. Score ∈ [0,1]. Cosine mode only. */
    val scores: List<GestureScore> = emptyList(),
    /** Per-finger shape scalars for the tracked hand. Finger-shape mode only. */
    val fingerShapes: List<FingerShapeRow> = emptyList(),
    /** Status line for the result window (e.g. recording countdown). */
    val status: String = "",
)

/**
 * One finger's shape scalars for display. Each scalar is in [0,1] (null where not
 * applicable: pinch for thumb, spread for little finger).
 */
data class FingerShapeRow(
    val finger: String,
    val baseCurl: Float,
    val tipCurl: Float,
    val fullCurl: Float,
    val pinch: Float?,
    val spread: Float?,
)
