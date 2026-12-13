package com.virtualhub.studio

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.virtualhub.studio.server.StudioEngine
import com.virtualhub.studio.ui.StudioTheme
import com.virtualhub.studio.ui.StudioWorkbench

fun main() = application {
    val engine = remember {
        StudioEngine().apply { start() }
    }

    DisposableEffect(Unit) {
        onDispose {
            engine.close()
        }
    }

    Window(
        onCloseRequest = {
            engine.close()
            exitApplication()
        },
        title = "VirtualHub // Peripheral Studio & Hardware Workbench",
        icon = painterResource("icon.png"),
        state = WindowState(width = 1320.dp, height = 900.dp)
    ) {
        StudioTheme {
            StudioWorkbench(engine = engine)
        }
    }
}
