package com.handvector.pico.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PanelBg = Color(0xFF1C1C1E)
private val BarBg = Color(0xFF3A3A3C)
private val BarFg = Color(0xFF34C759)
private val BarFgMatched = Color(0xFF30D158)
private val TextPrimary = Color.White
private val TextDim = Color(0xFFAEAEB2)
private val Accent = Color(0xFF0A84FF)
private val Danger = Color(0xFFFF453A)

/** Window-container id for the floating result panel shown alongside the Stage. */
object ResultWindow {
    const val Id = "HandVectorResult"
}

/**
 * Home panel (default window). Explains the app and opens/closes the immersive
 * Stage. Hand tracking itself runs in the Stage; this window only navigates and
 * (optionally) toggles the result panel.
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
                    val status = when (val r = navigator.openStage(HandMatchStage.Id, style = StageStyle.Mixed)) {
                        OpenStageResult.Allowed -> {
                            // Show the floating result panel alongside the Stage.
                            navigator.openWindowContainer(ResultWindow.Id, tag = "result")
                            "已进入沉浸匹配"
                        }
                        OpenStageResult.NotAllowed -> "系统不允许打开 Stage"
                        is OpenStageResult.Error -> "打开失败: ${r.reason}"
                    }
                    // Briefly surface status by opening/closing the result window.
                    if (status.startsWith("已进入")) {
                        // Result window is now open; nothing more to do here.
                    }
                }
            },
        ) {
            Text("进入沉浸匹配", color = Color.Unspecified, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Result panel (companion window floating next to the Stage). Reads [MatchStore] for
 * live scores and config, and writes config (method / active hand / record request)
 * back. No hand tracking runs here — all data comes from the Stage.
 */
@Composable
fun ResultPanel() {
    val navigator = LocalSpatialNavigator.current
    val coroutineScope = rememberCoroutineScope()
    val snapshot by MatchStore.snapshot
    val method by MatchStore.method
    val activeHand by MatchStore.activeHand

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PanelBg, RoundedCornerShape(20.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("匹配结果", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Button(
                onClick = {
                    coroutineScope.launch {
                        navigator.closeWindowContainer(ResultWindow.Id, tag = "result")
                        navigator.closeStage()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White),
            ) { Text("退出", color = Color.Unspecified, fontSize = 14.sp) }
        }

        // Status / presence line.
        val presence = if (snapshot.leftPresent || snapshot.rightPresent) {
            "手部已检测 (左:${if (snapshot.leftPresent) "✓" else "—"} 右:${if (snapshot.rightPresent) "✓" else "—"})"
        } else "请举起手"
        Text(presence, color = if (snapshot.leftPresent || snapshot.rightPresent) TextDim else Accent, fontSize = 15.sp)
        if (snapshot.status.isNotBlank()) {
            Text(snapshot.status, color = Accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }

        // Method tabs.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SimilarityMethod.entries.forEach { m ->
                Chip(m.label, selected = method == m, color = Accent) { MatchStore.method.value = m }
            }
        }
        Text(method.hint, color = TextDim, fontSize = 13.sp)

        // Active hand chips.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActiveHand.entries.forEach { h ->
                val label = when (h) {
                    ActiveHand.LEFT -> "左手"
                    ActiveHand.RIGHT -> "右手"
                    ActiveHand.AUTO -> "自动"
                }
                Chip(label, selected = activeHand == h, color = Accent) { MatchStore.activeHand.value = h }
            }
        }

        // Method-specific content: gesture scores (cosine) or finger shapes.
        if (method == SimilarityMethod.FINGER_SHAPE) {
            FingerShapeList(snapshot.fingerShapes)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                snapshot.scores.forEach { g -> GestureRow(g) }
            }
        }

        // Recording is only meaningful for cosine matching (it saves a gesture to
        // compare against); FingerShape parameterizes the live hand, so hide it there.
        if (method == SimilarityMethod.COSINE) {
            Spacer(Modifier.height(2.dp))
            Button(
                modifier = Modifier.size(width = 200.dp, height = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White),
                onClick = { MatchStore.recordRequested.value = true },
            ) { Text("录制新手势", color = Color.Unspecified, fontSize = 16.sp) }
        }
    }
}

@Composable
private fun GestureRow(g: GestureScore) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${g.key}  ${g.label}",
                color = if (g.matched) BarFgMatched else TextPrimary,
                fontSize = 16.sp,
                fontWeight = if (g.matched) FontWeight.Bold else FontWeight.Normal,
            )
            Text(
                "%.2f".format(g.score),
                color = if (g.matched) BarFgMatched else TextDim,
                fontSize = 14.sp,
            )
        }
        val fraction = g.score.coerceIn(0f, 1f)
        Box(
            modifier = Modifier.fillMaxWidth().height(8.dp).background(BarBg, RoundedCornerShape(4.dp)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(8.dp)
                    .background(if (g.matched) BarFgMatched else BarFg, RoundedCornerShape(4.dp)),
            )
        }
    }
}

/**
 * Finger-shape view: a table of the 5 fingers' live curl/pinch/spread scalars. This
 * is *not* gesture matching — it parameterizes the current hand so the user can see
 * each finger's bend and spread directly.
 */
@Composable
private fun FingerShapeList(rows: List<FingerShapeRow>) {
    if (rows.isEmpty()) {
        Text("请举起手以显示手指参数", color = TextDim, fontSize = 15.sp)
        return
    }
    // Header row.
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Cell("手指", 0.18f, TextDim, bold = true)
        Cell("弯曲", 0.28f, TextDim, bold = true)
        Cell("捏合", 0.27f, TextDim, bold = true)
        Cell("分离", 0.27f, TextDim, bold = true)
    }
    rows.forEach { r -> FingerShapeRowView(r) }
}

@Composable
private fun FingerShapeRowView(r: FingerShapeRow) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cell(r.finger, 0.18f, TextPrimary)
        // Curl shown as a small bar + numeric value (uses fullCurl).
        BarCell(r.fullCurl, 0.28f)
        // Pinch is null for thumb.
        ValueCell(r.pinch, 0.27f)
        // Spread is null for little finger.
        ValueCell(r.spread, 0.27f)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Cell(
    text: String, weight: Float, color: Color, bold: Boolean = false,
) {
    Box(
        modifier = Modifier
            .weight(weight, fill = true)
            .padding(vertical = 2.dp),
    ) {
        Text(
            text,
            color = color,
            fontSize = 14.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BarCell(value: Float, weight: Float) {
    Column(
        modifier = Modifier.weight(weight, fill = true),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(6.dp).background(BarBg, RoundedCornerShape(3.dp)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(value.coerceIn(0f, 1f))
                    .height(6.dp)
                    .background(BarFg, RoundedCornerShape(3.dp)),
            )
        }
        Text("%.2f".format(value), color = TextDim, fontSize = 12.sp)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ValueCell(value: Float?, weight: Float) {
    val (text, color) = if (value == null) "—" to TextDim else "%.2f".format(value) to TextPrimary
    Box(
        modifier = Modifier.weight(weight, fill = true).padding(vertical = 2.dp),
    ) {
        Text(text, color = color, fontSize = 14.sp)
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
    ) { Text(label, color = Color.Unspecified, fontSize = 14.sp) }
}
