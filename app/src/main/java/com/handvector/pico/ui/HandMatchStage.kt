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
        var pool by remember { mutableStateOf<JointSpherePool?>(null) }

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

        // Drive recording requests coming from the result window.
        RecordingHandler(provider)

        SpatialView(
            modifier = Modifier.fillMaxSize(),
            initial = { content, _ ->
                val p = JointSpherePool.create(content)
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
                    status = MatchStore.snapshot.value.status,
                )
                MatchStore.snapshot.value = snapshot

                // Update joint visuals for whichever hands are present.
                val p = pool ?: return@SpatialView
                val leftPose = data.left
                val rightPose = data.right
                p.apply(leftPose, useLeft = true)
                p.apply(rightPose, useLeft = false)
            },
        )
    }

    /**
     * Watches [MatchStore.recordRequested]; when the result window requests a recording,
     * runs a 3-2-1 countdown using the Stage's [HandTrackingProvider], captures the
     * current hand, persists it, and hands the parsed pose back to the store.
     */
    @Composable
    private fun RecordingHandler(provider: HandTrackingProvider) {
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var handling by remember { mutableStateOf(false) }
        val requested by MatchStore.recordRequested

        LaunchedEffect(requested) {
            if (requested && !handling) {
                handling = true
                scope.launch { runRecording(provider) }
                MatchStore.recordRequested.value = false
                handling = false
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
            MatchStore.snapshot.value = MatchStore.snapshot.value.copy(status = "录制倒计时：$n")
            delay(1000)
        }
        var attempts = 0
        var captured: com.handvector.pico.core.HVHandInfo? = null
        while (captured == null && attempts < 30) {
            val data = provider.latestData
            val pose = when (recordHand) {
                ActiveHand.LEFT -> data.left
                ActiveHand.RIGHT -> data.right
            }
            if (pose != null) {
                captured = com.handvector.pico.adapter.PicoHandAdapter.toHVHandInfo(pose, chirality)
            }
            if (captured == null) {
                MatchStore.snapshot.value = MatchStore.snapshot.value.copy(status = "未检测到手，请举起手…")
                delay(100)
                attempts++
            }
        }
        if (captured == null) {
            MatchStore.snapshot.value = MatchStore.snapshot.value.copy(status = "录制失败：未检测到手")
            delay(1500)
            MatchStore.snapshot.value = MatchStore.snapshot.value.copy(status = "")
            return
        }
        val name = "recorded_${System.currentTimeMillis()}"
        MatchStore.snapshot.value = MatchStore.snapshot.value.copy(status = "录制成功：$name")
        delay(1200)
        // Build the JSON model and stash its string form for the "view JSON" window.
        val jsonModel = HVHandJsonModel.fromHandInfo(name = name, hand = captured)
        MatchStore.lastRecordedJson.value = jsonModel.toJsonString()
        MatchStore.addRecordedGesture(RecordedGesture(key = "★", label = name, hand = captured))
        MatchStore.snapshot.value = MatchStore.snapshot.value.copy(status = "")
    }
}

/**
 * A pool of small sphere entities used to visualize the tracked joints of one hand.
 * We cap at 21 spheres (PICO's joint count excluding the synthetic forearm pair) and
 * reposition them each frame; unused spheres are disabled.
 */
private class JointSpherePool(
    private val root: Entity,
    private val leftSpheres: List<Entity>,
    private val rightSpheres: List<Entity>,
    private val mesh: MeshResource,
    private val material: UnlitMaterial,
) {
    fun apply(pose: com.pico.spatial.tracking.hand.HandPose?, useLeft: Boolean) {
        val spheres = if (useLeft) leftSpheres else rightSpheres
        if (pose == null) {
            spheres.forEach { it.enabled = false }
            return
        }
        val joints = pose.handJoints
        for (i in spheres.indices) {
            val joint = joints.getOrNull(i)
            val sphere = spheres[i]
            if (joint == null || !joint.position.isUsable()) {
                sphere.enabled = false
            } else {
                sphere.enabled = true
                sphere.components[TransformComponent::class.java]?.setPosition(joint.position)
            }
        }
    }

    fun dispose() {
        mesh.takeIf { it.valid }?.close()
        material.takeIf { it.valid }?.close()
        root.destroy()
    }

    companion object {
        private const val SPHERE_COUNT = 21
        private const val SPHERE_RADIUS = 0.012f

        fun create(content: com.pico.spatial.core.container.SpatialViewContent): JointSpherePool {
            val mesh = MeshResource.createSphere(SPHERE_RADIUS)
            val leftMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.2f, 0.8f, 0.35f, 1f)) }
            val rightMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.2f, 0.55f, 1f, 1f)) }
            val root = Entity()
            val left = ArrayList<Entity>(SPHERE_COUNT)
            val right = ArrayList<Entity>(SPHERE_COUNT)
            for (i in 0 until SPHERE_COUNT) {
                val l = ModelEntity(mesh, leftMat).apply { enabled = false }
                val r = ModelEntity(mesh, rightMat).apply { enabled = false }
                root.addChild(l); root.addChild(r)
                left.add(l); right.add(r)
            }
            content.addEntity(root)
            return JointSpherePool(root, left, right, mesh, rightMat)
        }
    }
}

private fun Vector3.isUsable(): Boolean =
    x.isFinite() && y.isFinite() && z.isFinite() && (x * x + y * y + z * z) > 1e-6f
