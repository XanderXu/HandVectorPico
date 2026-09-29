package com.handvector.pico.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.handvector.pico.core.HVChirality
import com.handvector.pico.core.HVHandJsonModel
import com.handvector.pico.ActiveHand
import com.handvector.pico.RecordedGesture
import com.handvector.pico.SimilarityMethod
import com.handvector.pico.asTarget
import com.handvector.pico.computeMatch
import com.pico.spatial.core.annotation.ExperimentalSpatialApi
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandTrackingData
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * The immersive Stage where hand tracking actually runs. PICO's [HandTrackingProvider]
 * requires a full-space context (it's annotated `@RequiredFullSpace`), so hand data is
 * only available here, not in a planar window container.
 *
 * Responsibilities, all inside the [SpatialView]:
 *   - start/stop a [HandTrackingProvider] for the lifetime of the view,
 *   - each frame: convert the latest hand pose → HVHandInfo, score it against the
 *     active gesture set using the currently selected method, and publish the
 *     result to [MatchStore.snapshot] for the result window to render,
 *   - render the tracked joints as small spheres so the user can see their hands,
 *   - honor a record request from [MatchStore.recordRequested].
 *
 * The companion result window ([ResultWindow]) reads the published snapshot; the
 * Stage does not render any 2D UI itself.
 */
@OptIn(ExperimentalSpatialApi::class)
object HandMatchStage {
    const val Id = "HandMatchStage"

    @Composable
    operator fun invoke() {
        val lifecycleOwner = LocalLifecycleOwner.current
        // PICO's spatial runtime doesn't always survive a background/restore cleanly,
        // so on ON_RESUME after a pause we bump [restartKey] to rebuild the scene
        // graph (same pattern as Remy-Pico's PortalSceneStage).
        var restartKey by remember { mutableIntStateOf(0) }
        var hasPaused by remember { mutableStateOf(false) }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> hasPaused = true
                    Lifecycle.Event.ON_RESUME -> if (hasPaused) {
                        hasPaused = false
                        restartKey++
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        androidx.compose.runtime.key(restartKey) {
            StageContent()
        }
    }

    @Composable
    private fun StageContent() {
        val provider = remember { HandTrackingProvider() }
        val latestData = remember { mutableStateOf(HandTrackingData(null, null, 0L)) }
        // Pool of joint-sphere entities, created lazily in SpatialView.initial.
        var pool by remember { mutableStateOf<JointCubePool?>(null) }

        DisposableEffect(provider) {
            provider.start()
            val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob())
            scope.launch {
                provider.dataFlow.collectLatest { latestData.value = it }
            }
            onDispose {
                scope.cancel()
                provider.stop()
            }
        }

        DisposableEffect(Unit) {
            onDispose {
                pool?.dispose()
            }
        }

        // Drive recording requests coming from the dedicated recording window.
        RecordingHandler(provider)

        SpatialView(
            modifier = Modifier.fillMaxSize(),
            initial = { content, _ ->
                pool?.dispose()
                val p = JointCubePool.create(content)
                pool = p
            },
            update = { _, _ ->
                val data = latestData.value
                val targets = MatchStore.targets()
                val snapshot = computeMatch(
                    data = data,
                    targets = targets,
                    method = MatchStore.method.value,
                    mirror = MatchStore.mirrorMode.value,
                    threshold = MatchStore.matchThreshold.value,
                )
                MatchStore.snapshot.value = snapshot

                if (MatchStore.verificationEnabled.value) {
                    val recorded = MatchStore.lastRecordedHand.value
                    if (recorded != null) {
                        val target = RecordedGesture("★", "当前录制", recorded).asTarget()
                        MatchStore.verificationSnapshot.value = computeMatch(
                            data = data,
                            targets = listOf(target),
                            method = SimilarityMethod.COSINE,
                            mirror = MatchStore.mirrorMode.value,
                            threshold = MatchStore.matchThreshold.value,
                        )
                    }
                }

                // Update joint visuals for whichever hands are present.
                val p = pool ?: return@SpatialView
                p.root.enabled = MatchStore.cubesVisible.value
                if (MatchStore.cubesVisible.value) {
                    p.apply(data.left, useLeft = true)
                    p.apply(data.right, useLeft = false)
                }
            },
        )
    }

    /**
     * Watches [MatchStore.recordRequested]; when the recording window requests a capture,
     * runs a 3-2-1 countdown using the Stage's [HandTrackingProvider], captures the
     * current hand, persists it, and hands the parsed pose back to the store.
     */
    @Composable
    private fun RecordingHandler(provider: HandTrackingProvider) {
        var handling by remember { mutableStateOf(false) }
        val requested by MatchStore.recordRequested

        LaunchedEffect(requested) {
            if (requested && !handling) {
                handling = true
                try {
                    // Await the recording in this effect so `handling` stays true for
                    // the whole countdown/capture instead of only while launching it.
                    // This also prevents repeated taps from starting overlapping jobs.
                    runRecording(provider)
                } finally {
                    MatchStore.recordRequested.value = false
                    handling = false
                }
            }
        }
    }

    private suspend fun runRecording(provider: HandTrackingProvider) {
        val recordHand = MatchStore.recordHand.value
        val chirality = when (recordHand) {
            ActiveHand.LEFT -> HVChirality.LEFT
            ActiveHand.RIGHT -> HVChirality.RIGHT
        }
        for (n in 3 downTo 1) {
            MatchStore.recordingStatus.value = "录制倒计时：$n"
            delay(1000)
        }
        var attempts = 0
        var captured: com.handvector.pico.core.HVHandInfo? = null
        var capturedPose: com.pico.spatial.tracking.hand.HandPose? = null
        while (captured == null && attempts < 30) {
            val data = provider.latestData
            val pose = when (recordHand) {
                ActiveHand.LEFT -> data.left
                ActiveHand.RIGHT -> data.right
            }
            if (pose != null) {
                val converted = com.handvector.pico.adapter.PicoHandAdapter.toHVHandInfo(pose, chirality)
                if (converted != null) {
                    captured = converted
                    capturedPose = pose
                }
            }
            if (captured == null) {
                MatchStore.recordingStatus.value = "未检测到手，请举起手…"
                delay(100)
                attempts++
            }
        }
        if (captured == null) {
            MatchStore.recordingStatus.value = "录制失败：未检测到手"
            delay(1500)
            MatchStore.recordingStatus.value = ""
            return
        }
        val name = "recorded_${System.currentTimeMillis()}"
        MatchStore.recordingStatus.value = "录制成功：$name"
        delay(1200)
        // Build the JSON model and stash its string form for the "view JSON" window.
        val jsonModel = HVHandJsonModel.fromPicoHandPose(
            name = name,
            pose = checkNotNull(capturedPose),
            chirality = chirality,
        )
        MatchStore.lastRecordedJson.value = jsonModel.toJsonString()
        MatchStore.lastRecordedName.value = name
        MatchStore.lastRecordedVisionProJson.value = null
        MatchStore.showVisionProJson.value = false
        MatchStore.lastRecordedHand.value = captured
        MatchStore.verificationSnapshot.value = com.handvector.pico.MatchSnapshot()
        MatchStore.addRecordedGesture(RecordedGesture(key = "★", label = name, hand = captured))
        MatchStore.recordingStatus.value = ""
    }
}

/**
 * A pool of small axis-color cube entities used to visualize the tracked joints of
 * one hand. Each cube's six faces are different colors (port of Remy-Pico's
 * `createAxisColorCube`), so a joint's orientation is visible at a glance. We use
 * 25 cubes for wrist + finger joints (PALM is intentionally omitted) and reposition
 * + re-orient them each frame; unused cubes are disabled.
 */
private class JointCubePool(
    internal val root: Entity,
    private val leftCubes: List<Entity>,
    private val rightCubes: List<Entity>,
    private val mesh: MeshResource,
    private val material: UnlitMaterial,
) {
    fun apply(pose: com.pico.spatial.tracking.hand.HandPose?, useLeft: Boolean) {
        val cubes = if (useLeft) leftCubes else rightCubes
        if (pose == null) {
            cubes.forEach { it.enabled = false }
            return
        }
        // Look up each joint explicitly by HandJoint.Index rather than relying on the
        // handJoints list order/length — that list can omit untracked joints, which
        // would shift positions and drop later fingers (e.g. the little finger).
        for ((i, index) in SHOWN_JOINTS.withIndex()) {
            val cube = cubes[i]
            val joint = runCatching { pose.joint(index) }.getOrNull()
            if (joint == null || !joint.position.isUsable()) {
                cube.enabled = false
            } else {
                cube.enabled = true
                cube.components[TransformComponent::class.java]?.let { tc ->
                    // PICO joint positions/rotations are in world space; the Stage's
                    // entity tree has its own origin, so convert world→local via the
                    // pool root (same pattern as Remy-Pico's HandInteractionLayer).
                    tc.setPosition(root.convertPositionFrom(joint.position, null))
                    tc.setQuaternion(root.convertRotationFrom(joint.rotation, null))
                }
            }
        }
    }

    fun dispose() {
        root.destroy()
        mesh.takeIf { it.valid }?.close()
        material.takeIf { it.valid }?.close()
    }

    companion object {
        /** Wrist + 4 joints per finger × 5 fingers = 25 (PICO hand without PALM). */
        private const val CUBE_COUNT = 25

        /**
         * The 21 joints to visualize, explicitly enumerated so the little finger is
         * never skipped. (Order is irrelevant to lookup but kept finger-by-finger for
         * readability.) PALM is excluded — it overlaps the wrist/middle area and adds
         * visual noise.
         */
        private val SHOWN_JOINTS: List<HandJoint.Index> = listOf(
            HandJoint.Index.WRIST,
            HandJoint.Index.THUMB_METACARPAL, HandJoint.Index.THUMB_PROXIMAL,
            HandJoint.Index.THUMB_DISTAL, HandJoint.Index.THUMB_TIP,
            HandJoint.Index.INDEX_METACARPAL, HandJoint.Index.INDEX_PROXIMAL,
            HandJoint.Index.INDEX_INTERMEDIATE, HandJoint.Index.INDEX_DISTAL, HandJoint.Index.INDEX_TIP,
            HandJoint.Index.MIDDLE_METACARPAL, HandJoint.Index.MIDDLE_PROXIMAL,
            HandJoint.Index.MIDDLE_INTERMEDIATE, HandJoint.Index.MIDDLE_DISTAL, HandJoint.Index.MIDDLE_TIP,
            HandJoint.Index.RING_METACARPAL, HandJoint.Index.RING_PROXIMAL,
            HandJoint.Index.RING_INTERMEDIATE, HandJoint.Index.RING_DISTAL, HandJoint.Index.RING_TIP,
            HandJoint.Index.LITTLE_METACARPAL, HandJoint.Index.LITTLE_PROXIMAL,
            HandJoint.Index.LITTLE_INTERMEDIATE, HandJoint.Index.LITTLE_DISTAL, HandJoint.Index.LITTLE_TIP,
        )

        fun create(content: com.pico.spatial.core.container.SpatialViewContent): JointCubePool {
            // One shared axis-color cube mesh (per-vertex colors) + a white material
            // so the face colors show through unchanged.
            val mesh = createAxisColorCube()
            val material = UnlitMaterial.create().apply { setBaseColor(Color4(1f, 1f, 1f, 1f)) }
            val root = Entity()
            val left = ArrayList<Entity>(CUBE_COUNT)
            val right = ArrayList<Entity>(CUBE_COUNT)
            for (i in 0 until CUBE_COUNT) {
                val l = ModelEntity(mesh, material).apply { enabled = false }
                val r = ModelEntity(mesh, material).apply { enabled = false }
                root.addChild(l); root.addChild(r)
                left.add(l); right.add(r)
            }
            content.addEntity(root)
            return JointCubePool(root, left, right, mesh, material)
        }
    }
}

private fun Vector3.isUsable(): Boolean =
    x.isFinite() && y.isFinite() && z.isFinite() && (x * x + y * y + z * z) > 1e-6f
