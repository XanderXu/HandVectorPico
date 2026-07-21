package com.handvector.pico.ui

import com.handvector.pico.ActiveHand
import com.handvector.pico.FingerShapeRow
import com.handvector.pico.GestureScore
import com.handvector.pico.HandView
import com.handvector.pico.SimilarityMethod
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.StageStyle
import kotlinx.coroutines.launch

private val PanelBg = Color(0xFF1C1C1E)
private val PanelBgLight = Color(0xFF2C2C2E)
private val BarBg = Color(0xFF3A3A3C)
private val BarFg = Color(0xFF34C759)
private val BarFgMatched = Color(0xFF30D158)
private val TextPrimary = Color.White
private val TextDim = Color(0xFFAEAEB2)
private val Accent = Color(0xFF0A84FF)
private val Danger = Color(0xFFFF453A)
private val MirrorColor = Color(0xFFBF5AF2)

/** Window-container id for the floating result panel shown alongside the Stage. */
object ResultWindow {
    const val Id = "HandVectorResult"
}

/**
 * Home panel (default window). Explains the app and opens/closes the immersive
 * Stage, which is where hand tracking actually runs (PICO's HandTrackingProvider
 * requires a full-space context).
 */
@Composable
fun HomePanel() {
    val navigator = LocalSpatialNavigator.current
    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PanelBg, RoundedCornerShape(24.dp))
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("HandVector · 手势匹配", color = TextPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            "PICO 的手部追踪需要在沉浸空间（Stage）中运行。\n点击下方按钮进入沉浸匹配，结果将显示在悬浮面板中。",
            color = TextDim, fontSize = 18.sp,
        )
        Spacer(Modifier.height(8.dp))
        Button(
            modifier = Modifier.size(width = 260.dp, height = 64.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
            onClick = {
                coroutineScope.launch {
                    when (val r = navigator.openStage(HandMatchStage.Id, style = StageStyle.Mixed)) {
                        OpenStageResult.Allowed -> navigator.openWindowContainer(ResultWindow.Id, tag = "result")
                        OpenStageResult.NotAllowed -> Unit
                        is OpenStageResult.Error -> Unit
                    }
                }
            },
        ) {
            Text("进入沉浸匹配", color = Color.Unspecified, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Result panel (companion window floating next to the Stage). Shows BOTH hands side
 * by side (left column / right column) with a control strip between them. Reads
 * [MatchStore] for live data and writes config (method / mirror / record hand) back.
 */
@Composable
fun ResultPanel() {
    val navigator = LocalSpatialNavigator.current
    val coroutineScope = rememberCoroutineScope()
    val snapshot by MatchStore.snapshot
    val method by MatchStore.method
    val mirror by MatchStore.mirrorMode
    val recordHand by MatchStore.recordHand
    val lastJson by MatchStore.lastRecordedJson
    val cubesVisible by MatchStore.cubesVisible
    val threshold by MatchStore.matchThreshold
    val context = androidx.compose.ui.platform.LocalContext.current

    // Persist each new recording to internal storage so it reloads on next launch.
    androidx.compose.runtime.LaunchedEffect(lastJson) {
        val json = lastJson ?: return@LaunchedEffect
        val name = MatchStore.lastRecordedName.value ?: return@LaunchedEffect
        RecordedGestureStore.save(context, name, json)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PanelBg, RoundedCornerShape(20.dp))
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header + exit.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("匹配结果", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Button(
                onClick = {
                    coroutineScope.launch {
                        navigator.closeWindowContainer(ResultWindow.Id, tag = "result")
                        navigator.closeWindowContainer(JsonWindow.Id, tag = "json")
                        navigator.closeStage()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White),
            ) { Text("退出", color = Color.Unspecified, fontSize = 14.sp) }
        }

        // Control strip: method tabs + mirror toggle.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SimilarityMethod.entries.forEach { m ->
                Chip(m.label, selected = method == m, color = Accent) { MatchStore.method.value = m }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip(
                if (mirror) "镜像：开" else "镜像：关",
                selected = mirror,
                color = MirrorColor,
            ) { MatchStore.mirrorMode.value = !mirror }
            Chip(
                if (cubesVisible) "骨架：开" else "骨架：关",
                selected = cubesVisible,
                color = Accent,
            ) { MatchStore.cubesVisible.value = !cubesVisible }
        }
        Text(method.hint, color = TextDim, fontSize = 12.sp)

        // Match threshold slider (cosine mode only — FingerShape has no notion of "matched").
        if (method == SimilarityMethod.COSINE) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("阈值", color = TextDim, fontSize = 12.sp)
                com.pico.spatial.ui.design.Slider(
                    value = threshold,
                    onValueChange = { MatchStore.matchThreshold.value = it },
                    valueRange = 0.5f..0.98f,
                    modifier = Modifier.weight(1f),
                )
                Text("%.2f".format(threshold), color = TextPrimary, fontSize = 12.sp)
            }
        }

        if (snapshot.status.isNotBlank()) {
            Text(snapshot.status, color = Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }

        // Two hands side by side.
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HandHeader("左手", snapshot.left.present)
                HandBody(snapshot.left, method)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HandHeader("右手", snapshot.right.present)
                HandBody(snapshot.right, method)
            }
        }

        Spacer(Modifier.height(2.dp))

        // Record controls (cosine only — FingerShape has no gesture set to record).
        if (method == SimilarityMethod.COSINE) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ActiveHand.entries.forEach { h ->
                    val label = if (h == ActiveHand.LEFT) "录左手" else "录右手"
                    Chip(label, selected = recordHand == h, color = Accent) { MatchStore.recordHand.value = h }
                }
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White),
                    onClick = { MatchStore.recordRequested.value = true },
                ) { Text("录制", color = Color.Unspecified, fontSize = 14.sp) }
            }
            // View last recorded JSON.
            if (lastJson != null) {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = PanelBgLight, contentColor = TextPrimary),
                    onClick = {
                        coroutineScope.launch { navigator.openWindowContainer(JsonWindow.Id, tag = "json") }
                    },
                ) { Text("查看录制 JSON", color = Color.Unspecified, fontSize = 14.sp) }
            }
        }
    }
}

