package com.handvector.pico.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Loads the real BuiltinHand.json (the same file shipped with the original
 * HandVector Swift library) from test resources and verifies the Kotlin port can
 * parse it and produce well-formed HVHandInfo objects.
 */
class BuiltinHandJsonTest {

    private fun loadDict(): Map<String, HVHandJsonModel> {
        val res = javaClass.classLoader!!.getResourceAsStream("BuiltinHand.json")
        assertNotNull("BuiltinHand.json test resource missing", res)
        return HVHandJsonModel.fromJsonDict(res)
    }

    @Test
    fun loadsAllEightGestures() {
        val dict = loadDict()
        // 8 gestures: 👆 ✌️ ✋ 👌 ✊ 🤘 🤙 🫱🏿‍🫲🏻
        assertEquals(8, dict.size)
        assertTrue("point gesture missing", dict.keys.any { it.contains("\uD83D\uDC46") }) // 👆
    }

    @Test
    fun eachGestureConvertsToHVHandInfoWithAllJoints() {
        val dict = loadDict()
        for ((key, model) in dict) {
            val hand = model.toHVHandInfo()
            assertNotNull("gesture $key converted to null", hand)
            val handNonNull = hand!!
            assertEquals(
                "gesture $key should have all ${HVJointName.ALL.size} joints",
                HVJointName.ALL.size,
                handNonNull.allJoints.size,
            )
            // 27 vectors generated
            assertEquals(27, handNonNull.internalVectors.size)
        }
    }

    @Test
    fun builtinGesture_selfSimilarity_isHigh() {
        // A loaded pose compared against itself must be ~1.0 (every bone vector
        // dots with itself). This validates the full parse → matrices → vectors →
        // similarity pipeline end to end.
        val dict = loadDict()
        val anyKey = dict.keys.first()
        val hand = dict.getValue(anyKey).toHVHandInfo()!!
        val score = hand.similarityFiveFingers(hand)
        assertEquals(1.0f, score, 1e-3f)
    }

    @Test
    fun builtinGestures_areMutuallyDissimilar() {
        // Sanity: different gestures should not score 1.0 against each other.
        val dict = loadDict()
        val hands = dict.mapValues { it.value.toHVHandInfo()!! }
        val keys = dict.keys.toList()
        var checked = 0
        for (i in keys.indices) {
            for (j in i + 1 until keys.size) {
                val a = hands.getValue(keys[i])
                val b = hands.getValue(keys[j])
                val score = a.similarityFiveFingers(b)
                assertTrue(
                    "gestures ${keys[i]} vs ${keys[j]} score $score (should be < 0.99)",
                    score < 0.99f,
                )
                checked++
            }
        }
        assertTrue("should have compared at least one pair", checked > 0)
    }
}
