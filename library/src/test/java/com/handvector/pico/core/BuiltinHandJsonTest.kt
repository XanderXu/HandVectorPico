package com.handvector.pico.core

import com.handvector.pico.adapter.PicoHandAdapter
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Loads the real BuiltinHand.json (the same file shipped with the original
 * HandVector Swift library) from the shipped asset and verifies the Kotlin port can
 * parse it and produce well-formed HVHandInfo objects.
 */
class BuiltinHandJsonTest {

    private fun loadDict(): Map<String, HVHandJsonModel> {
        val res = javaClass.classLoader!!.getResourceAsStream("BuiltinHand.json")
        assertNotNull("BuiltinHand.json production asset missing", res)
        return HVHandJsonModel.fromJsonDict(res)
    }

    private fun picoPoseFrom(hand: HVHandInfo): HandPose {
        val rotation = Quat()
        val wristPosition = hand.allJoints.getValue(HVJointName.WRIST).transform.translation
        val joints = mutableListOf(
            HandJoint(
                Vector3(wristPosition.x, wristPosition.y, wristPosition.z),
                rotation,
                HandJoint.Index.PALM,
            )
        )
        val picoFingerJoints = HandJoint.Index.entries.drop(1)
        for ((hvName, picoName) in HVJointName.ALL.take(25).zip(picoFingerJoints)) {
            val p = hand.allJoints.getValue(hvName).transform.translation
            joints += HandJoint(Vector3(p.x, p.y, p.z), rotation, picoName)
        }
        return HandPose(joints)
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
            assertEquals("gesture $key should be detected as Vision Pro JSON", HVHandJsonFormat.VISION_PRO, model.format)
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
    fun picoNativePose_canBeRecordedAndReloaded() {
        val source = loadDict().values.first().toHVHandInfo()!!
        val picoJoints = source.allJoints - setOf(
            HVJointName.FOREARM_WRIST,
            HVJointName.FOREARM_ARM,
        )
        val picoHand = HVHandInfo(source.chirality, picoJoints, source.transform)
        val pose = picoPoseFrom(picoHand)
        val expected = PicoHandAdapter.toHVHandInfo(pose, picoHand.chirality)!!

        val recorded = HVHandJsonModel.fromPicoHandPose(
            name = "pico-recording",
            pose = pose,
            chirality = picoHand.chirality,
        )

        assertEquals(HVHandJsonFormat.PICO, recorded.format)
        assertEquals(26, recorded.joints.size)
        assertEquals(HandJoint.Index.entries.map { it.name }, recorded.joints.map { it.name })
        // Identity native PICO rotations stay identity (Z is the native bone axis),
        // rather than being rewritten to HandVector's X-along-bone joint basis.
        assertEquals(
            com.handvector.pico.core.math.Vec3.UNIT_Z,
            recorded.joints.first { it.name == HandJoint.Index.INDEX_PROXIMAL.name }.transform.basisZ,
        )

        val parsed = HVHandJsonModel.fromJson(recorded.toJsonString().byteInputStream())
        assertEquals(recorded, parsed)
        assertEquals(HVHandJsonFormat.PICO, parsed.format)

        val reloaded = parsed.toHVHandInfo()
        assertNotNull("PICO-native recording should reload", reloaded)
        assertEquals(expected.allJoints.keys, reloaded!!.allJoints.keys)
        assertEquals(1.0f, reloaded.similarityFiveFingers(reloaded), 1e-3f)
        assertEquals(1.0f, expected.similarityFiveFingers(reloaded), 1e-3f)

        val converted = parsed.toVisionProModel()
        assertNotNull("PICO recording should convert to Vision Pro JSON", converted)
        assertEquals(HVHandJsonFormat.VISION_PRO, converted!!.format)
        assertEquals(27, converted.joints.size)
        val convertedHand = converted.toHVHandInfo()
        assertNotNull("converted Vision Pro JSON should import", convertedHand)
        assertEquals(27, convertedHand!!.allJoints.size)
        assertEquals(1.0f, expected.similarityFiveFingers(convertedHand), 1e-3f)
    }

    @Test
    fun legacyPicoRecordingWith25VisionNamedJoints_stillImports() {
        val source = loadDict().values.first().toHVHandInfo()!!
        val joints = HVJointName.ALL.mapNotNull { name ->
            if (name == HVJointName.FOREARM_WRIST || name == HVJointName.FOREARM_ARM) {
                return@mapNotNull null
            }
            val joint = source.allJoints.getValue(name)
            HVJointJsonModel(name.codableName, joint.isTracked, joint.transform)
        }
        val legacy = HVHandJsonModel(
            name = "legacy-pico-recording",
            chirality = source.chirality,
            transform = source.transform,
            joints = joints,
        )

        val parsed = HVHandJsonModel.fromJson(legacy.toJsonString())
        assertEquals(HVHandJsonFormat.VISION_PRO, parsed.format)
        val restored = parsed.toHVHandInfo()
        assertNotNull("existing 25-joint recordings must remain readable", restored)
        assertEquals(25, restored!!.allJoints.size)
        assertEquals(1.0f, source.similarityFiveFingers(restored), 1e-3f)
    }

    @Test
    fun picoPose_defaultsToVisionProJsonWithSyntheticForearm() {
        val source = loadDict().values.first().toHVHandInfo()!!
        val picoJoints = source.allJoints - setOf(
            HVJointName.FOREARM_WRIST,
            HVJointName.FOREARM_ARM,
        )
        val picoHand = HVHandInfo(source.chirality, picoJoints, source.transform)

        // No format argument: Vision Pro compatibility must remain the default.
        val recorded = HVHandJsonModel.fromHandInfo("vision-recording", picoHand)

        assertEquals(HVHandJsonFormat.VISION_PRO, recorded.format)
        assertEquals(27, recorded.joints.size)
        val byName = recorded.joints.associateBy { it.name }

        // All real PICO joints retain the ARKit-style transforms rebuilt by the adapter.
        for ((name, joint) in picoJoints) {
            assertEquals(joint.transform, byName.getValue(name.codableName).transform)
        }

        val wrist = picoJoints.getValue(HVJointName.WRIST).transform
        val middle = picoJoints.getValue(HVJointName.MIDDLE_KNUCKLE).transform
        val forearmWrist = byName.getValue(HVJointName.FOREARM_WRIST.codableName)
        val forearmArm = byName.getValue(HVJointName.FOREARM_ARM.codableName)
        assertTrue(!forearmWrist.isTracked)
        assertTrue(!forearmArm.isTracked)
        assertEquals(wrist.basisX * -1f, forearmWrist.transform.basisX)
        assertEquals(wrist.basisY, forearmWrist.transform.basisY)
        assertEquals(wrist.basisZ * -1f, forearmWrist.transform.basisZ)
        assertEquals(wrist.translation, forearmWrist.transform.translation)
        assertEquals(
            wrist.translation * 3f - middle.translation * 2f,
            forearmArm.transform.translation,
        )

        val parsed = HVHandJsonModel.fromJson(recorded.toJsonString())
        assertEquals(recorded, parsed)
        val reloaded = parsed.toHVHandInfo()
        assertNotNull("Vision Pro recording should import with all 27 joints", reloaded)
        assertEquals(27, reloaded!!.allJoints.size)
        assertEquals(1.0f, reloaded.similarityFiveFingers(reloaded), 1e-3f)
        assertEquals(1.0f, picoHand.similarityFiveFingers(reloaded), 1e-3f)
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
