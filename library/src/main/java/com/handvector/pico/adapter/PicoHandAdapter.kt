package com.handvector.pico.adapter

import com.handvector.pico.core.HVChirality
import com.handvector.pico.core.HVHandInfo
import com.handvector.pico.core.HVJointInfo
import com.handvector.pico.core.HVJointName
import com.handvector.pico.core.math.Mat4
import com.handvector.pico.core.math.Vec3
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPose

/**
 * Bridges PICO's hand-tracking data into an [HVHandInfo].
 *
 * ### Why positions, not rotations
 * PICO reports each joint's pose with the bone/ fingertip pointing along the joint's
 * **Z axis**. ARKit (and therefore HandVector's matching + FingerShape curl/spread
 * formulas) expects the bone to point along the joint's **X axis** (`transform.columns.0`).
 * Directly reusing PICO's rotation leaves `basisX` pointing the wrong way, so
 * FingerShape curl — `atan2(xAxis.y, xAxis.x)` — comes out wrong (pinch is unaffected
 * because it only uses joint *distances*).
 *
 * The fix is the same one HandVector uses for MediaPipe landmarks
 * (`VisionSimHands.calculateJointTransform`): **ignore the reported rotation entirely
 * and rebuild each joint's ARKit-style basis from joint positions alone**, with the X
 * axis = direction to the child joint. This also encodes the left/right chirality
 * convention (mirrored X axis) so spread comes out right on both hands.
 */
object PicoHandAdapter {

    fun toHVHandInfo(pose: HandPose, chirality: HVChirality): HVHandInfo? {
        val positions = HashMap<HandJoint.Index, Vec3>()
        for (joint in pose.handJoints) {
            positions[joint.index] = Vec3(joint.position.x, joint.position.y, joint.position.z)
        }
        return toHVHandInfo(positions, chirality)
    }

    /**
     * Convert saved PICO-native joint positions into HandVector's ARKit-style pose.
     * This is also used when importing a PICO JSON recording; native rotations are
     * intentionally not used because HandVector derives its basis from positions.
     */
    fun toHVHandInfo(
        positions: Map<HandJoint.Index, Vec3>,
        chirality: HVChirality,
    ): HVHandInfo? = try {
        toHVHandInfoOrThrow(positions, chirality)
    } catch (t: Throwable) {
        // Degenerate hand data (collapsed joints, NaN positions, etc.) can throw
        // mid-conversion. Swallow it for this frame so the render loop survives —
        // the next frame with valid tracking will succeed.
        null
    }

