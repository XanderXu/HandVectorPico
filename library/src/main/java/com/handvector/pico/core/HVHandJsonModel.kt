package com.handvector.pico.core

import com.handvector.pico.core.math.Mat4
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

/**
 * JSON (de)serialization for a hand pose, matching the schema of HandVector's
 * BuiltinHand.json exactly so the 8 built-in gestures can be reused as-is.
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
 * Each joint's `transform` is anchor-relative; the parent-relative transform is
 * reconstructed on load as `parent.transform.inverse * joint.transform` (matching
 * HVHandJsonModel.convertToHVHandInfo()).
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
) {

    /** Convert the JSON model into a live [HVHandInfo] usable for matching. */
    fun toHVHandInfo(): HVHandInfo? {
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

    /**
     * Serialize this model back to the JSON string form matching the BuiltinHand.json
     * schema (column-major 4×4 transforms, 26 joints). Inverse of [Companion.fromJson].
     */
    fun toJsonString(): String {
        val sb = StringBuilder()
        sb.append('{')
        sb.append("\"name\":\"").append(escape(name)).append("\",")
        sb.append("\"chirality\":\"").append(chirality.codableName).append("\",")
        description?.let { sb.append("\"description\":\"").append(escape(it)).append("\",") }
        sb.append("\"transform\":").append(matToJson(transform))
        sb.append(",\"joints\":[")
        joints.forEachIndexed { i, jm ->
            if (i > 0) sb.append(',')
            sb.append("{\"name\":\"").append(escape(jm.name)).append("\",")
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
                sb.append(m[col, row])
            }
            sb.append(']')
        }
        sb.append(']')
        return sb.toString()
    }

    private fun escape(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")

    companion object {
        /**
         * Parse a single pose JSON string into one model.
         */
        fun fromJson(json: String): HVHandJsonModel = parseModel(JSONObject(parseJsonLenient(json)))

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

        /** Build a JSON model from a live pose (for recording custom gestures). */
        fun fromHandInfo(name: String, hand: HVHandInfo, description: String? = null): HVHandJsonModel {
            val joints = HVJointName.ALL.map { jointName ->
                val j = hand.allJoints.getValue(jointName)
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
            return HVHandJsonModel(name, chirality, transform, joints, description)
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
         * rejects. Strip any `,` that is immediately followed by whitespace and then
         * `}` or `]`. This is a safe, surgical pre-clean.
         */
        internal fun parseJsonLenient(json: String): String =
            Regex(""",(\s*[}\]])""").replace(json) { match ->
                match.value.substring(1) // drop the comma, keep the whitespace + closer
            }
    }
}

/** Per-joint JSON entry. */
data class HVJointJsonModel(
    val name: String,
    val isTracked: Boolean,
    val transform: Mat4,
)
