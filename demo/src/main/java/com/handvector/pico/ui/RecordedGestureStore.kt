package com.handvector.pico.ui

import android.content.Context
import com.handvector.pico.RecordedGesture
import com.handvector.pico.core.HVHandJsonModel
import java.io.File

/**
 * Persists user-recorded gestures to the app's internal storage so they survive app
 * restarts. Each recording is one JSON file named `<name>.json` under [dir], using
 * either the Vision Pro-compatible or PICO-native single-pose schema.
 *
 * - [save] writes one recording (called after a successful record).
 * - [loadAll] reads every `*.json` recording back into [MatchStore.recordedTargets].
 *   Those targets remain excluded from normal matching by default.
 */
object RecordedGestureStore {

    private const val DIR_NAME = "recorded_gestures"

    private fun dir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { mkdirs() }

    /** Persist a recording's JSON. [name] is used as the filename (sanitized). */
    fun save(context: Context, name: String, json: String) {
        val safeName = name.ifBlank { "recorded_${System.currentTimeMillis()}" }
        runCatching {
            File(dir(context), "$safeName.json").writeText(json, Charsets.UTF_8)
        }
    }

    /** Load every persisted recording and register it with [MatchStore]. */
    fun loadAll(context: Context) {
        val d = dir(context)
        val files = d.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return
        for (f in files) {
            val text = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            val model = runCatching { HVHandJsonModel.fromJson(text) }.getOrNull() ?: continue
            val hand = model.toHVHandInfo() ?: continue
            val label = model.name.ifBlank { f.nameWithoutExtension }
            MatchStore.addRecordedGesture(RecordedGesture(key = "★", label = label, hand = hand))
        }
    }
}
