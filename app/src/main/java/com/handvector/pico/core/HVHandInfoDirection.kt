package com.handvector.pico.core

import com.handvector.pico.core.math.Vec3

/**
 * World-space direction helpers, ported from HVHandInfo+Direction.swift. These read
 * the wrist-root [HVHandInfo.transform] columns and sign-flip by chirality (left vs
 * right hand), giving convenient palm/finger/thumb directions for "point at" style
 * interactions. They're not part of the matching algorithm.
 *
 * Note: the signs here assume the wrist transform's columns follow ARKit's
 * convention (col0 = fingers-extended axis, col1 = palm normal, col2 = thumb
 * axis). [PicoHandAdapter] rebuilds that convention from positions, so these are
 * valid on PICO too.
 */
val HVHandInfo.fingersExtendedDirection: Vec3
    get() = if (chirality == HVChirality.LEFT) transform.basisX else -transform.basisX

val HVHandInfo.thumbExtendedDirection: Vec3
    get() = if (chirality == HVChirality.LEFT) -transform.basisZ else transform.basisZ

val HVHandInfo.palmDirection: Vec3
    get() = if (chirality == HVChirality.LEFT) transform.basisY else -transform.basisY

/**
 * The world-space position of a finger's tip and the knuckle→tip direction.
 * Ported from fingerPositionDirection(of:).
 */
fun HVHandInfo.fingerPositionDirection(
    finger: HVJointOfFinger,
): FingerPositionDirection {
    val tipName = finger.jointGroupNames.last()
    val knuckleName = finger.jointGroupNames.first()
    val tipLocal = allJoints[tipName]?.position ?: Vec3.ZERO
    val back = if (chirality == HVChirality.LEFT) Vec3(1f, 0f, 0f) else Vec3(-1f, 0f, 0f)
    val knuckleLocal = allJoints[knuckleName]?.position ?: back
    val tipWorld = transform.mulPoint(tipLocal)
    val knuckleWorld = transform.mulPoint(knuckleLocal)
    val dir = tipWorld - knuckleWorld
    return FingerPositionDirection(position = tipWorld, direction = dir.normalize().takeIf { it.length() > 1e-6f } ?: Vec3.ZERO)
}

data class FingerPositionDirection(val position: Vec3, val direction: Vec3)

private operator fun Vec3.unaryMinus() = Vec3(-x, -y, -z)