    private fun toHVHandInfoOrThrow(
        byIndex: Map<HandJoint.Index, Vec3>,
        chirality: HVChirality,
    ): HVHandInfo? {
        // 1. Read PICO joint positions keyed by HandJoint.Index.
        val wristPos = byIndex[HandJoint.Index.WRIST] ?: return null
        if (!wristPos.isFinite()) return null

        // 2. Map PICO positions onto ARKit joint names. PICO has no forearm joints;
        // we deliberately omit them (matching ignores forearm), so the resulting
        // HVHandInfo has 25 joints instead of 27.
        val p = HashMap<HVJointName, Vec3>()
        for ((hvName, picoIndex) in DIRECT_MAP) {
            byIndex[picoIndex]?.let { p[hvName] = it }
        }
        val middleKnuckle = p[HVJointName.MIDDLE_KNUCKLE] ?: return null
        val indexKnuckle = p[HVJointName.INDEX_KNUCKLE] ?: return null
        val ringKnuckle = p[HVJointName.RING_KNUCKLE] ?: return null
        val required = HVJointName.ALL - setOf(HVJointName.FOREARM_WRIST, HVJointName.FOREARM_ARM)
        if (!required.all { it in p }) return null

        // 3. Build the wrist (root) frame in ARKit's chirality convention: the X axis
        //    points wrist→middle-knuckle, the Z axis points index-knuckle→ring-knuckle,
        //    and the whole frame is mirrored for the right hand via [sign].
        val isLeft = chirality == HVChirality.LEFT
        val sign = if (isLeft) 1f else -1f
        val rootX = (middleKnuckle - wristPos).normalize() * sign
        var rootZ = (ringKnuckle - indexKnuckle).normalize() * sign
        val rootY = rootZ.cross(rootX)
        rootZ = rootX.cross(rootY)
        val root = Mat4.fromBasisTranslation(rootX, rootY, rootZ, wristPos)

        // 4. Rebuild every joint's world basis from positions (ARKit X-along-bone).
        val world = buildWorldTransforms(p, root, isLeft)

        // 5. Express each in the wrist's local frame (anchorFromJointTransform) and
        //    derive the parent-relative transform, exactly as ARKit provides.
        val rootInv = root.inverse()
        val allJoints = HashMap<HVJointName, HVJointInfo>()
        for (name in HVJointName.ALL) {
            val worldMat = world[name] ?: continue
            val anchor = rootInv.mul(worldMat)
            val parent = name.parent
            val toParent = if (parent != null && parent != name && world[parent] != null) {
                val parentAnchor = rootInv.mul(world.getValue(parent))
                parentAnchor.inverse().mul(anchor)
            } else {
                Mat4.IDENTITY
            }
            allJoints[name] = HVJointInfo(name, isTracked = true, anchor, toParent)
        }
        // Require all non-forearm joints (forearm is intentionally absent on PICO).
        val requiredOut = HVJointName.ALL - setOf(HVJointName.FOREARM_WRIST, HVJointName.FOREARM_ARM)
        if (!requiredOut.all { it in allJoints }) return null
        return HVHandInfo(chirality, allJoints, root)
    }

