package com.handvector.pico

import android.content.Context
import com.handvector.pico.core.HVHandInfo
import com.handvector.pico.core.HVHandJsonModel
import java.io.IOException

/**
 * Loads and caches the 8 built-in gestures from `assets/BuiltinHand.json` (the same
 * file shipped with the original HandVector Swift library). Pure loader — call [load]
 * once to get the parsed [Entry] list; the caller (the demo app) decides what to do
 * with them (e.g. register as match targets).
 */
public object BuiltinGestures {

    /** A gesture key (often an emoji) paired with its display name and parsed pose. */
    public data class Entry(val key: String, val label: String, val hand: HVHandInfo)

    private const val ASSET_NAME = "BuiltinHand.json"

    @Volatile private var cached: List<Entry>? = null

    /**
     * Load (and cache) the built-in gestures from the app's assets. Returns an empty
     * list on failure rather than throwing, so the UI can still render.
     */
    public fun load(context: Context): List<Entry> {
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
        return entries
    }
}
