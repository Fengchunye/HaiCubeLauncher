package top.haicube.hcl.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.zIndex
import java.io.File
import java.net.URI
import top.haicube.hcl.desktop.DesktopOperationState
import top.haicube.hcl.desktop.LauncherController
import top.haicube.hcl.desktop.data.DesktopAccount
import top.haicube.hcl.desktop.data.LAUNCHER_VISIBILITY_EXIT
import top.haicube.hcl.desktop.data.LAUNCHER_VISIBILITY_MINIMIZE
import top.haicube.hcl.desktop.ui.screens.AccountsScreen
import top.haicube.hcl.desktop.ui.screens.DownloadsScreen
import top.haicube.hcl.desktop.ui.screens.HomeScreen
import top.haicube.hcl.desktop.ui.screens.SettingsScreen
import top.haicube.hcl.desktop.ui.screens.StatusScreen

private enum class DesktopPage(val label: String, val icon: ImageVector) {
    HOME("首页", Icons.Filled.Home),
    ACCOUNTS("账号", Icons.Filled.AccountCircle),
    DOWNLOADS("下载", Icons.Filled.Download),
    STATUS("状态", Icons.Filled.SignalCellularAlt),
    SETTINGS("设置", Icons.Filled.Settings),
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun FrameWindowScope.HclDesktopApp(
    controller: LauncherController,
    windowState: WindowState,
    onClose: () -> Unit,
    onExitLauncher: () -> Unit,
) {
    var page by remember { mutableStateOf(DesktopPage.HOME) }
    val settings by controller.settings.collectAsState()
    val accounts by controller.accounts.collectAsState()
    val instances by controller.instances.collectAsState()
    val skinRevision by controller.skinRevision.collectAsState()
    val operation by controller.operation.collectAsState()
    val updateSuccess by controller.updateSuccessVisible.collectAsState()
    val modpackPrompt by controller.modpackPrompt.collectAsState()
    val modpackProgress by controller.modpackProgress.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val activeAccount = accounts.firstOrNull { it.id == settings.activeAccountId }
    var appliedLauncherVisibility by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(controller) {
        controller.events.collect { message -> snackbarHostState.showSnackbar(message) }
    }
    LaunchedEffect(controller) {
        controller.gameLaunched.collect {
            val behavior = controller.settings.value.launcherVisibility
            appliedLauncherVisibility = behavior
            when (behavior) {
                LAUNCHER_VISIBILITY_MINIMIZE -> windowState.isMinimized = true
                LAUNCHER_VISIBILITY_EXIT -> onExitLauncher()
            }
        }
    }
    LaunchedEffect(controller) {
        controller.gameExited.collect {
            when (appliedLauncherVisibility) {
                LAUNCHER_VISIBILITY_MINIMIZE -> {
                    windowState.isMinimized = false
                    runCatching {
                        window.toFront()
                        window.requestFocus()
                    }
                }
            }
            appliedLauncherVisibility = null
        }
    }
    var dragOver by remember { mutableStateOf(false) }
    val modpackDropTarget = remember(controller) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                dragOver = true
            }

            override fun onMoved(event: DragAndDropEvent) {
                dragOver = true
            }

