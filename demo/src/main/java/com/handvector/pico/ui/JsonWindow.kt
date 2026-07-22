package com.handvector.pico.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handvector.pico.ActiveHand
import com.handvector.pico.HandView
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
private val TextPrimary = Color.White
private val TextDim = Color(0xFFAEAEB2)
private val Accent = Color(0xFF0A84FF)

/**
 * Dedicated recording workflow: capture a PICO pose, inspect/convert its JSON, then
 * explicitly verify live hands against only that recording.
 */
@Composable
fun JsonPanel() {
    val navigator = LocalSpatialNavigator.current
    val context = LocalContext.current
    val recordHand by MatchStore.recordHand
    val recordingStatus by MatchStore.recordingStatus
    val recordedHand by MatchStore.lastRecordedHand
    val verificationEnabled by MatchStore.verificationEnabled
    val verification by MatchStore.verificationSnapshot
    val picoJson by com.handvector.pico.ui.MatchStore.lastRecordedJson
    val visionProJson by com.handvector.pico.ui.MatchStore.lastRecordedVisionProJson
    val showVisionPro by com.handvector.pico.ui.MatchStore.showVisionProJson
    val json = if (showVisionPro) visionProJson ?: picoJson else picoJson
    val prettyJson = remember(json) {
        json?.let { raw -> runCatching { JSONObject(raw).toString(2) }.getOrDefault(raw) }
    }
    var copied by remember { mutableStateOf(false) }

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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("录制与检验", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = PanelBgLight, contentColor = TextPrimary),
                onClick = {
                    MatchStore.verificationEnabled.value = false
                    navigator.closeWindowContainer(JsonWindow.Id, tag = "json")
                },
            ) { Text("关闭", color = Color.Unspecified, fontSize = 14.sp) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SelectionButton("录左手", recordHand == ActiveHand.LEFT) {
                MatchStore.recordHand.value = ActiveHand.LEFT
            }
            SelectionButton("录右手", recordHand == ActiveHand.RIGHT) {
                MatchStore.recordHand.value = ActiveHand.RIGHT
            }
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF453A), contentColor = Color.White),
                onClick = { MatchStore.recordRequested.value = true },
            ) { Text("开始录制", color = Color.Unspecified, fontSize = 14.sp) }
        }

        if (recordingStatus.isNotBlank()) {
            Text(recordingStatus, color = Accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }

        if (recordedHand != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SelectionButton("检验录制", verificationEnabled) {
                    MatchStore.verificationEnabled.value = !verificationEnabled
                    if (verificationEnabled) {
                        MatchStore.verificationSnapshot.value = com.handvector.pico.MatchSnapshot()
                    }
                }
                if (verificationEnabled) {
                    VerificationScore("左手", verification.left)
                    VerificationScore("右手", verification.right)
                } else {
                    Text("默认不参与主手势匹配", color = TextDim, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(2.dp))

        val formatLabel = if (showVisionPro) "Vision Pro · 27 关节" else "PICO · 26 关节"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("录制 JSON · $formatLabel", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (picoJson != null) {
                SelectionButton("Vision Pro JSON", showVisionPro) {
                    MatchStore.setVisionProJsonSelected(!showVisionPro)
                    copied = false
                }
            }
        }

        if (prettyJson == null) {
            Text("还没有录制的手势", color = TextDim, fontSize = 15.sp, modifier = Modifier.weight(1f))
        } else {
            // JSON can be wide (matrix rows) and long, so scroll both ways.
            Text(
                prettyJson,
                color = TextDim,
                fontSize = 11.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(PanelBgLight, RoundedCornerShape(8.dp))
                    .padding(8.dp)
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState()),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                    onClick = {
                        copyToClipboard(context, prettyJson)
                        copied = true
                    },
                ) { Text(if (copied) "已复制 ✓" else "复制", color = Color.Unspecified, fontSize = 14.sp) }
            }
        }
    }
}

@Composable
private fun SelectionButton(label: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Accent else PanelBgLight,
            contentColor = if (selected) Color.White else TextPrimary,
        ),
        onClick = onClick,
    ) {
        Text(if (selected) "$label ✓" else label, color = Color.Unspecified, fontSize = 13.sp)
    }
}

@Composable
private fun VerificationScore(label: String, hand: HandView) {
    val score = hand.scores.firstOrNull()
    val text = when {
        !hand.present -> "$label：未检测到"
        score == null -> "$label：—"
        else -> "$label：%.2f".format(score.score)
    }
    val color = if (score?.matched == true) Color(0xFF30D158) else TextDim
    Text(text, color = color, fontSize = 13.sp, fontWeight = if (score?.matched == true) FontWeight.Bold else FontWeight.Normal)
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("HandVector recording", text))
}
