package com.handvector.pico.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator

/** Window-container id for the JSON viewer. */
object JsonWindow {
    const val Id = "HandVectorJson"
}

private val PanelBg = Color(0xFF1C1C1E)
private val PanelBgLight = Color(0xFF2C2C2E)
private val TextPrimary = Color.White
private val TextDim = Color(0xFFAEAEB2)
private val Accent = Color(0xFF0A84FF)

/**
 * A floating window that shows the JSON string of the most recent recording, with a
 * copy-to-clipboard button. Opened from [ResultPanel] via the navigator.
 */
@Composable
fun JsonPanel() {
    val navigator = LocalSpatialNavigator.current
    val context = LocalContext.current
    val json by com.handvector.pico.ui.MatchStore.lastRecordedJson
    var copied by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PanelBg, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("录制 JSON", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (json == null) {
            Text("还没有录制的手势", color = TextDim, fontSize = 15.sp)
        } else {
            // JSON can be wide (matrix rows) and long, so scroll both ways.
            Text(
                json!!,
                color = TextDim,
                fontSize = 11.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PanelBgLight, RoundedCornerShape(8.dp))
                    .padding(8.dp)
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState()),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                    onClick = {
                        copyToClipboard(context, json!!)
                        copied = true
                    },
                ) { Text(if (copied) "已复制 ✓" else "复制", color = Color.Unspecified, fontSize = 14.sp) }
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = PanelBgLight, contentColor = TextPrimary),
                    onClick = { navigator.closeWindowContainer(JsonWindow.Id, tag = "json") },
                ) { Text("关闭", color = Color.Unspecified, fontSize = 14.sp) }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("HandVector recording", text))
}
