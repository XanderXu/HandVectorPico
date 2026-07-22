package com.handvector.pico.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handvector.pico.ActiveHand
import com.handvector.pico.HandView
import com.handvector.pico.core.HVJointOfFinger
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import org.json.JSONObject

/** Window-container id for the dedicated recording, conversion and verification page. */
object JsonWindow {
    const val Id = "HandVectorJson"
}

private val PanelBg = Color(0xFF1C1C1E)
private val PanelBgLight = Color(0xFF2C2C2E)
private val BarBg = Color(0xFF3A3A3C)
private val BarFg = Color(0xFF34C759)
private val TextPrimary = Color.White
private val TextDim = Color(0xFFAEAEB2)
private val Accent = Color(0xFF0A84FF)
private val Danger = Color(0xFFFF453A)
private val MirrorColor = Color(0xFFBF5AF2)

/**
 * Dedicated recording workflow. Its main screen follows the Vision Pro demo's
 * RecordAndMatch layout: left-hand scores, controls in the middle, and right-hand
 * scores. JSON inspection/conversion is a second screen inside the same window.
 */
@Composable
fun JsonPanel() {
    val navigator = LocalSpatialNavigator.current
    val context = LocalContext.current
    val picoJson by MatchStore.lastRecordedJson
    var showJsonPage by remember { mutableStateOf(false) }

    // The persisted source is always the original PICO recording. Merely toggling
    // the viewer to Vision Pro does not overwrite it.
    LaunchedEffect(picoJson) {
        val source = picoJson ?: return@LaunchedEffect
        val name = MatchStore.lastRecordedName.value ?: return@LaunchedEffect
        RecordedGestureStore.save(context, name, source)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PanelBg, RoundedCornerShape(20.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (showJsonPage) "查看录制 JSON" else "录制与检验",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showJsonPage) {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = PanelBgLight, contentColor = TextPrimary),
                        onClick = { showJsonPage = false },
                    ) { Text("返回录制", color = Color.Unspecified, fontSize = 14.sp) }
                }
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = PanelBgLight, contentColor = TextPrimary),
                    onClick = {
                        MatchStore.verificationEnabled.value = false
                        navigator.closeWindowContainer(JsonWindow.Id, tag = "json")
                    },
                ) { Text("关闭", color = Color.Unspecified, fontSize = 14.sp) }
            }
        }

        if (showJsonPage) {
            RecordingJsonPage(context = context)
        } else {
            RecordingWorkspace(onShowJson = { showJsonPage = true })
        }
    }
}

@Composable
private fun RecordingWorkspace(onShowJson: () -> Unit) {
    val recordHand by MatchStore.recordHand
    val recordingStatus by MatchStore.recordingStatus
    val recordRequested by MatchStore.recordRequested
    val recordedHand by MatchStore.lastRecordedHand
    val verificationEnabled by MatchStore.verificationEnabled
    val verification by MatchStore.verificationSnapshot
    val threshold by MatchStore.matchThreshold
    val mirror by MatchStore.mirrorMode
    val cubesVisible by MatchStore.cubesVisible
    val hasRecording = recordedHand != null

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VerificationHandColumn(
            modifier = Modifier.weight(1f),
            title = "左手",
            hand = verification.left,
            enabled = verificationEnabled && hasRecording,
            threshold = threshold,
        )

        Column(
            modifier = Modifier.weight(1.15f).padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("录制控制", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectionButton("左手", recordHand == ActiveHand.LEFT) {
                    MatchStore.recordHand.value = ActiveHand.LEFT
                }
                SelectionButton("右手", recordHand == ActiveHand.RIGHT) {
                    MatchStore.recordHand.value = ActiveHand.RIGHT
                }
            }

            Button(
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (recordRequested) BarBg else Danger,
                    contentColor = Color.White,
                ),
                onClick = {
                    if (!recordRequested && recordingStatus.isBlank()) {
                        MatchStore.recordRequested.value = true
                    }
                },
            ) {
                Text(if (recordRequested) "正在录制…" else "准备录制", color = Color.Unspecified, fontSize = 15.sp)
            }

            Text(
                when {
                    recordingStatus.isNotBlank() -> recordingStatus
                    hasRecording -> "录制完成，可开启实时检验"
                    else -> "选择一只手，倒计时结束后保持手势"
                },
                color = if (recordingStatus.isNotBlank()) Accent else TextDim,
                fontSize = 13.sp,
                fontWeight = if (recordingStatus.isNotBlank()) FontWeight.Bold else FontWeight.Normal,
            )

            SelectionButton("检验录制", verificationEnabled) {
                if (hasRecording) {
                    MatchStore.verificationEnabled.value = !verificationEnabled
                    if (verificationEnabled) {
                        MatchStore.verificationSnapshot.value = com.handvector.pico.MatchSnapshot()
                    }
                }
            }
            Text(
                if (hasRecording) "仅在本页与当前录制匹配，不加入主匹配列表" else "请先完成一次录制",
                color = TextDim,
                fontSize = 11.sp,
            )

            if (verificationEnabled && hasRecording) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    AverageScore("左手", verification.left)
                    AverageScore("右手", verification.right)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectionButton(if (mirror) "镜像：开" else "镜像：关", mirror, MirrorColor) {
                    MatchStore.mirrorMode.value = !mirror
                }
                SelectionButton(if (cubesVisible) "骨架：开" else "骨架：关", cubesVisible) {
                    MatchStore.cubesVisible.value = !cubesVisible
                }
            }

            Spacer(Modifier.height(4.dp))
            Button(
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (picoJsonAvailable()) Accent else BarBg,
                    contentColor = Color.White,
                ),
                onClick = { if (picoJsonAvailable()) onShowJson() },
            ) { Text("查看录制 JSON", color = Color.Unspecified, fontSize = 14.sp) }
        }

        VerificationHandColumn(
            modifier = Modifier.weight(1f),
            title = "右手",
            hand = verification.right,
            enabled = verificationEnabled && hasRecording,
            threshold = threshold,
        )
    }
}

