package com.handvector.pico.core

import com.handvector.pico.core.math.Vec3

/**
 * Cosine-similarity matching. Because [HVHandInfo.internalVectors] are pre-normalized
 * to unit length, cosine similarity reduces to a plain dot product, averaged over
 * the selected joints. Range: [-1, 1].
 *
 *   +1 = same pose, same chirality
 *   -1 = same pose, opposite chirality
 *    0 = unrelated (orthogonal)
 *
 * Ported from HVHandInfo+CosineSimilary.swift. (Swift used `of:`/`to:` parameter
 * labels; Kotlin reserves `of`, so the parameters are named [fingers]/[other] and
 * the labels are dropped at call sites.)
 */

/** Average cosine similarity over the given finger set. The primary entry point. */
fun HVHandInfo.similarity(
    fingers: Set<HVJointOfFinger>,
    other: HVHandInfo,
    flexibleJointOnly: Boolean = true,
): Float {
    val names = if (flexibleJointOnly) fingers.flexibleJointGroupNames() else fingers.jointGroupNames()
    if (names.isEmpty()) return 0f
    var sum = 0f
    for (name in names) {
        sum += Vec3.dot(other.vectorEndTo(name), this.vectorEndTo(name))
    }
    return sum / names.size
}

/** Single-finger convenience overload. */
fun HVHandInfo.similarity(
    finger: HVJointOfFinger,
    other: HVHandInfo,
    flexibleJointOnly: Boolean = true,
): Float = similarity(setOf(finger), other, flexibleJointOnly)

/** Convenience: five-finger match (the demo default). */
fun HVHandInfo.similarityFiveFingers(other: HVHandInfo): Float =
    similarity(HVJointOfFinger.FIVE_FINGERS, other, flexibleJointOnly = true)

/** Convenience: match against all joints. */
fun HVHandInfo.similarityAll(other: HVHandInfo, flexibleJointOnly: Boolean = true): Float =
    similarity(HVJointOfFinger.ALL, other, flexibleJointOnly)

/**
 * Average similarity plus a per-finger breakdown. Returns the overall average and a
 * map from each finger to its own average similarity (useful for UI: "thumb 0.9,
 * index 0.3").
 */
fun HVHandInfo.averageAndEachSimilarities(
    fingers: Set<HVJointOfFinger>,
    other: HVHandInfo,
    flexibleJointOnly: Boolean = true,
): MatchResult {
    val eachFinger = LinkedHashMap<HVJointOfFinger, Float>()
    var jointTotal = 0f
    var jointCount = 0
    for (finger in fingers) {
        val names = if (flexibleJointOnly) finger.flexibleJointGroupNames else finger.jointGroupNames
        if (names.isEmpty()) continue
        var fingerSum = 0f
        for (name in names) {
            fingerSum += Vec3.dot(other.vectorEndTo(name), this.vectorEndTo(name))
        }
        eachFinger[finger] = fingerSum / names.size
        jointTotal += fingerSum
        jointCount += names.size
    }
    val average = if (jointCount == 0) 0f else jointTotal / jointCount
    return MatchResult(average, eachFinger)
}

/** Result of a multi-finger match: overall average + per-finger average. */
data class MatchResult(
    val average: Float,
    val eachFinger: Map<HVJointOfFinger, Float>,
)
