package com.handvector.pico.core

/**
 * Groups the 26 joints into logical fingers / regions, matching HVJointOfFinger.swift.
 *
 * Each finger exposes two joint lists:
 *   - [jointGroupNames]            full set of joints belonging to this finger
 *   - [flexibleJointGroupNames]    only the joints that actually curl (the matching
 *                                  default; rigid metacarpals / wrist bones are dropped)
 */
enum class HVJointOfFinger {
    THUMB,
    INDEX_FINGER,
    MIDDLE_FINGER,
    RING_FINGER,
    LITTLE_FINGER,
    METACARPAL,
    FOREARM;

    val jointGroupNames: List<HVJointName>
        get() = when (this) {
            THUMB -> listOf(
                HVJointName.THUMB_KNUCKLE,
                HVJointName.THUMB_INTERMEDIATE_BASE,
                HVJointName.THUMB_INTERMEDIATE_TIP,
                HVJointName.THUMB_TIP,
            )
            INDEX_FINGER -> listOf(
                HVJointName.INDEX_KNUCKLE,
                HVJointName.INDEX_INTERMEDIATE_BASE,
                HVJointName.INDEX_INTERMEDIATE_TIP,
                HVJointName.INDEX_TIP,
            )
            MIDDLE_FINGER -> listOf(
                HVJointName.MIDDLE_KNUCKLE,
                HVJointName.MIDDLE_INTERMEDIATE_BASE,
                HVJointName.MIDDLE_INTERMEDIATE_TIP,
                HVJointName.MIDDLE_TIP,
            )
            RING_FINGER -> listOf(
                HVJointName.RING_KNUCKLE,
                HVJointName.RING_INTERMEDIATE_BASE,
                HVJointName.RING_INTERMEDIATE_TIP,
                HVJointName.RING_TIP,
            )
            LITTLE_FINGER -> listOf(
                HVJointName.LITTLE_KNUCKLE,
                HVJointName.LITTLE_INTERMEDIATE_BASE,
                HVJointName.LITTLE_INTERMEDIATE_TIP,
                HVJointName.LITTLE_TIP,
            )
            METACARPAL -> listOf(
                HVJointName.INDEX_METACARPAL,
                HVJointName.MIDDLE_METACARPAL,
                HVJointName.RING_METACARPAL,
                HVJointName.LITTLE_METACARPAL,
            )
            FOREARM -> listOf(HVJointName.FOREARM_WRIST, HVJointName.FOREARM_ARM)
        }

    /**
     * The curling joints only. For the metacarpal group this is intentionally empty
     * (those bones are rigid), and for the forearm only the extrapolated arm joint.
     * This is the set actually used for matching by default.
     */
    val flexibleJointGroupNames: List<HVJointName>
        get() = when (this) {
            THUMB -> listOf(
                HVJointName.THUMB_INTERMEDIATE_BASE,
                HVJointName.THUMB_INTERMEDIATE_TIP,
                HVJointName.THUMB_TIP,
            )
            INDEX_FINGER -> listOf(
                HVJointName.INDEX_INTERMEDIATE_BASE,
                HVJointName.INDEX_INTERMEDIATE_TIP,
                HVJointName.INDEX_TIP,
            )
            MIDDLE_FINGER -> listOf(
                HVJointName.MIDDLE_INTERMEDIATE_BASE,
                HVJointName.MIDDLE_INTERMEDIATE_TIP,
                HVJointName.MIDDLE_TIP,
            )
            RING_FINGER -> listOf(
                HVJointName.RING_INTERMEDIATE_BASE,
                HVJointName.RING_INTERMEDIATE_TIP,
                HVJointName.RING_TIP,
            )
            LITTLE_FINGER -> listOf(
                HVJointName.LITTLE_INTERMEDIATE_BASE,
                HVJointName.LITTLE_INTERMEDIATE_TIP,
                HVJointName.LITTLE_TIP,
            )
            METACARPAL -> emptyList()
            FOREARM -> listOf(HVJointName.FOREARM_ARM)
        }

    companion object {
        /** The five fingers. Matches Set<HVJointOfFinger>.fiveFingers. */
        val FIVE_FINGERS: Set<HVJointOfFinger> =
            setOf(THUMB, INDEX_FINGER, MIDDLE_FINGER, RING_FINGER, LITTLE_FINGER)

        val FIVE_FINGERS_AND_FOREARM: Set<HVJointOfFinger> = FIVE_FINGERS + FOREARM

        val FIVE_FINGERS_AND_WRIST: Set<HVJointOfFinger> = FIVE_FINGERS + METACARPAL

        val ALL: Set<HVJointOfFinger> = FIVE_FINGERS + METACARPAL + FOREARM
    }
}

/** Helpers mirroring `Set<HVJointOfFinger>` extensions in Swift. Internal: matching only. */
internal fun Set<HVJointOfFinger>.jointGroupNames(): List<HVJointName> =
    HVJointOfFinger.entries.filter { contains(it) }.flatMap { it.jointGroupNames }

internal fun Set<HVJointOfFinger>.flexibleJointGroupNames(): List<HVJointName> =
    HVJointOfFinger.entries.filter { contains(it) }.flatMap { it.flexibleJointGroupNames }