@Composable
private fun VerificationHandColumn(
    modifier: Modifier,
    title: String,
    hand: HandView,
    enabled: Boolean,
    threshold: Float,
) {
    val score = if (enabled) hand.scores.firstOrNull() else null
    Column(
        modifier = modifier
            .background(PanelBgLight, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(
                when {
                    !enabled -> "未检验"
                    !hand.present -> "未检测到"
                    score?.matched == true -> "匹配 ✓"
                    else -> "检验中"
                },
                color = if (score?.matched == true) BarFg else TextDim,
                fontSize = 12.sp,
            )
        }

        RecordingScoreBar("总体", score?.score ?: 0f, score?.matched == true, emphasized = true)
        HVJointOfFinger.entries.take(5).forEach { finger ->
            val value = score?.eachFinger?.get(finger) ?: 0f
            RecordingScoreBar(fingerLabel(finger), value, enabled && hand.present && value >= threshold)
        }

        if (!enabled) {
            Text("开启中央的“检验录制”后显示逐指匹配度", color = TextDim, fontSize = 11.sp)
        } else if (!hand.present) {
            Text("请将手放入追踪范围", color = TextDim, fontSize = 11.sp)
        }
    }
}

@Composable
private fun RecordingScoreBar(label: String, value: Float, matched: Boolean, emphasized: Boolean = false) {
    val fraction = value.coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                label,
                color = if (matched) BarFg else TextPrimary,
                fontSize = if (emphasized) 14.sp else 13.sp,
                fontWeight = if (emphasized || matched) FontWeight.Bold else FontWeight.Normal,
            )
            Text("%.3f".format(value), color = if (matched) BarFg else TextDim, fontSize = 11.sp)
        }
        Box(
            modifier = Modifier.fillMaxWidth().height(if (emphasized) 8.dp else 6.dp)
                .background(BarBg, RoundedCornerShape(4.dp)),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(fraction).height(if (emphasized) 8.dp else 6.dp)
                    .background(if (matched) BarFg else Accent, RoundedCornerShape(4.dp)),
            )
        }
    }
}

@Composable
private fun AverageScore(label: String, hand: HandView) {
    val score = hand.scores.firstOrNull()
    val value = if (hand.present) score?.score else null
    Text(
        "$label：${value?.let { "%.3f".format(it) } ?: "—"}",
        color = if (score?.matched == true) BarFg else TextDim,
        fontSize = 12.sp,
        fontWeight = if (score?.matched == true) FontWeight.Bold else FontWeight.Normal,
    )
}

@Composable
private fun RecordingJsonPage(context: Context) {
    val picoJson by MatchStore.lastRecordedJson
    val visionProJson by MatchStore.lastRecordedVisionProJson
    val showVisionPro by MatchStore.showVisionProJson
    val json = if (showVisionPro) visionProJson ?: picoJson else picoJson
    val prettyJson = remember(json) {
        json?.let { raw -> runCatching { JSONObject(raw).toString(2) }.getOrDefault(raw) }
    }
    var copied by remember(json) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (showVisionPro) "Vision Pro 格式 · 27 关节" else "PICO 格式 · 26 关节",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            SelectionButton("转换为 Vision Pro JSON", showVisionPro) {
                MatchStore.setVisionProJsonSelected(!showVisionPro)
            }
        }

        if (prettyJson == null) {
            Text("还没有录制的手势", color = TextDim, fontSize = 15.sp, modifier = Modifier.weight(1f))
        } else {
            Text(
                prettyJson,
                color = TextDim,
                fontSize = 11.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(PanelBgLight, RoundedCornerShape(8.dp))
                    .padding(10.dp)
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState()),
            )
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                onClick = {
                    copyToClipboard(context, prettyJson)
                    copied = true
                },
            ) { Text(if (copied) "已复制 ✓" else "复制 JSON", color = Color.Unspecified, fontSize = 14.sp) }
        }
    }
}

@Composable
private fun SelectionButton(
    label: String,
    selected: Boolean,
    color: Color = Accent,
    onClick: () -> Unit,
) {
    Button(
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) color else PanelBgLight,
            contentColor = if (selected) Color.White else TextPrimary,
        ),
        onClick = onClick,
    ) {
        Text(if (selected) "$label ✓" else label, color = Color.Unspecified, fontSize = 13.sp)
    }
}

private fun picoJsonAvailable(): Boolean = MatchStore.lastRecordedJson.value != null

private fun fingerLabel(finger: HVJointOfFinger): String = when (finger) {
    HVJointOfFinger.THUMB -> "拇指"
    HVJointOfFinger.INDEX_FINGER -> "食指"
    HVJointOfFinger.MIDDLE_FINGER -> "中指"
    HVJointOfFinger.RING_FINGER -> "无名指"
    HVJointOfFinger.LITTLE_FINGER -> "小指"
    else -> finger.name
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("HandVector recording", text))
}