    /**
     * Build ARKit-style world transforms for every joint from positions, mirroring
     * VisionSimHands.calculateJointTransform. For each joint the X axis points to its
     * child joint; Z is inherited from the parent (keeping each finger planar); Y is
     * the cross product. Thumb is special-cased to reference the palm center.
     */
    private fun buildWorldTransforms(
        p: Map<HVJointName, Vec3>,
        root: Mat4,
        isLeft: Boolean,
    ): Map<HVJointName, Mat4> {
        val sign = if (isLeft) 1f else -1f
        val out = HashMap<HVJointName, Mat4>()
        val rootZ = root.basisZ

        fun frame(x: Vec3, y: Vec3, z: Vec3, pos: Vec3): Mat4 =
            Mat4.fromBasisTranslation(x, y, z, pos)

        // wrist only — PICO has no forearm joints, so we don't emit forearm* entries.
        out[HVJointName.WRIST] = root

        // Palm center used to orient the thumb.
        val palmCenter = (
            p.getValue(HVJointName.INDEX_KNUCKLE) +
                p.getValue(HVJointName.MIDDLE_KNUCKLE) +
                p.getValue(HVJointName.RING_KNUCKLE) +
                p.getValue(HVJointName.LITTLE_KNUCKLE) +
                p.getValue(HVJointName.WRIST)
            ) / 5f
        val palmOffset = palmCenter + root.basisY * (if (isLeft) 0.035f else -0.035f)

        // ---- Thumb (references palmOffset for its Y axis) ----
        val thumbInterBaseX = (p.getValue(HVJointName.THUMB_INTERMEDIATE_TIP) - p.getValue(HVJointName.THUMB_INTERMEDIATE_BASE)).normalize() * sign
        val thumbInterBaseY = (palmOffset - p.getValue(HVJointName.THUMB_INTERMEDIATE_BASE)).normalize() * sign
        val thumbInterBaseZ = thumbInterBaseX.cross(thumbInterBaseY)
        out[HVJointName.THUMB_INTERMEDIATE_BASE] = frame(thumbInterBaseX, thumbInterBaseY, thumbInterBaseZ, p.getValue(HVJointName.THUMB_INTERMEDIATE_BASE))

        val thumbInterTipX = (p.getValue(HVJointName.THUMB_TIP) - p.getValue(HVJointName.THUMB_INTERMEDIATE_TIP)).normalize() * sign
        val thumbInterTipY = thumbInterBaseZ.cross(thumbInterTipX)
        val thumbInterTipZ = thumbInterTipX.cross(thumbInterTipY)
        out[HVJointName.THUMB_INTERMEDIATE_TIP] = frame(thumbInterTipX, thumbInterTipY, thumbInterTipZ, p.getValue(HVJointName.THUMB_INTERMEDIATE_TIP))
        out[HVJointName.THUMB_TIP] = frame(thumbInterTipX, thumbInterTipY, thumbInterTipZ, p.getValue(HVJointName.THUMB_TIP))

        val thumbKnuckleX = (p.getValue(HVJointName.THUMB_KNUCKLE) - p.getValue(HVJointName.WRIST)).normalize() * sign
        val thumbKnuckleY = thumbInterBaseZ.cross(thumbKnuckleX)
        val thumbKnuckleZ = thumbKnuckleX.cross(thumbKnuckleY)
        out[HVJointName.THUMB_KNUCKLE] = frame(thumbKnuckleX, thumbKnuckleY, thumbKnuckleZ, p.getValue(HVJointName.THUMB_KNUCKLE))

        // ---- Four fingers (each: metacarpal→knuckle→interBase→interTip→tip) ----
        buildFinger(
            p, out, sign, rootZ,
            metacarpal = HVJointName.INDEX_METACARPAL, knuckle = HVJointName.INDEX_KNUCKLE,
            interBase = HVJointName.INDEX_INTERMEDIATE_BASE, interTip = HVJointName.INDEX_INTERMEDIATE_TIP,
            tip = HVJointName.INDEX_TIP,
        )
        buildFinger(
            p, out, sign, rootZ,
            metacarpal = HVJointName.MIDDLE_METACARPAL, knuckle = HVJointName.MIDDLE_KNUCKLE,
            interBase = HVJointName.MIDDLE_INTERMEDIATE_BASE, interTip = HVJointName.MIDDLE_INTERMEDIATE_TIP,
            tip = HVJointName.MIDDLE_TIP,
        )
        buildFinger(
            p, out, sign, rootZ,
            metacarpal = HVJointName.RING_METACARPAL, knuckle = HVJointName.RING_KNUCKLE,
            interBase = HVJointName.RING_INTERMEDIATE_BASE, interTip = HVJointName.RING_INTERMEDIATE_TIP,
            tip = HVJointName.RING_TIP,
        )
        buildFinger(
            p, out, sign, rootZ,
            metacarpal = HVJointName.LITTLE_METACARPAL, knuckle = HVJointName.LITTLE_KNUCKLE,
            interBase = HVJointName.LITTLE_INTERMEDIATE_BASE, interTip = HVJointName.LITTLE_INTERMEDIATE_TIP,
            tip = HVJointName.LITTLE_TIP,
        )
        return out
    }

    /** Build the 5-joint chain for one non-thumb finger, inheriting Z down the chain. */
    private fun buildFinger(
        p: Map<HVJointName, Vec3>,
        out: HashMap<HVJointName, Mat4>,
        sign: Float,
        rootZ: Vec3,
        metacarpal: HVJointName,
        knuckle: HVJointName,
        interBase: HVJointName,
        interTip: HVJointName,
        tip: HVJointName,
    ) {
        fun frame(x: Vec3, y: Vec3, z: Vec3, pos: Vec3): Mat4 =
            Mat4.fromBasisTranslation(x, y, z, pos)

        // metacarpal: X along wrist→knuckle, Z from the root.
        val metaX = (p.getValue(knuckle) - p.getValue(metacarpal)).normalize() * sign
        val metaY = rootZ.cross(metaX)
        val metaZ = metaX.cross(metaY)
        out[metacarpal] = frame(metaX, metaY, metaZ, p.getValue(metacarpal))

        // knuckle: X along metacarpal→interBase, Z inherited from metacarpal.
        val knuckleX = (p.getValue(interBase) - p.getValue(knuckle)).normalize() * sign
        val knuckleY = metaZ.cross(knuckleX)
        val knuckleZ = knuckleX.cross(knuckleY)
        out[knuckle] = frame(knuckleX, knuckleY, knuckleZ, p.getValue(knuckle))

        // intermediateBase: X along knuckle→interTip, Z inherited.
        val ibX = (p.getValue(interTip) - p.getValue(interBase)).normalize() * sign
        val ibY = knuckleZ.cross(ibX)
        val ibZ = ibX.cross(ibY)
        out[interBase] = frame(ibX, ibY, ibZ, p.getValue(interBase))

        // intermediateTip: X along interBase→tip, Z inherited.
        val itX = (p.getValue(tip) - p.getValue(interTip)).normalize() * sign
        val itY = ibZ.cross(itX)
        val itZ = itX.cross(itY)
        out[interTip] = frame(itX, itY, itZ, p.getValue(interTip))

        // tip: no child joint — reuse the last bone's orientation.
        out[tip] = frame(itX, itY, itZ, p.getValue(tip))
    }

