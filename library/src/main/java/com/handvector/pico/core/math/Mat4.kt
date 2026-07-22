package com.handvector.pico.core.math

/**
 * 4x4 matrix stored column-major in a flat [FloatArray] of 16 elements, matching
 * the layout convention of Swift's `simd_float4x4` (and OpenGL), so that:
 *   - `m[col*4 + row]` is element (row, col)
 *   - column index 3 (elements 12,13,14,15) holds the translation
 *   - columns 0,1,2 hold the X,Y,Z basis vectors of the transform.
 *
 * This layout must match exactly what HandVector stores / multiplies, otherwise the
 * "parent-relative bone direction" computation in HVHandInfo will be wrong.
 */
data class Mat4(val m: FloatArray = FloatArray(16)) {

    init {
        require(m.size == 16) { "Mat4 needs 16 floats, got ${m.size}" }
    }

    /** Element at (row, col). */
    operator fun get(row: Int, col: Int): Float = m[col * 4 + row]

    /** Set element at (row, col). */
    operator fun set(row: Int, col: Int, value: Float) {
        m[col * 4 + row] = value
    }

    /** Column c as a Vec3 (xyz of that column). */
    fun column3(c: Int): Vec3 = Vec3(m[c * 4], m[c * 4 + 1], m[c * 4 + 2])

    /** Translation = column 3 xyz. Equivalent to simd_float4x4.columns.3.xyz. */
    val translation: Vec3 get() = column3(3)

    /** X basis vector = column 0 xyz. */
    val basisX: Vec3 get() = column3(0)

    /** Y basis vector = column 1 xyz. */
    val basisY: Vec3 get() = column3(1)

    /** Z basis vector = column 2 xyz. */
    val basisZ: Vec3 get() = column3(2)