            override fun onExited(event: DragAndDropEvent) {
                dragOver = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                dragOver = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                dragOver = false
                val files = (event.dragData() as? DragData.FilesList)?.readFiles().orEmpty()
                val dropped = files.asSequence()
                    .mapNotNull { value ->
                        runCatching { File(URI(value)) }.getOrNull()
                            ?: runCatching { File(value) }.getOrNull()
                    }
                    .firstOrNull { file ->
                        file.isFile && file.extension.lowercase() in setOf("zip", "mrpack")
                    } ?: return false
                controller.requestModpackImport(dropped)
                return true
            }
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event -> event.dragData() is DragData.FilesList },
                target = modpackDropTarget,
            ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(Modifier.fillMaxSize()) {
                DesktopTitleBar(windowState, onClose)
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    LeftDock(
                        selected = page,
                        onSelect = { page = it },
                        controller = controller,
                        activeAccount = activeAccount,
                        skinRevision = skinRevision,
                    )
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        Box(Modifier.fillMaxSize().padding(horizontal = 34.dp, vertical = 28.dp)) {
                            AnimatedContent(
                                targetState = page,
                                transitionSpec = { pageSwitchTransition(settings.animationsEnabled) },
                                modifier = Modifier.fillMaxSize(),
                                label = "desktop-page",
                            ) { targetPage ->
                                when (targetPage) {
                                    DesktopPage.HOME -> HomeScreen(
                                        controller = controller,
                                        onOpenDownloads = { page = DesktopPage.DOWNLOADS },
                                        onOpenAccounts = { page = DesktopPage.ACCOUNTS },
                                    )
                                    DesktopPage.ACCOUNTS -> AccountsScreen(controller)
                                    DesktopPage.DOWNLOADS -> DownloadsScreen(controller) { page = DesktopPage.HOME }
                                    DesktopPage.STATUS -> StatusScreen(controller)
                                    DesktopPage.SETTINGS -> SettingsScreen(controller)
                                }
                            }
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(22.dp)
                                .width(350.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.End,
                        ) {
                            OperationOverlay(
                                state = operation,
                                onCancel = controller::cancelOperation,
                                onDismiss = controller::dismissOperationError,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = Modifier.fillMaxWidth(),
                            ) { data ->
                                TopRightNotice(data.visuals.message)
                            }
                        }
                    }
                }
            }
        }
        if (!updateSuccess) UpdateDialog(controller)
        UpdateSuccessDialog(controller)
        modpackPrompt?.let { prompt ->
            ModpackPromptDialog(controller, prompt, instances)
        }
        modpackProgress?.let { progress ->
            ModpackProgressDialog(progress) { controller.cancelModpackOperation() }
        }
        if (dragOver) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 8.dp,
                ) {
                    Text(
                        text = "松开以导入 .zip / .mrpack 整合包",
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun FrameWindowScope.DesktopTitleBar(
    windowState: WindowState,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth().height(TitleBarHeight)
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        WindowDraggableArea(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxSize().padding(start = 22.dp, end = 150.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HclLogo(34.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "HaiCubeLauncher",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Row(
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().zIndex(1f),
        ) {
            WindowControlButton(
                icon = Icons.Filled.Remove,
                contentDescription = "最小化",
                onClick = { windowState.isMinimized = true },
            )
            WindowControlButton(
                icon = Icons.Filled.Close,
                contentDescription = "关闭",
                destructive = true,
                onClick = onClose,
            )
        }
        HorizontalDivider(
            modifier = Modifier.align(Alignment.BottomCenter),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        )
    }
}

@Composable
private fun WindowControlButton(
    icon: ImageVector,
    contentDescription: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val active = hovered || pressed
    val background = when {
        destructive && active -> MaterialTheme.colorScheme.error
        active -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> Color.Transparent
    }
    Box(
        modifier = Modifier.fillMaxHeight().width(WindowControlWidth)
            .background(background)
            .hoverable(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = when {
                destructive && active -> MaterialTheme.colorScheme.onError
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(18.dp),
        )
    }
}

private val TitleBarHeight = 48.dp
private val LeftDockWidth = 236.dp
private val WindowControlWidth = 46.dp

@Composable
private fun LeftDock(
    selected: DesktopPage,
    onSelect: (DesktopPage) -> Unit,
    controller: LauncherController,
    activeAccount: DesktopAccount?,
    skinRevision: Long,
) {
    Surface(
        modifier = Modifier.width(LeftDockWidth).fillMaxHeight(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxSize().padding(top = 16.dp, bottom = 18.dp)) {
            DesktopPage.entries.forEach { item ->
                DockItem(
                    page = item,
                    selected = item == selected,
                    onClick = { onSelect(item) },
                )
            }
            Spacer(Modifier.weight(1f))
            if (activeAccount != null) {
                HclCard(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(),
                    onClick = { onSelect(DesktopPage.ACCOUNTS) },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AccountAvatar(controller, activeAccount, 38.dp, skinRevision)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = activeAccount.nick,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = activeAccount.kind.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "还没有账号",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 26.dp, vertical = 6.dp),
                )
            }
            Text(
                text = "HaiCubeLauncher ${top.haicube.hcl.desktop.DesktopBuildInfo.VERSION}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(horizontal = 26.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun DockItem(
    page: DesktopPage,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.dp).fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = page.icon,
                contentDescription = page.label,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = page.label,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun OperationOverlay(
    state: DesktopOperationState?,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state == null) return
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = state.title,
                    modifier = Modifier.weight(1f),
                    fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.titleMedium,
                )
                TaskCloseButton(
                    onClick = if (state.running) onCancel else onDismiss,
                    contentDescription = if (state.running) "取消任务" else "关闭",
                )
            }
            Spacer(Modifier.height(6.dp))
            if (state.running) {
                Text(
                    text = state.stage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.progress == null) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${(state.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                Text(
                    text = state.error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/** A global event notice, styled and placed like the launch operation card. */
@Composable
private fun TopRightNotice(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(18.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
