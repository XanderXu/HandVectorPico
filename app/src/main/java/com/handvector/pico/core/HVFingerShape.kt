package com.handvector.pico.core

import com.handvector.pico.core.math.Mat4
import com.handvector.pico.core.math.Vec3
import kotlin.math.atan2
import kotlin.math.PI
import kotlin.math.abs

/**
 * Parameterizes a single finger into up to 5 scalars in [0,1], mirroring Unity XRHands
 * and HandVector's HVFingerShape.swift. Unlike [similarity] (cosine over bone vectors),
 * this models each finger's *shape* (curl/pinch/spread), which is easier to tune and
 * reason about but lower precision.
 *
 * Ported from HVFingerShape.swift.
 *
 * @param finger which finger this describes
 * @param types  which scalar types to compute (bit-set; defaults to all)
 * @param baseCurl  root-joint curl, [0,1]
 * @param tipCurl   upper-joint curl, [0,1] (average of two joints for non-thumb)
 * @param fullCurl  (baseCurl + tipCurl) / 2
 * @param pinch     thumb-tip-to-fingertip distance as [0,1] (null for thumb)
 * @param spread    horizontal angle to the next-outer finger as [0,1] (null for little)
 */
data class HVFingerShape(
    val finger: HVJointOfFinger,
    val types: Set<FingerShapeType>,
    val baseCurl: Float,
    val tipCurl: Float,
    val fullCurl: Float,
    val pinch: Float?,
    val spread: Float?,
) {
    /** Which shape scalars to compute. Bit-flag-style values (like the Swift enum). */
    enum class FingerShapeType(val mask: Int) {
        BASE_CURL(1),
        TIP_CURL(2),
        FULL_CURL(4),
        PINCH(8),
        SPREAD(16);

        companion object {
            val ALL: Set<FingerShapeType> = setOf(BASE_CURL, TIP_CURL, FULL_CURL, PINCH, SPREAD)
        }
    }

    companion object {
        /**
         * Compute the finger shape from a hand's joints.
         *
         * @param finger which finger
         * @param joints the hand's full joint map
         * @param types  which scalars to compute (default all)
         */
        fun fromJoints(
            finger: HVJointOfFinger,
            joints: Map<HVJointName, HVJointInfo>,
            types: Set<FingerShapeType> = FingerShapeType.ALL,
        ): HVFingerShape {
            val config = finger.fingerShapeConfiguration()
            var baseCurl = 0f
            var tipCurl = 0f
            var fullCurl = 0f
            var pinch: Float? = null
            var spread: Float? = null

            val group = finger.jointGroupNames

            if (finger == HVJointOfFinger.THUMB) {
                if (FingerShapeType.BASE_CURL in types) {
                    val joint = joints.getValue(group[1])
                    val xAxis = joint.transformToParent.basisX
                    val angle = atan2(xAxis.y, xAxis.x).toFloat() / PI.toFloat() * 180f
                    baseCurl = linearInterpolate(config.minBaseCurl, config.maxBaseCurl, angle)
                }
                if (FingerShapeType.TIP_CURL in types) {
                    val joint = joints.getValue(group[2])
                    val xAxis = joint.transformToParent.basisX
                    val angle = atan2(xAxis.y, xAxis.x).toFloat() / PI.toFloat() * 180f
                    tipCurl = linearInterpolate(config.minTipCurl1, config.maxTipCurl1, angle)
                }
                if (FingerShapeType.FULL_CURL in types) {
                    fullCurl = (baseCurl + tipCurl) / 2f
                }
                if (FingerShapeType.SPREAD in types) {
                    val joint = joints.getValue(group[1])
                    val xAxis = joint.transform.basisX
                    val angle = -atan2(xAxis.z, xAxis.x).toFloat() / PI.toFloat() * 180f
                    spread = linearInterpolate(config.minSpread, config.maxSpread, angle)
                }
            } else {
                if (FingerShapeType.BASE_CURL in types) {
                    val joint = joints.getValue(group[0])
                    val xAxis = joint.transformToParent.basisX
                    val angle = atan2(xAxis.y, xAxis.x).toFloat() / PI.toFloat() * 180f
                    baseCurl = linearInterpolate(config.minBaseCurl, config.maxBaseCurl, angle)
                }
                if (FingerShapeType.TIP_CURL in types) {
                    val j1 = joints.getValue(group[1])
                    val x1 = j1.transformToParent.basisX
                    val a1 = atan2(x1.y, x1.x).toFloat() / PI.toFloat() * 180f
                    val tc1 = linearInterpolate(config.minTipCurl1, config.maxTipCurl1, a1)

                    val j2 = joints.getValue(group[2])
                    val x2 = j2.transformToParent.basisX
                    val a2 = atan2(x2.y, x2.x).toFloat() / PI.toFloat() * 180f
                    val tc2 = linearInterpolate(config.minTipCurl2, config.maxTipCurl2, a2)
                    tipCurl = (tc1 + tc2) / 2f
                }
                if (FingerShapeType.FULL_CURL in types) {
                    fullCurl = (baseCurl + tipCurl) / 2f
                }
                if (FingerShapeType.PINCH in types) {
                    val thumbTip = joints.getValue(HVJointName.THUMB_TIP)
                    val fingerTip = joints.getValue(group.last())
                    val distance = (thumbTip.position - fingerTip.position).length()
                    // Note inverted bounds: larger distance → smaller pinch.
                    pinch = linearInterpolate(config.maxPinchDistance, config.minPinchDistance, distance)
                }
                if (FingerShapeType.SPREAD in types && finger != HVJointOfFinger.LITTLE_FINGER) {
                    val neighbour = finger.nextNeighbourFinger() ?: HVJointOfFinger.INDEX_FINGER
                    val j1 = joints.getValue(group[0])
                    val j2 = joints.getValue(neighbour.jointGroupNames[0])
                    val xAxis1 = j1.transform.basisX
                    val xAxis2 = j2.transform.basisX

                    val xAxis = (xAxis1 + xAxis2).normalize()
                    val zAxis = (j1.transform.basisZ + j2.transform.basisZ).normalize()
                    val yAxis = zAxis.cross(xAxis)
                    val p = (j1.transform.translation + j2.transform.translation) / 2f

                    // Build a frame matrix and express each x-axis in it, then keep only
                    // the horizontal (x,z) components to measure the spread angle.
                    val invFrame = Mat4.fromBasisTranslation(xAxis, yAxis, zAxis, p).inverse()
                    val xAxis1R = invFrame.mulPoint(Vec3(xAxis1.x, xAxis1.y, xAxis1.z))
                    val xAxis2R = invFrame.mulPoint(Vec3(xAxis2.x, xAxis2.y, xAxis2.z))
                    val a1 = atan2(xAxis1R.z, xAxis1R.x).toFloat() / PI.toFloat() * 180f
                    val a2 = atan2(xAxis2R.z, xAxis2R.x).toFloat() / PI.toFloat() * 180f
                    val angle = a2 - a1
                    spread = linearInterpolate(config.minSpread, config.maxSpread, angle)
                }
            }

            return HVFingerShape(finger, types, baseCurl, tipCurl, fullCurl, pinch, spread)
        }

        /** Remap value from [lower, upper] to [0,1], clamped. Matches Swift linearInterpolate. */
        internal fun linearInterpolate(lower: Float, upper: Float, value: Float): Float {
            if (abs(upper - lower) < 1e-8f) return 0f
            val p = (value - lower) / (upper - lower)
            return p.coerceIn(0f, 1f)
        }
    }
}

