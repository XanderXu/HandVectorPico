package com.handvector.pico.core

/**
 * The hand joints modelled after ARKit's HandSkeleton.JointName: 25 finger/thumb
 * joints + the wrist root + 2 synthetic forearm joints = 27 entries. Each carries:
 *   - [jointIndex]      the canonical 0..26 index used to index the 27-vector array
 *   - [parent]          the parent joint (null for the wrist root)
 *   - [codableName]     the exact string key used in BuiltinHand.json
 *
 * Ported verbatim from HandAnchor+Extensions.swift (jointIndex / parentName / NameCodingKey).
 */
enum class HVJointName(
    val jointIndex: Int,
    val parent: HVJointName?,
    val codableName: String,
) {
    WRIST(0, null, "wrist"),

    THUMB_KNUCKLE(1, WRIST, "thumbKnuckle"),
    THUMB_INTERMEDIATE_BASE(2, THUMB_KNUCKLE, "thumbIntermediateBase"),
    THUMB_INTERMEDIATE_TIP(3, THUMB_INTERMEDIATE_BASE, "thumbIntermediateTip"),
    THUMB_TIP(4, THUMB_INTERMEDIATE_TIP, "thumbTip"),

    INDEX_METACARPAL(5, WRIST, "indexFingerMetacarpal"),
    INDEX_KNUCKLE(6, INDEX_METACARPAL, "indexFingerKnuckle"),
    INDEX_INTERMEDIATE_BASE(7, INDEX_KNUCKLE, "indexFingerIntermediateBase"),
    INDEX_INTERMEDIATE_TIP(8, INDEX_INTERMEDIATE_BASE, "indexFingerIntermediateTip"),
    INDEX_TIP(9, INDEX_INTERMEDIATE_TIP, "indexFingerTip"),

    MIDDLE_METACARPAL(10, WRIST, "middleFingerMetacarpal"),
    MIDDLE_KNUCKLE(11, MIDDLE_METACARPAL, "middleFingerKnuckle"),
    MIDDLE_INTERMEDIATE_BASE(12, MIDDLE_KNUCKLE, "middleFingerIntermediateBase"),
    MIDDLE_INTERMEDIATE_TIP(13, MIDDLE_INTERMEDIATE_BASE, "middleFingerIntermediateTip"),
    MIDDLE_TIP(14, MIDDLE_INTERMEDIATE_TIP, "middleFingerTip"),

    RING_METACARPAL(15, WRIST, "ringFingerMetacarpal"),
    RING_KNUCKLE(16, RING_METACARPAL, "ringFingerKnuckle"),
    RING_INTERMEDIATE_BASE(17, RING_KNUCKLE, "ringFingerIntermediateBase"),
    RING_INTERMEDIATE_TIP(18, RING_INTERMEDIATE_BASE, "ringFingerIntermediateTip"),
    RING_TIP(19, RING_INTERMEDIATE_TIP, "ringFingerTip"),

    LITTLE_METACARPAL(20, WRIST, "littleFingerMetacarpal"),
    LITTLE_KNUCKLE(21, LITTLE_METACARPAL, "littleFingerKnuckle"),
    LITTLE_INTERMEDIATE_BASE(22, LITTLE_KNUCKLE, "littleFingerIntermediateBase"),
    LITTLE_INTERMEDIATE_TIP(23, LITTLE_INTERMEDIATE_BASE, "littleFingerIntermediateTip"),
    LITTLE_TIP(24, LITTLE_INTERMEDIATE_TIP, "littleFingerTip"),

    FOREARM_WRIST(25, WRIST, "forearmWrist"),
    FOREARM_ARM(26, FOREARM_WRIST, "forearmArm"),
    ;

    companion object {
        /** Lookup by the JSON string key. */
        fun fromCodableName(name: String): HVJointName? =
            entries.firstOrNull { it.codableName == name }

        /** All 26 joints in canonical index order (a.k.a. HandSkeleton.JointName.allCases). */
        val ALL: List<HVJointName> = entries
    }
}
