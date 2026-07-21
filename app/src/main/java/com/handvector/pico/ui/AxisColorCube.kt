package com.handvector.pico.ui

import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3

/**
 * A small cube whose six faces carry six different colors — a portable debugging
 * aid for seeing joint orientation in 3D. Ported from Remy-Pico's
 * `createAxisColorCube`. Each face is a different bright color so you can tell how
 * a joint is rotated at a glance.
 *
 * @param size edge length in meters
 */
internal fun createAxisColorCube(size: Float = 0.012f): MeshResource {
    val h = size / 2f
    val positions = mutableListOf<Vector3>()
    val normals = mutableListOf<Vector3>()
    val colors = mutableListOf<Color4>()
    val indices = mutableListOf<Int>()

    fun addFace(normal: Vector3, color: Color4, corners: List<Vector3>) {
        val first = positions.size
        positions += corners
        normals += List(4) { normal }
        colors += List(4) { color }
        indices += listOf(first, first + 1, first + 2, first, first + 2, first + 3)
    }

    // +X red, -X dark red
    addFace(Vector3(1f, 0f, 0f), Color4(1f, 0f, 0f, 1f),
        listOf(Vector3(h, -h, h), Vector3(h, -h, -h), Vector3(h, h, -h), Vector3(h, h, h)))
    addFace(Vector3(-1f, 0f, 0f), Color4(0.15f, 0f, 0f, 1f),
        listOf(Vector3(-h, -h, -h), Vector3(-h, -h, h), Vector3(-h, h, h), Vector3(-h, h, -h)))
    // +Y green, -Y dark green
    addFace(Vector3(0f, 1f, 0f), Color4(0f, 1f, 0f, 1f),
        listOf(Vector3(-h, h, h), Vector3(h, h, h), Vector3(h, h, -h), Vector3(-h, h, -h)))
    addFace(Vector3(0f, -1f, 0f), Color4(0f, 0.15f, 0f, 1f),
        listOf(Vector3(-h, -h, -h), Vector3(h, -h, -h), Vector3(h, -h, h), Vector3(-h, -h, h)))
    // +Z blue, -Z dark blue
    addFace(Vector3(0f, 0f, 1f), Color4(0f, 0f, 1f, 1f),
        listOf(Vector3(-h, -h, h), Vector3(h, -h, h), Vector3(h, h, h), Vector3(-h, h, h)))
    addFace(Vector3(0f, 0f, -1f), Color4(0f, 0f, 0.15f, 1f),
        listOf(Vector3(h, -h, -h), Vector3(-h, -h, -h), Vector3(-h, h, -h), Vector3(h, h, -h)))

    val model = MeshModel(
        positions = positions,
        triangleIndices = indices,
        normals = normals,
        colors = colors,
    )
    MeshModel.validateOrThrow(model)
    return MeshResource.createWithMeshModel(model, name = "joint-axis-cube")
}
