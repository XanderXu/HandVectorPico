package com.handvector.pico.ui

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.handvector.pico.ActiveHand
import com.handvector.pico.GestureTarget
import com.handvector.pico.MatchSnapshot
import com.handvector.pico.RecordedGesture
import com.handvector.pico.SimilarityMethod
import com.handvector.pico.asTarget

/**
 * Cross-container shared state for the demo app. PICO spatial apps split UI across a
 * default window, a Stage, and companion windows; they can't share Compose state via
 * the usual composition tree. Instead the Stage writes per-frame results here and the
 * result window reads them — all via [androidx.compose.runtime.mutableStateOf].
 *
 * The actual matching algorithm lives in the `library` module ([com.handvector.pico.computeMatch]);
 * this object only holds UI-facing config and the latest snapshot.
 */
object MatchStore {

    /** Which similarity algorithm to use. */
    val method: MutableState<SimilarityMethod> = mutableStateOf(SimilarityMethod.COSINE)

    /**
     * Mirror matching. When on, the cosine matcher also compares against the
     * chirality-flipped version of each target gesture and keeps the higher score.
     */
    val mirrorMode: MutableState<Boolean> = mutableStateOf(true)

    /** Which hand to record when the user hits "record". */
    val recordHand: MutableState<ActiveHand> = mutableStateOf(ActiveHand.RIGHT)

    /** Show/hide the joint cube visualization in the Stage. */
    val cubesVisible: MutableState<Boolean> = mutableStateOf(true)

    /** Match threshold in [0,1]; a gesture is "matched" when similarity ≥ this. */
    val matchThreshold: MutableState<Float> = mutableStateOf(0.85f)

    /** Latest per-frame snapshot, written by the Stage. */
    val snapshot: MutableState<MatchSnapshot> = mutableStateOf(MatchSnapshot())

    /** Pending record request from the result window; the Stage consumes it. */
    val recordRequested: MutableState<Boolean> = mutableStateOf(false)

    /** The JSON string of the most recent recording, for the "view JSON" window. */
    val lastRecordedJson: MutableState<String?> = mutableStateOf(null)

    /** The filename (without extension) of the most recent recording, for persistence. */
    val lastRecordedName: MutableState<String?> = mutableStateOf(null)

    /** Built-in gesture targets, populated once at startup. */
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
