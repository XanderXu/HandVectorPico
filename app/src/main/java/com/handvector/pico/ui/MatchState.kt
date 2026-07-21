package com.handvector.pico.ui

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.handvector.pico.core.HVHandInfo
import com.handvector.pico.core.HVJointOfFinger

/**
 * Cross-container shared state. PICO spatial apps split UI across a default window,
 * a Stage, and companion windows; they can't share Compose state via the usual
 * composition tree. Instead the Stage writes per-frame results here and the result
 * window reads them — all via [androidx.compose.runtime.mutableStateOf], which is
 * observable across containers.
 *
 * Config flows the other way: the result window writes config (method, mirror,
 * record hand) and the Stage reads it next frame.
 */
object MatchStore {

    /** Which similarity algorithm to use. */
    val method: MutableState<SimilarityMethod> = mutableStateOf(SimilarityMethod.COSINE)

    /**
     * Mirror matching. When on, the cosine matcher also compares against the
     * chirality-flipped version of each target gesture and keeps the higher score —
     * so a live left hand can match a right-hand-stored built-in gesture (and vice
     * versa). Built-in gestures are all stored as left hands, so this is the way to
     * match them with the user's right hand.
     */
    val mirrorMode: MutableState<Boolean> = mutableStateOf(true)

    /**
     * Which hand to record when the user hits "record". (Display is always both
     * hands side by side; this only picks the capture source.)
     */
    val recordHand: MutableState<ActiveHand> = mutableStateOf(ActiveHand.RIGHT)

    /** Latest per-frame snapshot, written by the Stage. */
    val snapshot: MutableState<MatchSnapshot> = mutableStateOf(MatchSnapshot())

    /**
     * Pending record request. The result window sets [recordRequested] to true;
     * the Stage observes it, captures the current hand, runs the countdown, and
     * stores the result.
     */
    val recordRequested: MutableState<Boolean> = mutableStateOf(false)

    /** The JSON string of the most recent recording, for the "view JSON" window. */
    val lastRecordedJson: MutableState<String?> = mutableStateOf(null)

    /** The filename (without extension) of the most recent recording, for persistence. */
    val lastRecordedName: MutableState<String?> = mutableStateOf(null)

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

/** Which similarity algorithm to use. */
enum class SimilarityMethod(val label: String, val hint: String) {
    /** Match against the gesture set by bone-vector cosine similarity. */
    COSINE("余弦相似度", "匹配内置/录制手势，显示每指分数"),

    /** Parameterize the live hand into per-finger curl/pinch/spread (no gesture matching). */
    FINGER_SHAPE("FingerShape", "显示各指弯曲/捏合/分离度"),
}

/** A recorded gesture added at runtime (lives in app memory + optionally on disk). */
data class RecordedGesture(val key: String, val label: String, val hand: HVHandInfo)

/**
 * One hand's view of a match snapshot. Carries both alternative representations so
 * the UI can switch methods without recomputing; only the one matching the current
 * [MatchStore.method] is populated each frame.
 */
data class HandView(
    val present: Boolean = false,
    /** Cosine mode: per-gesture scores (with per-finger breakdown), sorted high→low. */
    val scores: List<GestureScore> = emptyList(),
    /** Finger-shape mode: per-finger curl/pinch/spread scalars. */
    val fingerShapes: List<FingerShapeRow> = emptyList(),
)

/** A per-frame snapshot: left + right hand views side by side, plus a status line. */
data class MatchSnapshot(
    val left: HandView = HandView(),
    val right: HandView = HandView(),
    val status: String = "",
)

/**
 * One gesture's match result. [score] is the overall cosine similarity in [0,1]
 * (absolute value, possibly mirrored); [eachFinger] breaks it down per finger for
 * the expandable UI rows.
 */
data class GestureScore(
    val key: String,
    val label: String,
    val score: Float,
    val matched: Boolean,
    val eachFinger: Map<HVJointOfFinger, Float> = emptyMap(),
)

/** Which hand to capture when recording. */
enum class ActiveHand { LEFT, RIGHT }

/**
 * One finger's shape scalars for display. Each scalar is in [0,1] (null where not
 * applicable: pinch for thumb, spread for little finger).
 */
data class FingerShapeRow(
    val finger: HVJointOfFinger,
    val baseCurl: Float,
    val tipCurl: Float,
    val fullCurl: Float,
    val pinch: Float?,
    val spread: Float?,
)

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
