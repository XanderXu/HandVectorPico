package com.handvector.pico.ui

import android.content.Context
import com.handvector.pico.core.HVHandInfo
import com.handvector.pico.core.HVHandJsonModel
import java.io.IOException

/**
 * Loads and caches the 8 built-in gestures from `assets/BuiltinHand.json` (the same
 * file shipped with the original HandVector Swift library). Call [load] once from
 * the UI layer; the parsed [HVHandInfo] objects are immutable and reused every
 * frame for matching.
 */
object BuiltinGestures {

    /** A gesture key (often an emoji) paired with its display name and parsed pose. */
    data class Entry(val key: String, val label: String, val hand: HVHandInfo)

    private const val ASSET_NAME = "BuiltinHand.json"

    @Volatile private var cached: List<Entry>? = null

    /**
     * Load (and cache) the built-in gestures. Also publishes them to [MatchStore] as
     * targets so the Stage matches against them. Returns the display entries on
     * failure returns an empty list rather than throwing, so the UI can still render.
     */
    fun load(context: Context): List<Entry> {
        cached?.let { return it }
        val entries = try {
            context.assets.open(ASSET_NAME).use { stream ->
                HVHandJsonModel.fromJsonDict(stream).mapNotNull { (key, model) ->
                    val hand = model.toHVHandInfo() ?: return@mapNotNull null
                    val label = model.name.ifBlank { key }
                    Entry(key = key, label = label, hand = hand)
                }
            }
        } catch (e: IOException) {
            emptyList()
        }
        cached = entries
        // Publish as matching targets for the Stage.
        MatchStore.builtinTargets.value = entries.map { it.asTarget() }
        // Also reload any gestures the user recorded in a previous session.
        RecordedGestureStore.loadAll(context)
        return entries
    }
}
