package com.handvector.pico.core

import com.handvector.pico.core.math.Mat4
import com.handvector.pico.core.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Algorithm-correctness tests for the HandVector port. These don't touch the
 * Android/PICO SDK at all — pure JVM, so they validate the math in isolation.
 *
 * Test data is a hand-crafted hand pose (an "open hand" with all fingers
 * straight, built from plausible joint positions in wrist-relative space) so the
 * tests are self-contained and don't depend on the asset file.
 */
class HVHandInfoMatchTest {

    /**
     * Build a synthetic HVHandInfo representing an open right hand: all five
     * fingers extended straight up from the wrist. Joint positions are chosen in
     * wrist-relative metric space; for matching, only bone *directions* matter, so
     * the exact lengths don't affect the cosine score.
     *
     * Each joint's transform = identity rotation + the joint's position; the
     * parent-relative transform's translation = childPos - parentPos.
     */
    private fun openHand(chirality: HVChirality = HVChirality.RIGHT): HVHandInfo {
        val positions = HashMap<HVJointName, Vec3>()
        positions[HVJointName.WRIST] = Vec3(0f, 0f, 0f)

        // thumb (spreads to the +x side)
        positions[HVJointName.THUMB_KNUCKLE] = Vec3(0.03f, 0.01f, 0.02f)
        positions[HVJointName.THUMB_INTERMEDIATE_BASE] = Vec3(0.06f, 0.03f, 0.03f)
        positions[HVJointName.THUMB_INTERMEDIATE_TIP] = Vec3(0.08f, 0.05f, 0.035f)
        positions[HVJointName.THUMB_TIP] = Vec3(0.09f, 0.07f, 0.04f)

        // fingers extended straight up (+y)
        positions[HVJointName.INDEX_METACARPAL] = Vec3(0.04f, 0.01f, 0.03f)
        positions[HVJointName.INDEX_KNUCKLE] = Vec3(0.05f, 0.05f, 0.04f)
        positions[HVJointName.INDEX_INTERMEDIATE_BASE] = Vec3(0.05f, 0.08f, 0.04f)
        positions[HVJointName.INDEX_INTERMEDIATE_TIP] = Vec3(0.05f, 0.11f, 0.04f)
        positions[HVJointName.INDEX_TIP] = Vec3(0.05f, 0.14f, 0.04f)

        positions[HVJointName.MIDDLE_METACARPAL] = Vec3(0.02f, 0.01f, 0.03f)
        positions[HVJointName.MIDDLE_KNUCKLE] = Vec3(0.02f, 0.05f, 0.04f)
        positions[HVJointName.MIDDLE_INTERMEDIATE_BASE] = Vec3(0.02f, 0.085f, 0.04f)
        positions[HVJointName.MIDDLE_INTERMEDIATE_TIP] = Vec3(0.02f, 0.12f, 0.04f)
        positions[HVJointName.MIDDLE_TIP] = Vec3(0.02f, 0.155f, 0.04f)

        positions[HVJointName.RING_METACARPAL] = Vec3(0f, 0.01f, 0.03f)
        positions[HVJointName.RING_KNUCKLE] = Vec3(0f, 0.05f, 0.04f)
        positions[HVJointName.RING_INTERMEDIATE_BASE] = Vec3(0f, 0.08f, 0.04f)
        positions[HVJointName.RING_INTERMEDIATE_TIP] = Vec3(0f, 0.11f, 0.04f)
        positions[HVJointName.RING_TIP] = Vec3(0f, 0.14f, 0.04f)

        positions[HVJointName.LITTLE_METACARPAL] = Vec3(-0.03f, 0.01f, 0.03f)
        positions[HVJointName.LITTLE_KNUCKLE] = Vec3(-0.04f, 0.045f, 0.04f)
        positions[HVJointName.LITTLE_INTERMEDIATE_BASE] = Vec3(-0.04f, 0.07f, 0.04f)
        positions[HVJointName.LITTLE_INTERMEDIATE_TIP] = Vec3(-0.04f, 0.095f, 0.04f)
        positions[HVJointName.LITTLE_TIP] = Vec3(-0.04f, 0.12f, 0.04f)

        // synthetic forearm: straight down from wrist along -y
        positions[HVJointName.FOREARM_WRIST] = Vec3(0f, 0f, 0f)
        positions[HVJointName.FOREARM_ARM] = Vec3(0f, -0.15f, 0f)

        val allJoints = HashMap<HVJointName, HVJointInfo>()
        for (name in HVJointName.ALL) {
            val pos = positions[name] ?: error("missing position for $name")
            val parent = name.parent
            val transform = Mat4.fromBasisTranslation(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, pos)
            val parentPos = parent?.let { positions[it] } ?: Vec3.ZERO
            val transformToParent = Mat4.fromBasisTranslation(
                Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, pos - parentPos,
            )
            allJoints[name] = HVJointInfo(name, isTracked = true, transform, transformToParent)
        }
        return HVHandInfo(chirality, allJoints, Mat4.IDENTITY)
    }

