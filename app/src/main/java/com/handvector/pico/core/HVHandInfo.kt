package com.handvector.pico.core

import com.handvector.pico.core.math.Mat4
import com.handvector.pico.core.math.Vec3

/**
 * A static hand pose: chirality + 27 named joints + 27 precomputed unit direction vectors.
 * Ported from HVHandInfo.swift. The matching algorithm works entirely off
 * [internalVectors]; [transform] is only for rendering. (The "26 joints" wording in
 * the Swift source excludes the wrist root from its prose, but JointName.allCases —
 * and therefore the joint count — is 27 including the wrist.)
 */
data class HVHandInfo(
    val chirality: HVChirality,
    /** 26 joints keyed by name. */
    val allJoints: Map<HVJointName, HVJointInfo>,
    /** Wrist root transform (irrelevant to matching; kept for parity / rendering). */
    val transform: Mat4,
) {
    /** The 27 normalized bone-direction vectors, in the exact fixed order. */
    val internalVectors: List<Vec3> = generateVectors(allJoints)

    /** Vector whose bone ends at [name]; index == name.jointIndex. */
    fun vectorEndTo(name: HVJointName): Vec3 = internalVectors[name.jointIndex]

    /** Flip chirality by negating translation columns (port of reversedChirality()). */
    fun reversedChirality(): HVHandInfo {
        val mirrored = allJoints.mapValues { it.value.reversedChirality() }
        // Negate basis columns 0 and 2 (X and Z) of the root transform, keep Y and translation.
        val t = transform.m.copyOf()
        for (i in 0..2) {
            t[0 * 4 + i] = -t[0 * 4 + i] // column 0
            t[2 * 4 + i] = -t[2 * 4 + i] // column 2
        }
        return HVHandInfo(chirality.opposite, mirrored, Mat4(t))
    }

    companion object {
        init {
            // 26 named ARKit joints + 1 (wrist is the root but still in allCases) → 27 total.
            // Matches HandSkeleton.JointName.allCases.count used in the Swift guard.
            require(HVJointName.entries.size == 27) {
                "HVJointName must have exactly 27 entries (got ${HVJointName.entries.size})"
            }
        }

        /**
         * Build the 27 unit direction vectors. The bone direction for a (from → to)
         * pair is computed as:
         *
         *   vec = normalize( from.transformToParent  ∙^dir  to.positionToParent )
         *
         * where ∙^dir means a direction-only matrix multiply (w=0). This re-expresses
         * the child's offset-from-parent in the *grandparent's* local frame, which
         * captures the bend direction independent of the bone's own twist. This is
         * the precision-critical "double-relative" at the heart of HandVector.
         *
         * Order matches HVHandInfo.swift:126-166 exactly.
         */
        private fun generateVectors(joints: Map<HVJointName, HVJointInfo>): List<Vec3> {
            val vectors = ArrayList<Vec3>(27)

            fun get(name: HVJointName): HVJointInfo =
                joints[name] ?: error("missing joint $name")

            // Forearm joints are optional on PICO (no forearm tracking). When absent
            // their bone vectors are left as zero, and matching — which only ever
            // selects finger joints — naturally ignores them. The vector array stays
            // size 27 so vectorEndTo(name) indexing is unchanged.
            val wrist = get(HVJointName.WRIST)
            val forearmArm = joints[HVJointName.FOREARM_ARM]
            val forearmWrist = joints[HVJointName.FOREARM_WRIST]

            val thumbKnuckle = get(HVJointName.THUMB_KNUCKLE)
            val thumbIntermediateBase = get(HVJointName.THUMB_INTERMEDIATE_BASE)
            val thumbIntermediateTip = get(HVJointName.THUMB_INTERMEDIATE_TIP)
            val thumbTip = get(HVJointName.THUMB_TIP)

            val indexMetacarpal = get(HVJointName.INDEX_METACARPAL)
            val indexKnuckle = get(HVJointName.INDEX_KNUCKLE)
            val indexIntermediateBase = get(HVJointName.INDEX_INTERMEDIATE_BASE)
            val indexIntermediateTip = get(HVJointName.INDEX_INTERMEDIATE_TIP)
            val indexTip = get(HVJointName.INDEX_TIP)

            val middleMetacarpal = get(HVJointName.MIDDLE_METACARPAL)
            val middleKnuckle = get(HVJointName.MIDDLE_KNUCKLE)
            val middleIntermediateBase = get(HVJointName.MIDDLE_INTERMEDIATE_BASE)
            val middleIntermediateTip = get(HVJointName.MIDDLE_INTERMEDIATE_TIP)
            val middleTip = get(HVJointName.MIDDLE_TIP)

            val ringMetacarpal = get(HVJointName.RING_METACARPAL)
            val ringKnuckle = get(HVJointName.RING_KNUCKLE)
            val ringIntermediateBase = get(HVJointName.RING_INTERMEDIATE_BASE)
            val ringIntermediateTip = get(HVJointName.RING_INTERMEDIATE_TIP)
            val ringTip = get(HVJointName.RING_TIP)

            val littleMetacarpal = get(HVJointName.LITTLE_METACARPAL)
            val littleKnuckle = get(HVJointName.LITTLE_KNUCKLE)
            val littleIntermediateBase = get(HVJointName.LITTLE_INTERMEDIATE_BASE)
            val littleIntermediateTip = get(HVJointName.LITTLE_INTERMEDIATE_TIP)
            val littleTip = get(HVJointName.LITTLE_TIP)

            fun addVector(from: HVJointInfo, to: HVJointInfo) {
                // Swift: SIMD4(to.positionToParent, 0); vector = (from.transformToParent * p4).xyz
                val v = from.transformToParent.mulDir(to.positionToParent)
                vectors.add(v.normalize())
            }

            /** Append a zero vector to keep index alignment when a forearm joint is absent. */
            fun addZero() { vectors.add(Vec3.ZERO) }

            // Forearm and wrist (index 0). PICO has no forearm → zero when absent.
            if (forearmArm != null) addVector(forearmArm, wrist) else addZero()

            // Thumb
            addVector(wrist, thumbKnuckle)
            addVector(thumbKnuckle, thumbIntermediateBase)
            addVector(thumbIntermediateBase, thumbIntermediateTip)
            addVector(thumbIntermediateTip, thumbTip)

            // Index finger
            addVector(wrist, indexMetacarpal)
            addVector(indexMetacarpal, indexKnuckle)
            addVector(indexKnuckle, indexIntermediateBase)
            addVector(indexIntermediateBase, indexIntermediateTip)
            addVector(indexIntermediateTip, indexTip)

            // Middle finger
            addVector(wrist, middleMetacarpal)
            addVector(middleMetacarpal, middleKnuckle)
            addVector(middleKnuckle, middleIntermediateBase)
            addVector(middleIntermediateBase, middleIntermediateTip)
            addVector(middleIntermediateTip, middleTip)

            // Ring finger
            addVector(wrist, ringMetacarpal)
            addVector(ringMetacarpal, ringKnuckle)
            addVector(ringKnuckle, ringIntermediateBase)
            addVector(ringIntermediateBase, ringIntermediateTip)
            addVector(ringIntermediateTip, ringTip)

            // Little finger
            addVector(wrist, littleMetacarpal)
            addVector(littleMetacarpal, littleKnuckle)
            addVector(littleKnuckle, littleIntermediateBase)
            addVector(littleIntermediateBase, littleIntermediateTip)
            addVector(littleIntermediateTip, littleTip)

            // Forearm vectors (indices 25, 26). PICO has no forearm → zero when absent.
            if (forearmArm != null && forearmWrist != null) {
                addVector(forearmArm, forearmWrist)
                addVector(forearmWrist, forearmArm)
            } else {
                addZero(); addZero()
            }

            require(vectors.size == 27) { "expected 27 vectors, got ${vectors.size}" }
            return vectors
        }
    }
}