/** Per-finger calibration constants (degrees / meters). Ported from FingerShapeConfiguration. */
internal data class FingerShapeConfiguration(
    val maxBaseCurl: Float,
    val maxTipCurl1: Float,
    val maxTipCurl2: Float,
    val maxPinchDistance: Float,
    val maxSpread: Float,
    val minBaseCurl: Float,
    val minTipCurl1: Float,
    val minTipCurl2: Float,
    val minPinchDistance: Float,
    val minSpread: Float,
)

/** The configuration for each finger, matching HVFingerShape.swift's static configs. */
internal fun HVJointOfFinger.fingerShapeConfiguration(): FingerShapeConfiguration = when (this) {
    HVJointOfFinger.THUMB -> FingerShapeConfiguration(
        maxBaseCurl = 55f, maxTipCurl1 = 55f, maxTipCurl2 = 0f,
        maxPinchDistance = 0f, maxSpread = 40f,
        minBaseCurl = 5f, minTipCurl1 = -15f, minTipCurl2 = 0f,
        minPinchDistance = 0f, minSpread = 0f,
    )
    HVJointOfFinger.INDEX_FINGER -> FingerShapeConfiguration(
        maxBaseCurl = 70f, maxTipCurl1 = 100f, maxTipCurl2 = 60f,
        maxPinchDistance = 0.05f, maxSpread = 35f,
        minBaseCurl = -5f, minTipCurl1 = 0f, minTipCurl2 = 0f,
        minPinchDistance = 0.008f, minSpread = 0f,
    )
    HVJointOfFinger.MIDDLE_FINGER -> FingerShapeConfiguration(
        maxBaseCurl = 75f, maxTipCurl1 = 100f, maxTipCurl2 = 70f,
        maxPinchDistance = 0.05f, maxSpread = 25f,
        minBaseCurl = -5f, minTipCurl1 = 0f, minTipCurl2 = 0f,
        minPinchDistance = 0.008f, minSpread = 0f,
    )
    HVJointOfFinger.RING_FINGER -> FingerShapeConfiguration(
        maxBaseCurl = 80f, maxTipCurl1 = 100f, maxTipCurl2 = 70f,
        maxPinchDistance = 0.05f, maxSpread = 30f,
        minBaseCurl = -5f, minTipCurl1 = 0f, minTipCurl2 = 0f,
        minPinchDistance = 0.015f, minSpread = 0f,
    )
    HVJointOfFinger.LITTLE_FINGER -> FingerShapeConfiguration(
        maxBaseCurl = 80f, maxTipCurl1 = 85f, maxTipCurl2 = 80f,
        maxPinchDistance = 0.05f, maxSpread = 0f,
        minBaseCurl = -5f, minTipCurl1 = 0f, minTipCurl2 = 0f,
        minPinchDistance = 0.015f, minSpread = 0f,
    )
    else -> HVJointOfFinger.INDEX_FINGER.fingerShapeConfiguration()
}

/** Thumb→Index→Middle→Ring→Little→null, matching nextNeighbourFinger. */
internal fun HVJointOfFinger.nextNeighbourFinger(): HVJointOfFinger? = when (this) {
    HVJointOfFinger.THUMB -> HVJointOfFinger.INDEX_FINGER
    HVJointOfFinger.INDEX_FINGER -> HVJointOfFinger.MIDDLE_FINGER
    HVJointOfFinger.MIDDLE_FINGER -> HVJointOfFinger.RING_FINGER
    HVJointOfFinger.RING_FINGER -> HVJointOfFinger.LITTLE_FINGER
    HVJointOfFinger.LITTLE_FINGER -> null
    else -> null
}

/**
 * Convenience entry point mirroring HandVector's `HVHandInfo.calculateFingerShape(...)`.
 * Parameterizes one finger of this hand into its shape scalars.
 */
fun HVHandInfo.calculateFingerShape(
    finger: HVJointOfFinger,
    types: Set<HVFingerShape.FingerShapeType> = HVFingerShape.FingerShapeType.ALL,
): HVFingerShape = HVFingerShape.fromJoints(finger, allJoints, types)
