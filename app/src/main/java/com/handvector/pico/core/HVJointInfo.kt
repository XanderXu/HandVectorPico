package com.handvector.pico.core

import com.handvector.pico.core.math.Mat4
import com.handvector.pico.core.math.Vec3

/**
 * A single joint's pose data. Ported from HVJointInfo.swift.
 *
 * Two matrices are stored, exactly as in ARKit:
 *   - [transform]           — relative to the hand anchor (wrist). a.k.a.
 *                             ARKit `anchorFromJointTransform`.
 *   - [transformToParent]   — relative to the parent joint. a.k.a. ARKit
 *                             `parentFromJointTransform`.
 *
 * The matching algorithm only reads [transformToParent] (via [positionToParent])
 * and uses [transform] solely for rendering / world-space helpers.
 */
data class HVJointInfo(
    val name: HVJointName,
    val isTracked: Boolean,
    /** Joint → anchor (wrist). */
    val transform: Mat4,
    /** Joint → parent joint. */
    val transformToParent: Mat4,
) {
    /** Position of this joint in anchor space = column 3 of [transform]. */
    val position: Vec3 get() = transform.translation

    /**
     * Position of this joint relative to its parent = column 3 of
     * [transformToParent]. This is the "bone offset" used by the vector generator.
     */
    val positionToParent: Vec3 get() = transformToParent.translation

    /** Chirality mirror: negate the translation column of both matrices. */
    fun reversedChirality(): HVJointInfo = HVJointInfo(
        name = name,
        isTracked = isTracked,
        transform = transform.positionReversed(),
        transformToParent = transformToParent.positionReversed(),
    )
}
