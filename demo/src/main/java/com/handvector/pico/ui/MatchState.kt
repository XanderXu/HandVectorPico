package com.handvector.pico.ui

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.handvector.pico.ActiveHand
import com.handvector.pico.GestureTarget
import com.handvector.pico.MatchSnapshot
import com.handvector.pico.RecordedGesture
import com.handvector.pico.SimilarityMethod
import com.handvector.pico.asTarget
import com.handvector.pico.core.HVHandInfo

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

    /** Recording countdown/result shown only in the recording window. */
    val recordingStatus: MutableState<String> = mutableStateOf("")

    /** Pending record request from the result window; the Stage consumes it. */
    val recordRequested: MutableState<Boolean> = mutableStateOf(false)

    /** Original PICO JSON string of the most recent recording and persisted source. */
    val lastRecordedJson: MutableState<String?> = mutableStateOf(null)

    /** The filename (without extension) of the most recent recording, for persistence. */
    val lastRecordedName: MutableState<String?> = mutableStateOf(null)

    /** Lazily generated Vision Pro representation of the latest PICO recording. */
    val lastRecordedVisionProJson: MutableState<String?> = mutableStateOf(null)

    /** Which representation the JSON viewer currently shows. */
    val showVisionProJson: MutableState<Boolean> = mutableStateOf(false)

    /** In-memory pose of the latest recording, used only by the explicit verification mode. */
    val lastRecordedHand: MutableState<HVHandInfo?> = mutableStateOf(null)

    /** Whether the dedicated recording page is actively verifying the latest recording. */
    val verificationEnabled: MutableState<Boolean> = mutableStateOf(false)

    /** Live left/right scores against only the latest recording. */
    val verificationSnapshot: MutableState<MatchSnapshot> = mutableStateOf(MatchSnapshot())

    /** Recorded targets stay excluded from normal matching unless explicitly enabled. */
    val includeRecordedTargets: MutableState<Boolean> = mutableStateOf(false)

    /** Built-in gesture targets, populated once at startup. */
    internal val builtinTargets: MutableState<List<GestureTarget>> = mutableStateOf(emptyList())

    /** Recorded gesture targets added at runtime. */
    internal val recordedTargets: MutableState<List<GestureTarget>> = mutableStateOf(emptyList())

    /** Add a freshly recorded gesture so the next frame's matching includes it. */
    fun addRecordedGesture(gesture: RecordedGesture) {
        recordedTargets.value = recordedTargets.value + gesture.asTarget()
    }

    /** Toggle the JSON viewer between the original PICO and converted Vision Pro data. */
    fun setVisionProJsonSelected(selected: Boolean): Boolean {
        if (!selected) {
            showVisionProJson.value = false
            return true
        }
        if (lastRecordedVisionProJson.value == null) {
            val picoJson = lastRecordedJson.value ?: return false
            val converted = runCatching {
                com.handvector.pico.core.HVHandJsonModel.fromJson(picoJson).toVisionProModel()
            }.getOrNull() ?: return false
            lastRecordedVisionProJson.value = converted.toJsonString()
        }
        showVisionProJson.value = true
        return true
    }

    /** Normal matching defaults to built-ins only; recorded targets are opt-in. */
    fun targets(): List<GestureTarget> = builtinTargets.value +
        if (includeRecordedTargets.value) recordedTargets.value else emptyList()
}