    /**
     * The PICO joint for each directly-mappable ARKit joint name. (forearmWrist and
     * forearmArm are synthesised above, so absent here.)
     */
    private val DIRECT_MAP: Map<HVJointName, HandJoint.Index> = mapOf(
        HVJointName.WRIST to HandJoint.Index.WRIST,

        HVJointName.THUMB_KNUCKLE to HandJoint.Index.THUMB_METACARPAL,
        HVJointName.THUMB_INTERMEDIATE_BASE to HandJoint.Index.THUMB_PROXIMAL,
        HVJointName.THUMB_INTERMEDIATE_TIP to HandJoint.Index.THUMB_DISTAL,
        HVJointName.THUMB_TIP to HandJoint.Index.THUMB_TIP,

        HVJointName.INDEX_METACARPAL to HandJoint.Index.INDEX_METACARPAL,
        HVJointName.INDEX_KNUCKLE to HandJoint.Index.INDEX_PROXIMAL,
        HVJointName.INDEX_INTERMEDIATE_BASE to HandJoint.Index.INDEX_INTERMEDIATE,
        HVJointName.INDEX_INTERMEDIATE_TIP to HandJoint.Index.INDEX_DISTAL,
        HVJointName.INDEX_TIP to HandJoint.Index.INDEX_TIP,

        HVJointName.MIDDLE_METACARPAL to HandJoint.Index.MIDDLE_METACARPAL,
        HVJointName.MIDDLE_KNUCKLE to HandJoint.Index.MIDDLE_PROXIMAL,
        HVJointName.MIDDLE_INTERMEDIATE_BASE to HandJoint.Index.MIDDLE_INTERMEDIATE,
        HVJointName.MIDDLE_INTERMEDIATE_TIP to HandJoint.Index.MIDDLE_DISTAL,
        HVJointName.MIDDLE_TIP to HandJoint.Index.MIDDLE_TIP,

        HVJointName.RING_METACARPAL to HandJoint.Index.RING_METACARPAL,
        HVJointName.RING_KNUCKLE to HandJoint.Index.RING_PROXIMAL,
        HVJointName.RING_INTERMEDIATE_BASE to HandJoint.Index.RING_INTERMEDIATE,
        HVJointName.RING_INTERMEDIATE_TIP to HandJoint.Index.RING_DISTAL,
        HVJointName.RING_TIP to HandJoint.Index.RING_TIP,

        HVJointName.LITTLE_METACARPAL to HandJoint.Index.LITTLE_METACARPAL,
        HVJointName.LITTLE_KNUCKLE to HandJoint.Index.LITTLE_PROXIMAL,
        HVJointName.LITTLE_INTERMEDIATE_BASE to HandJoint.Index.LITTLE_INTERMEDIATE,
        HVJointName.LITTLE_INTERMEDIATE_TIP to HandJoint.Index.LITTLE_DISTAL,
        HVJointName.LITTLE_TIP to HandJoint.Index.LITTLE_TIP,
    )
}
