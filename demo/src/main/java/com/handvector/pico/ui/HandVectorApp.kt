package com.handvector.pico.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.handvector.pico.BuiltinGestures
import com.handvector.pico.asTarget
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize

/**
 * Top-level spatial app layout. Four containers cooperate:
 *
 *   - DefaultWindowContainer → [HomePanel]     (entry; opens/closes the Stage)
 *   - Stage(HandMatchStage)                    (where hand tracking runs + scores computed)
 *   - WindowContainer(ResultWindow) → [ResultPanel]  (floating scores; opened with the Stage)
 *   - WindowContainer(JsonWindow) → [JsonPanel]      (recording, verification and JSON conversion)
 *
 * State is shared across containers via [MatchStore]. This is what
 * [com.pico.spatial.ui.foundation.dsl.launch] is pointed at from
 * [com.handvector.pico.platform.SpatialApplication].
 */
fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultWindowContainer {
            PicoTheme {
                Bootstrap()
                HomePanel()
            }
        }
        Stage(HandMatchStage.Id) {
            PicoTheme {
                HandMatchStage()
            }
        }
        WindowContainer(
            id = ResultWindow.Id,
            form = Form.Planar,
            defaultSize = WindowContainerSize(760.dp, 820.dp),
        ) {
            PicoTheme {
                ResultPanel()
            }
        }
        WindowContainer(
            id = JsonWindow.Id,
            form = Form.Planar,
            defaultSize = WindowContainerSize(1040.dp, 760.dp),
        ) {
            PicoTheme {
                JsonPanel()
            }
        }
    }

/**
 * Loads the built-in gestures once on first composition and publishes them to
 * [MatchStore] as matching targets. Kept in the default window so the assets are
 * ready before the Stage opens.
 */
@Composable
private fun Bootstrap() {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        // Load built-ins from the library, publish as match targets, and reload any
        // gestures the user recorded in a previous session.
        val entries = BuiltinGestures.load(context)
        MatchStore.builtinTargets.value = entries.map { it.asTarget() }
        RecordedGestureStore.loadAll(context)
    }
}
