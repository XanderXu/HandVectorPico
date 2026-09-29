package com.handvector.pico.core

import com.handvector.pico.adapter.PicoHandAdapter
import com.handvector.pico.core.math.Mat4
import com.handvector.pico.core.math.Vec3
import com.pico.spatial.core.math.Vector3 as PicoVector3
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPose
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream

/** JSON joint-set to emit when recording a hand pose. */
enum class HVHandJsonFormat {
    /** Original HandVector/visionOS schema: all 27 ARKit joints. */
    VISION_PRO,

    /** PICO-native schema: all 26 PICO joints (including PALM), with PICO joint axes. */
    PICO,
}

/**
 * JSON (de)serialization for both the original HandVector Vision Pro pose schema
 * and PICO-native recordings. Legacy files without a `format` field are interpreted
 * as Vision Pro/HandVector JSON so BuiltinHand.json remains directly reusable.
 *
 * Schema (one pose):
 * {
 *   "name": "...",
 *   "description": "...",                // optional
 *   "chirality": "left" | "right",
 *   "transform": [[col0],[col1],[col2],[col3]],   // 4x4, column-major
 *   "joints": [
 *     { "name": "wrist", "isTracked": true, "transform": [[..]] }, ...
 *   ]
 * }
 *
 * In Vision Pro JSON, each joint transform is anchor-relative. In PICO JSON,
 * transforms keep the SDK's world-space position and native rotation; import uses
 * their positions to rebuild HandVector's ARKit-style matrices.
 *
 * Uses org.json (tolerant of the trailing comma quirk in BuiltinHand.json, after a
 * light pre-clean — see [parseJsonLenient]).
 */
