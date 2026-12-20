package top.haicube.hcl.desktop

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import java.awt.Dimension
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import top.haicube.hcl.desktop.data.DesktopStore
import top.haicube.hcl.desktop.ui.HclDesktopApp
import top.haicube.hcl.desktop.ui.HclDesktopTheme
import top.haicube.hcl.desktop.ui.rememberResourceImage

fun main() {
    val store = DesktopStore()
    val guard = DesktopSingleInstance.tryAcquire(store)
        ?: run {
            if (DesktopSingleInstance.activateExisting(store)) return
            DesktopSingleInstance.tryAcquire(store) ?: return
        }
    try {
        application {
    val savedPosition = remember { store.loadWindowPosition() }
    val windowState = remember {
        WindowState(
            size = DpSize(1280.dp, 820.dp),
            position = savedPosition?.let { WindowPosition(it.x.dp, it.y.dp) }
                ?: WindowPosition(Alignment.Center),
        )
    }
    val iconBitmap = rememberResourceImage("branding/hcl_logo.png")
    val iconPainter = remember(iconBitmap) { iconBitmap?.let { BitmapPainter(it) } }
    val saveWindowPosition: () -> Unit = {
        (windowState.position as? WindowPosition.Absolute)?.let { position ->
            store.saveWindowPosition(position.x.value, position.y.value)
        }
    }
    val exitLauncher: () -> Unit = {
        saveWindowPosition()
        exitApplication()
    }
    val closeWindow: () -> Unit = exitLauncher
    Window(
        onCloseRequest = closeWindow,
        title = "HaiCubeLauncher",
        state = windowState,
        icon = iconPainter,
        undecorated = true,
    ) {
        val scope = rememberCoroutineScope()
        val controller = remember { LauncherController(store = store, scope = scope) }
        val settings by controller.settings.collectAsState()
        val update by controller.update.collectAsState()
        LaunchedEffect(Unit) {
            runCatching { window.minimumSize = Dimension(1060, 680) }
        }
        LaunchedEffect(update.installRequested) {
            if (update.installRequested) {
                // Give the update helper time to initialize before the old
                // process releases the engine files, then exit completely.
                delay(700)
                saveWindowPosition()
                exitApplication()
            }
        }
        DisposableEffect(window) {
            val listener = object : WindowAdapter() {
                override fun windowOpened(event: WindowEvent) {
                    WindowEffects.applyRoundedCorners(window)
                }
            }
            window.addWindowListener(listener)
            WindowEffects.applyRoundedCorners(window)
            onDispose { window.removeWindowListener(listener) }
        }
        LaunchedEffect(windowState) {
            snapshotFlow { windowState.position }
                .filterIsInstance<WindowPosition.Absolute>()
                .collectLatest { position ->
                    delay(450)
                    store.saveWindowPosition(position.x.value, position.y.value)
                }
        }
        HclDesktopTheme(
            darkTheme = settings.darkTheme,
            accentId = settings.accentId,
        ) {
            HclDesktopApp(
                controller = controller,
                windowState = windowState,
                onClose = closeWindow,
                onExitLauncher = exitLauncher,
            )
        }
    }
        }
    } finally {
        guard.close()
    }
}