    @Test
    fun fiveFinger_selfSimilarity_isOne() {
        val hand = openHand()
        // Comparing a hand to itself should yield cosine similarity == 1.0 exactly,
        // because each bone vector dots with itself (unit length → 1).
        val score = hand.similarityFiveFingers(hand)
        assertEquals(1.0f, score, 1e-5f)
    }

    @Test
    fun averageAndEach_allFingersAreOneForSelf() {
        val hand = openHand()
        val result = hand.averageAndEachSimilarities(
            HVJointOfFinger.FIVE_FINGERS, hand,
        )
        assertEquals(1.0f, result.average, 1e-5f)
        for (finger in HVJointOfFinger.FIVE_FINGERS) {
            assertTrue("finger $finger missing", result.eachFinger[finger] != null)
            assertEquals(1.0f, result.eachFinger.getValue(finger), 1e-5f)
        }
    }

    @Test
    fun differentHands_scoreIsWithinRange() {
        val a = openHand(HVChirality.RIGHT)
        val b = openHand(HVChirality.RIGHT)
        // same synthetic pose → all-three-five score within [-1,1]
        val score = a.similarityAll(b)
        assertTrue("score $score should be within [-1,1]", score in -1f..1f)
    }

    @Test
    fun jsonModel_roundTripsThroughString() {
        val hand = openHand()
        val model = HVHandJsonModel.fromHandInfo(name = "test", hand = hand)
        val json = org.json.JSONObject().apply {
            put("name", model.name)
            put("chirality", model.chirality.codableName)
            put("transform", org.json.JSONArray().apply {
                Mat4.toColumnsArray(model.transform).forEach { col ->
                    put(org.json.JSONArray(col))
                }
            })
            put("joints", org.json.JSONArray().apply {
                model.joints.forEach { jm ->
                    put(org.json.JSONObject().apply {
                        put("name", jm.name)
                        put("isTracked", jm.isTracked)
                        put("transform", org.json.JSONArray().apply {
                            Mat4.toColumnsArray(jm.transform).forEach { col ->
                                put(org.json.JSONArray(col))
                            }
                        })
                    })
                }
            })
        }.toString()

        val parsed = HVHandJsonModel.fromJson(json)
        val reloaded = parsed.toHVHandInfo()
        assertNotNull("reloaded hand should not be null", reloaded)
        val reloadedNonNull = reloaded!!
        // reloading the same pose must still match itself at 1.0
        val score = reloadedNonNull.similarityFiveFingers(reloadedNonNull)
        assertEquals(1.0f, score, 1e-4f)
        // and the round-tripped pose should match the original pose well (same directions)
        val cross = hand.similarityFiveFingers(reloadedNonNull)
        assertTrue("cross score after roundtrip = $cross", cross > 0.99f)
    }

    @Test
    fun lenientParser_stripsTrailingCommas() {
        val messy = """{"a": 1, "b": [1, 2, 3,], "c": {"x": 1,},}"""
        val cleaned = HVHandJsonModel.parseJsonLenient(messy)
        val obj = org.json.JSONObject(cleaned)
        assertEquals(1, obj.getInt("a"))
        assertEquals(3, obj.getJSONArray("b").length())
        assertEquals(1, obj.getJSONObject("c").getInt("x"))
    }

    @Test
    fun jsonModel_preservesControlCharactersAndTrailingCommaText() {
        val name = "line\n\ttab\u0001 \"quote\" \\ slash"
        val description = "literal, } and , ] stay here"
        val jointName = "joint\r\n\b\u000c"
        val model = HVHandJsonModel.fromHandInfo(name, openHand(), description).let { source ->
            source.copy(joints = source.joints.toMutableList().apply {
                this[0] = this[0].copy(name = jointName)
            })
        }

        val parsed = HVHandJsonModel.fromJson(model.toJsonString())
        assertEquals(name, parsed.name)
        assertEquals(description, parsed.description)
        assertEquals(jointName, parsed.joints[0].name)
    }

    @Test
    fun lenientParser_keepsCommaCloserSequencesInsideStrings() {
        val json = """{"text":"keep, } and , ] and escaped quote \" , ]", "values":[1,],}"""
        val obj = org.json.JSONObject(HVHandJsonModel.parseJsonLenient(json))
        assertEquals("keep, } and , ] and escaped quote \" , ]", obj.getString("text"))
        assertEquals(1, obj.getJSONArray("values").length())
    }
}