data class HVHandJsonModel(
    val name: String,
    val chirality: HVChirality,
    val transform: Mat4,
    val joints: List<HVJointJsonModel>,
    val description: String? = null,
    val format: HVHandJsonFormat = HVHandJsonFormat.VISION_PRO,
) {

    /** Convert the JSON model into a live [HVHandInfo] usable for matching. */
    fun toHVHandInfo(): HVHandInfo? = when (format) {
        HVHandJsonFormat.VISION_PRO -> visionProToHVHandInfo()
        HVHandJsonFormat.PICO -> picoToHVHandInfo()
    }

    /**
     * Convert this recording to the complete 27-joint Vision Pro/HandVector schema.
     * PICO-native positions are first normalized through [PicoHandAdapter], then the
     * ARKit-style matrices and synthetic forearm joints are exported by [fromHandInfo].
     */
    fun toVisionProModel(): HVHandJsonModel? {
        val hasFullVisionJointSet = format == HVHandJsonFormat.VISION_PRO &&
            joints.any { it.name == HVJointName.FOREARM_WRIST.codableName } &&
            joints.any { it.name == HVJointName.FOREARM_ARM.codableName }
        if (hasFullVisionJointSet) return this
        val hand = toHVHandInfo() ?: return null
        return fromHandInfo(name = name, hand = hand, description = description)
    }

    /** Import the original HandVector transform/name schema (27 or legacy 25 joints). */
    private fun visionProToHVHandInfo(): HVHandInfo? {
        val jsonDict = HashMap<HVJointName, HVJointJsonModel>()
        for (j in joints) {
            val name = HVJointName.fromCodableName(j.name) ?: continue
            jsonDict[name] = j
        }
        val allJoints = HashMap<HVJointName, HVJointInfo>()
        for (jointName in HVJointName.ALL) {
            val jsonJoint = jsonDict[jointName] ?: continue
            val parentName = jointName.parent
            val parentRelative: Mat4 = if (parentName != null) {
                val parentTransform = jsonDict[parentName]?.transform ?: Mat4.IDENTITY
                parentTransform.inverse().mul(jsonJoint.transform)
            } else {
                Mat4.IDENTITY
            }
            allJoints[jointName] = HVJointInfo(
                name = jointName,
                isTracked = jsonJoint.isTracked,
                transform = jsonJoint.transform,
                transformToParent = parentRelative,
            )
        }
        // Forearm joints (forearmWrist/forearmArm) are optional — PICO hand tracking
        // doesn't provide them, and recordings made on PICO won't contain them. Only
        // require the non-forearm joints to be present.
        val required = HVJointName.ALL - setOf(HVJointName.FOREARM_WRIST, HVJointName.FOREARM_ARM)
        if (!required.all { it in allJoints }) return null
        return HVHandInfo(chirality, allJoints, transform)
    }

    /** Import PICO-native names/positions, rebuilding HandVector's ARKit joint bases. */
    private fun picoToHVHandInfo(): HVHandInfo? {
        val positions = HashMap<HandJoint.Index, Vec3>()
        for (joint in joints) {
            val index = HandJoint.Index.entries.firstOrNull {
                it.name.equals(joint.name, ignoreCase = true)
            } ?: continue
            positions[index] = joint.transform.translation
        }
        return PicoHandAdapter.toHVHandInfo(positions, chirality)
    }

    /**
     * Serialize this model back to the JSON string form matching the BuiltinHand.json
     * schema (column-major 4×4 transforms). Inverse of [Companion.fromJson].
     */
    fun toJsonString(): String {
        val sb = StringBuilder()
        sb.append('{')
        if (format == HVHandJsonFormat.PICO) {
            sb.append("\"format\":\"pico\",")
            sb.append("\"coordinateSystem\":\"pico-world\",")
        }
        sb.append("\"name\":").append(JSONObject.quote(name)).append(',')
        sb.append("\"chirality\":\"").append(chirality.codableName).append("\",")
        description?.let { sb.append("\"description\":").append(JSONObject.quote(it)).append(',') }
        sb.append("\"transform\":").append(matToJson(transform))
        sb.append(",\"joints\":[")
        joints.forEachIndexed { i, jm ->
            if (i > 0) sb.append(',')
            sb.append("{\"name\":").append(JSONObject.quote(jm.name)).append(',')
            sb.append("\"isTracked\":").append(jm.isTracked).append(',')
            sb.append("\"transform\":").append(matToJson(jm.transform)).append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    private fun matToJson(m: Mat4): String {
        val sb = StringBuilder("[")
        for (col in 0..3) {
            if (col > 0) sb.append(',')
            sb.append('[')
            for (row in 0..3) {
                if (row > 0) sb.append(',')
                // Mat4's accessor is [row, col], while HandVector JSON is an
                // outer array of columns. Using [col, row] transposed every saved
                // transform and made a reloaded recording unusable for matching.
                sb.append(m[row, col])
            }
            sb.append(']')
        }
        sb.append(']')
        return sb.toString()
    }

    companion object {
        /**
         * Parse a single pose JSON string into one model.
         */
        fun fromJson(json: String): HVHandJsonModel = parseModel(JSONObject(parseJsonLenient(json)))

        /** Parse a single Vision Pro or PICO pose directly from a JSON file stream. */
        fun fromJson(stream: InputStream): HVHandJsonModel =
            fromJson(stream.bufferedReader().use { it.readText() })

        /** Parse a single Vision Pro or PICO pose directly from a JSON file. */
        fun fromJson(file: File): HVHandJsonModel = file.inputStream().use(::fromJson)

        /**
         * Parse a top-level dict of poses (the layout of BuiltinHand.json), keyed by
         * gesture name (often an emoji).
         */
        fun fromJsonDict(json: String): Map<String, HVHandJsonModel> {
            val obj = JSONObject(parseJsonLenient(json))
            val out = LinkedHashMap<String, HVHandJsonModel>()
            for (key in obj.keys()) {
                out[key] = parseModel(obj.getJSONObject(key))
            }
            return out
        }

        /** Load the dict form straight from an [InputStream] (e.g. an asset). */
        fun fromJsonDict(stream: InputStream): Map<String, HVHandJsonModel> =
            fromJsonDict(stream.bufferedReader().use { it.readText() })

        /**
         * Build the default 27-joint Vision Pro JSON model from a HandVector pose.
         *
         * [PicoHandAdapter] has already rebuilt the supplied joint transforms using
         * HandVector's ARKit axis convention. For Vision Pro output, the two joints
         * PICO cannot track are synthesized with the exact construction used by the
         * original HandVector `VisionSimHands` implementation.
         */
        fun fromHandInfo(
            name: String,
            hand: HVHandInfo,
            description: String? = null,
        ): HVHandJsonModel {
            val jointInfos = visionProJointInfos(hand)
            val joints = HVJointName.ALL.map { jointName ->
                val j = jointInfos.getValue(jointName)
                HVJointJsonModel(
                    name = jointName.codableName,
                    isTracked = j.isTracked,
                    transform = j.transform,
                )
            }
            return HVHandJsonModel(
                name = name,
                chirality = hand.chirality,
                transform = hand.transform,
                joints = joints,
                description = description,
                format = HVHandJsonFormat.VISION_PRO,
            )
        }

        /**
         * Record PICO's native 26-joint pose. Names, world-space positions and the
         * SDK's Z-along-bone rotations are preserved. Import converts positions back
         * through [PicoHandAdapter], so matching still uses HandVector's ARKit basis.
         */
        fun fromPicoHandPose(
            name: String,
            pose: HandPose,
            chirality: HVChirality,
            description: String? = null,
        ): HVHandJsonModel {
            val ordered = pose.handJoints.sortedBy { it.index.ordinal }
            val wrist = ordered.firstOrNull { it.index == HandJoint.Index.WRIST }
                ?: error("PICO pose is missing WRIST")
            val joints = ordered.map { joint ->
                HVJointJsonModel(
                    name = joint.index.name,
                    isTracked = true,
                    transform = picoNativeTransform(joint),
                )
            }
            return HVHandJsonModel(
                name = name,
                chirality = chirality,
                transform = picoNativeTransform(wrist),
                joints = joints,
                description = description,
                format = HVHandJsonFormat.PICO,
            )
        }

        private fun picoNativeTransform(joint: HandJoint): Mat4 {
            val rotation = joint.rotation
            fun rotate(axis: PicoVector3): Vec3 {
                val v = rotation.rotateVector(axis)
                return Vec3(v.x, v.y, v.z)
            }
            return Mat4.fromBasisTranslation(
                basisX = rotate(PicoVector3.RIGHT),
                basisY = rotate(PicoVector3.UP),
                basisZ = rotate(PicoVector3.FORWARD),
                translation = Vec3(joint.position.x, joint.position.y, joint.position.z),
            )
        }

        /** Produce the complete 27-joint HandVector/ARKit set expected by visionOS. */
        private fun visionProJointInfos(hand: HVHandInfo): Map<HVJointName, HVJointInfo> {
            if (HVJointName.ALL.all { it in hand.allJoints }) return hand.allJoints

            val wrist = hand.allJoints.getValue(HVJointName.WRIST)
            val middleKnuckle = hand.allJoints.getValue(HVJointName.MIDDLE_KNUCKLE)

            // Port of VisionSimHands.fullFillLandmarksToJointsDict/calculateJointTransform:
            // forearmWrist stays at wrist; forearmArm extends away from the palm by
            // twice the wrist→middle-knuckle vector. Vision uses the wrist basis with
            // X and Z reversed for both forearm joints.
            val forearmBasisX = wrist.transform.basisX * -1f
            val forearmBasisY = wrist.transform.basisY
            val forearmBasisZ = wrist.transform.basisZ * -1f
            val forearmWristTransform = Mat4.fromBasisTranslation(
                forearmBasisX,
                forearmBasisY,
                forearmBasisZ,
                wrist.transform.translation,
            )
            val forearmArmTransform = Mat4.fromBasisTranslation(
                forearmBasisX,
                forearmBasisY,
                forearmBasisZ,
                wrist.transform.translation * 3f - middleKnuckle.transform.translation * 2f,
            )

            return hand.allJoints + mapOf(
                HVJointName.FOREARM_WRIST to HVJointInfo(
                    name = HVJointName.FOREARM_WRIST,
                    isTracked = false,
                    transform = forearmWristTransform,
                    transformToParent = wrist.transform.inverse().mul(forearmWristTransform),
                ),
                HVJointName.FOREARM_ARM to HVJointInfo(
                    name = HVJointName.FOREARM_ARM,
                    isTracked = false,
                    transform = forearmArmTransform,
                    transformToParent = forearmWristTransform.inverse().mul(forearmArmTransform),
                ),
            )
        }

        private fun parseModel(o: JSONObject): HVHandJsonModel {
            val name = o.getString("name")
            val chirality = HVChirality.fromCodableName(o.getString("chirality"))
                ?: error("unknown chirality in pose $name")
            val transform = parseMat4(o.getJSONArray("transform"))
            val joints = ArrayList<HVJointJsonModel>()
            val jointsArr = o.getJSONArray("joints")
            for (i in 0 until jointsArr.length()) {
                val jo = jointsArr.getJSONObject(i)
                joints.add(
                    HVJointJsonModel(
                        name = jo.getString("name"),
                        isTracked = jo.optBoolean("isTracked", true),
                        transform = parseMat4(jo.getJSONArray("transform")),
                    )
                )
            }
            val description = if (o.has("description") && !o.isNull("description")) {
                o.getString("description")
            } else null
            val declaredFormat = o.optString("format")
            val hasPicoJointNames = joints.any { joint ->
                HandJoint.Index.entries.any { it.name == joint.name }
            }
            val format = if (declaredFormat.equals("pico", ignoreCase = true) || hasPicoJointNames) {
                HVHandJsonFormat.PICO
            } else {
                HVHandJsonFormat.VISION_PRO
            }
            return HVHandJsonModel(name, chirality, transform, joints, description, format)
        }

        private fun parseMat4(arr: JSONArray): Mat4 {
            require(arr.length() == 4) { "transform must be 4 columns" }
            val cols = ArrayList<List<Float>>(4)
            for (c in 0 until 4) {
                val ca = arr.getJSONArray(c)
                require(ca.length() == 4) { "column $c must have 4 values" }
                val list = ArrayList<Float>(4)
                for (r in 0 until 4) list.add(ca.getDouble(r).toFloat())
                cols.add(list)
            }
            return Mat4.fromColumnsArray(cols)
        }

        /**
         * BuiltinHand.json (hand-authored) contains trailing commas that org.json
         * rejects. Remove them only outside quoted strings, preserving text such as
         * a description containing `, }` or `, ]`.
         */
        internal fun parseJsonLenient(json: String): String {
            val cleaned = StringBuilder(json.length)
            var inString = false
            var escaped = false
            for (i in json.indices) {
                val ch = json[i]
                if (inString) {
                    cleaned.append(ch)
                    when {
                        escaped -> escaped = false
                        ch == '\\' -> escaped = true
                        ch == '"' -> inString = false
                    }
                    continue
                }
                if (ch == '"') {
                    inString = true
                } else if (ch == ',') {
                    var next = i + 1
                    while (next < json.length && json[next].isWhitespace()) next++
                    if (next < json.length && (json[next] == '}' || json[next] == ']')) continue
                }
                cleaned.append(ch)
            }
            return cleaned.toString()
        }
    }
}

/** Per-joint JSON entry. */
data class HVJointJsonModel(
    val name: String,
    val isTracked: Boolean,
    val transform: Mat4,
)