    /** Matrix * point (treats input as (x,y,z,1)). */
    fun mulPoint(p: Vec3): Vec3 {
        val x = m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12]
        val y = m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13]
        val z = m[2] * p.x + m[6] * p.y + m[10] * p.z + m[14]
        return Vec3(x, y, z)
    }

    /** Matrix * direction (treats input as (x,y,z,0) — translation ignored). */
    fun mulDir(d: Vec3): Vec3 {
        val x = m[0] * d.x + m[4] * d.y + m[8] * d.z
        val y = m[1] * d.x + m[5] * d.y + m[9] * d.z
        val z = m[2] * d.x + m[6] * d.y + m[10] * d.z
        return Vec3(x, y, z)
    }

    /** this * other (matrix product), both column-major. */
    fun mul(o: Mat4): Mat4 {
        val r = FloatArray(16)
        val a = m
        val b = o.m
        for (col in 0..3) {
            for (row in 0..3) {
                r[col * 4 + row] =
                    a[0 * 4 + row] * b[col * 4 + 0] +
                        a[1 * 4 + row] * b[col * 4 + 1] +
                        a[2 * 4 + row] * b[col * 4 + 2] +
                        a[3 * 4 + row] * b[col * 4 + 3]
            }
        }
        return Mat4(r)
    }

    /** Inverse of a general 4x4 matrix (column-major). */
    fun inverse(): Mat4 {
        val inv = FloatArray(16)
        val a = m
        inv[0] = a[5] * a[10] * a[15] - a[5] * a[11] * a[14] - a[9] * a[6] * a[15] + a[9] * a[7] * a[14] + a[13] * a[6] * a[11] - a[13] * a[7] * a[10]
        inv[4] = -a[4] * a[10] * a[15] + a[4] * a[11] * a[14] + a[8] * a[6] * a[15] - a[8] * a[7] * a[14] - a[12] * a[6] * a[11] + a[12] * a[7] * a[10]
        inv[8] = a[4] * a[9] * a[15] - a[4] * a[11] * a[13] - a[8] * a[5] * a[15] + a[8] * a[7] * a[13] + a[12] * a[5] * a[11] - a[12] * a[7] * a[9]
        inv[12] = -a[4] * a[9] * a[14] + a[4] * a[10] * a[13] + a[8] * a[5] * a[14] - a[8] * a[6] * a[13] - a[12] * a[5] * a[10] + a[12] * a[6] * a[9]
        inv[1] = -a[1] * a[10] * a[15] + a[1] * a[11] * a[14] + a[9] * a[2] * a[15] - a[9] * a[3] * a[14] - a[13] * a[2] * a[11] + a[13] * a[3] * a[10]
        inv[5] = a[0] * a[10] * a[15] - a[0] * a[11] * a[14] - a[8] * a[2] * a[15] + a[8] * a[3] * a[14] + a[12] * a[2] * a[11] - a[12] * a[3] * a[10]
        inv[9] = -a[0] * a[9] * a[15] + a[0] * a[11] * a[13] + a[8] * a[1] * a[15] - a[8] * a[3] * a[13] - a[12] * a[1] * a[11] + a[12] * a[3] * a[9]
        inv[13] = a[0] * a[9] * a[14] - a[0] * a[10] * a[13] - a[8] * a[1] * a[14] + a[8] * a[2] * a[13] + a[12] * a[1] * a[10] - a[12] * a[2] * a[9]
        inv[2] = a[1] * a[6] * a[15] - a[1] * a[7] * a[14] - a[5] * a[2] * a[15] + a[5] * a[3] * a[14] + a[13] * a[2] * a[7] - a[13] * a[3] * a[6]
        inv[6] = -a[0] * a[6] * a[15] + a[0] * a[7] * a[14] + a[4] * a[2] * a[15] - a[4] * a[3] * a[14] - a[12] * a[2] * a[7] + a[12] * a[3] * a[6]
        inv[10] = a[0] * a[5] * a[15] - a[0] * a[7] * a[13] - a[4] * a[1] * a[15] + a[4] * a[3] * a[13] + a[12] * a[1] * a[7] - a[12] * a[3] * a[5]
        inv[14] = -a[0] * a[5] * a[14] + a[0] * a[6] * a[13] + a[4] * a[1] * a[14] - a[4] * a[2] * a[13] - a[12] * a[1] * a[6] + a[12] * a[2] * a[5]
        inv[3] = -a[1] * a[6] * a[11] + a[1] * a[7] * a[10] + a[5] * a[2] * a[11] - a[5] * a[3] * a[10] - a[9] * a[2] * a[7] + a[9] * a[3] * a[6]
        inv[7] = a[0] * a[6] * a[11] - a[0] * a[7] * a[10] - a[4] * a[2] * a[11] + a[4] * a[3] * a[10] + a[8] * a[2] * a[7] - a[8] * a[3] * a[6]
        inv[11] = -a[0] * a[5] * a[11] + a[0] * a[7] * a[9] + a[4] * a[1] * a[11] - a[4] * a[3] * a[9] - a[8] * a[1] * a[7] + a[8] * a[3] * a[5]
        inv[15] = a[0] * a[5] * a[10] - a[0] * a[6] * a[9] - a[4] * a[1] * a[10] + a[4] * a[2] * a[9] + a[8] * a[1] * a[6] - a[8] * a[2] * a[5]

        var det = a[0] * inv[0] + a[1] * inv[4] + a[2] * inv[8] + a[3] * inv[12]
        // A singular matrix (det ≈ 0) happens when joint positions collapse — e.g. the
        // first few hand-tracking frames where multiple joints share the same point,
        // making a bone-direction basis vector zero. Rather than crash the whole app
        // mid-render, fall back to identity so this frame is simply skipped upstream.
        if (kotlin.math.abs(det) < 1e-20f) return IDENTITY
        det = 1f / det
        for (i in 0..15) inv[i] *= det
        return Mat4(inv)
    }

    /**
     * Mirror for chirality flip: negate only the translation column (Swift
     * `positionReversed`). Basis columns (0,1,2) are left unchanged.
     */
    fun positionReversed(): Mat4 {
        val r = m.copyOf()
        r[12] = -r[12]
        r[13] = -r[13]
        r[14] = -r[14]
        return Mat4(r)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Mat4) return false
        return m.contentEquals(other.m)
    }

    override fun hashCode(): Int = m.contentHashCode()

    companion object {
        val IDENTITY: Mat4 = Mat4(
            floatArrayOf(
                1f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                0f, 0f, 1f, 0f,
                0f, 0f, 0f, 1f,
            )
        )

        /**
         * Build a transform from a rotation (as basis columns x,y,z) and a translation.
         * The bottom row is (0,0,0,1). Columns laid out column-major.
         */
        fun fromBasisTranslation(basisX: Vec3, basisY: Vec3, basisZ: Vec3, translation: Vec3): Mat4 = Mat4(
            floatArrayOf(
                basisX.x, basisX.y, basisX.z, 0f,
                basisY.x, basisY.y, basisY.z, 0f,
                basisZ.x, basisZ.y, basisZ.z, 0f,
                translation.x, translation.y, translation.z, 1f,
            )
        )

        /**
         * Parse a transform from the JSON layout used by HandVector: an array of 4
         * columns, each an array of 4 numbers (column-major, `[col][row]`).
         * Matches Swift `simd_float4x4(_ columns: [SIMD4<Float>])`.
         * Internal: JSON (de)serialization helper, not part of the public API.
         */
        internal fun fromColumnsArray(columns: List<List<Float>>): Mat4 {
            require(columns.size == 4) { "transform must have 4 columns" }
            val r = FloatArray(16)
            for (col in 0..3) {
                val c = columns[col]
                require(c.size == 4) { "column $col must have 4 values" }
                for (row in 0..3) r[col * 4 + row] = c[row]
            }
            return Mat4(r)
        }

        /** Serialize back to the JSON layout (4 columns × 4 numbers). Internal. */
        internal fun toColumnsArray(mat: Mat4): List<List<Float>> {
            val cols = ArrayList<List<Float>>(4)
            for (col in 0..3) {
                val c = ArrayList<Float>(4)
                for (row in 0..3) c.add(mat.m[col * 4 + row])
                cols.add(c)
            }
            return cols
        }
    }
}