@Composable
private fun HandHeader(label: String, present: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(if (present) "✓" else "—", color = if (present) BarFgMatched else TextDim, fontSize = 13.sp)
    }
}

@Composable
private fun HandBody(view: HandView, method: SimilarityMethod) {
    if (!view.present) {
        Text("请举起手", color = TextDim, fontSize = 13.sp)
        return
    }
    when (method) {
        SimilarityMethod.COSINE -> GestureScoreList(view.scores)
        SimilarityMethod.FINGER_SHAPE -> FingerShapeList(view.fingerShapes)
    }
}

// ---- Cosine: per-gesture score rows, expandable to per-finger ----

@Composable
private fun GestureScoreList(scores: List<GestureScore>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (scores.isEmpty()) Text("无手势", color = TextDim, fontSize = 13.sp)
        scores.forEach { g -> GestureScoreRow(g) }
    }
}

@Composable
private fun GestureScoreRow(g: GestureScore) {
    var expanded by remember(g.key) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${g.key} ${g.label}".trim(),
                color = if (g.matched) BarFgMatched else TextPrimary,
                fontSize = 14.sp,
                fontWeight = if (g.matched) FontWeight.Bold else FontWeight.Normal,
            )
            Text("%.2f".format(g.score), color = if (g.matched) BarFgMatched else TextDim, fontSize = 12.sp)
        }
        val fraction = g.score.coerceIn(0f, 1f)
        Box(
            modifier = Modifier.fillMaxWidth().height(6.dp).background(BarBg, RoundedCornerShape(3.dp)),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(fraction).height(6.dp)
                    .background(if (g.matched) BarFgMatched else BarFg, RoundedCornerShape(3.dp)),
            )
        }
        if (expanded && g.eachFinger.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 2.dp)) {
                g.eachFinger.forEach { (finger, score) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(fingerLabel(finger), color = TextDim, fontSize = 11.sp)
                        Text("%.2f".format(score), color = TextDim, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

private fun fingerLabel(finger: com.handvector.pico.core.HVJointOfFinger): String = when (finger) {
    com.handvector.pico.core.HVJointOfFinger.THUMB -> "拇指"
    com.handvector.pico.core.HVJointOfFinger.INDEX_FINGER -> "食指"
    com.handvector.pico.core.HVJointOfFinger.MIDDLE_FINGER -> "中指"
    com.handvector.pico.core.HVJointOfFinger.RING_FINGER -> "无名指"
    com.handvector.pico.core.HVJointOfFinger.LITTLE_FINGER -> "小指"
    else -> finger.name
}

// ---- FingerShape: 5 scalars per finger (fullCurl/baseCurl/tipCurl/pinch/spread) ----

@Composable
private fun FingerShapeList(rows: List<FingerShapeRow>) {
    if (rows.isEmpty()) {
        Text("请举起手", color = TextDim, fontSize = 13.sp)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { r -> FingerShapeRowView(r) }
    }
}

@Composable
private fun FingerShapeRowView(r: FingerShapeRow) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(fingerLabel(r.finger), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        ScalarBar("curl", r.fullCurl)
        ScalarBar("base", r.baseCurl)
        ScalarBar("tip", r.tipCurl)
        ScalarBar("pinch", r.pinch)
        ScalarBar("spread", r.spread)
    }
}

/**
 * One labeled progress bar. [value] is null where the scalar doesn't apply (pinch for
 * thumb, spread for little finger) — in that case the bar stays empty and shows "—".
 */
@Composable
private fun ScalarBar(label: String, value: Float?) {
    val v = value?.coerceIn(0f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = TextDim, fontSize = 10.sp)
        Box(
            modifier = Modifier.weight(1f).height(4.dp).background(BarBg, RoundedCornerShape(2.dp)),
        ) {
            if (v != null) {
                Box(
                    modifier = Modifier.fillMaxWidth(v).height(4.dp)
                        .background(BarFg, RoundedCornerShape(2.dp)),
                )
            }
        }
        Text(if (v == null) "—" else "%.2f".format(v), color = if (v == null) TextDim else TextPrimary, fontSize = 10.sp)
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = if (selected) {
            ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White)
        } else {
            ButtonDefaults.buttonColors(containerColor = BarBg, contentColor = TextPrimary)
        },
    ) { Text(label, color = Color.Unspecified, fontSize = 13.sp) }
}
