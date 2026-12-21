package top.haicube.hcl.desktop.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage
import top.haicube.hcl.desktop.LauncherController
import top.haicube.hcl.desktop.data.DesktopInstance
import top.haicube.hcl.desktop.data.DesktopInstanceContentItem
import top.haicube.hcl.desktop.data.DesktopInstanceContentKind
import top.haicube.hcl.desktop.data.DesktopSettings
import top.haicube.hcl.desktop.data.GameWindowMode
import top.haicube.hcl.desktop.data.effectiveIsolation
import top.haicube.hcl.desktop.data.effectiveWindowMode
import top.haicube.hcl.desktop.game.JavaRuntime
import top.haicube.hcl.desktop.ui.Badge
import top.haicube.hcl.desktop.ui.ConfirmDialog
import top.haicube.hcl.desktop.ui.HclCard
import top.haicube.hcl.desktop.ui.pageSwitchTransition

private enum class InstanceSection(
    val title: String,
    val icon: ImageVector,
    val contentKind: DesktopInstanceContentKind? = null,
) {
    OVERVIEW("概览", Icons.Filled.Home),
    GAME_SETTINGS("游戏设置", Icons.Filled.Settings),
    MODS("模组", Icons.Filled.Extension, DesktopInstanceContentKind.MOD),
    RESOURCE_PACKS("资源包", Icons.Filled.Palette, DesktopInstanceContentKind.RESOURCEPACK),
    SHADERS("光影包", Icons.Filled.Brush, DesktopInstanceContentKind.SHADER),
    SAVES("存档", Icons.Filled.Folder, DesktopInstanceContentKind.SAVE),
    ADVANCED("高级管理", Icons.Filled.DeleteForever),
}

@Composable
fun InstanceSettingsScreen(
    controller: LauncherController,
    instance: DesktopInstance,
    onBack: () -> Unit,
) {
    var section by remember(instance.id) { mutableStateOf(InstanceSection.OVERVIEW) }
    val contentRevision by controller.contentRevision.collectAsState()
    val settings by controller.settings.collectAsState()

    Column(Modifier.fillMaxSize()) {
        InstanceSettingsHeader(
            instance = instance,
            onBack = onBack,
            onOpenFolder = { controller.openInstanceFolder(instance.id) },
        )
        Spacer(Modifier.height(12.dp))
        InstanceNavigation(
            section = section,
            onSelect = { section = it },
        )
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AnimatedContent(
                targetState = section,
                transitionSpec = { pageSwitchTransition(settings.animationsEnabled) },
                modifier = Modifier.fillMaxSize(),
                label = "instance-section",
            ) { targetSection ->
                when (targetSection) {
                    InstanceSection.OVERVIEW -> InstanceOverviewPage(controller, instance)
                    InstanceSection.GAME_SETTINGS -> InstanceGameSettingsPage(controller, instance, settings)
                    InstanceSection.MODS,
                    InstanceSection.RESOURCE_PACKS,
                    InstanceSection.SHADERS,
                    InstanceSection.SAVES -> {
                        val kind = targetSection.contentKind ?: DesktopInstanceContentKind.MOD
                        InstanceContentPage(
                            controller = controller,
                            instance = instance,
                            kind = kind,
                            contentRevision = contentRevision,
                        )
                    }
                    InstanceSection.ADVANCED -> InstanceAdvancedPage(controller, instance)
                }
            }
        }
    }
}

@Composable
private fun InstanceNavigation(
    section: InstanceSection,
    onSelect: (InstanceSection) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InstanceNavigationItem(InstanceSection.OVERVIEW, section, onSelect)
        InstanceNavigationItem(InstanceSection.GAME_SETTINGS, section, onSelect)
        InstanceNavigationItem(InstanceSection.MODS, section, onSelect)
        InstanceNavigationItem(InstanceSection.RESOURCE_PACKS, section, onSelect)
        InstanceNavigationItem(InstanceSection.SHADERS, section, onSelect)
        InstanceNavigationItem(InstanceSection.SAVES, section, onSelect)
        InstanceNavigationItem(InstanceSection.ADVANCED, section, onSelect)
    }
}

@Composable
private fun InstanceNavigationItem(
    item: InstanceSection,
    selected: InstanceSection,
    onSelect: (InstanceSection) -> Unit,
) {
    val isSelected = item == selected
    Surface(
        onClick = { onSelect(item) },
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        contentColor = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = Modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(9.dp))
            Text(
                text = item.title,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun InstanceSettingsHeader(
    instance: DesktopInstance,
    onBack: () -> Unit,
    onOpenFolder: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回首页")
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = "实例设置",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = instance.name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        OutlinedButton(onClick = onOpenFolder) {
            Icon(Icons.Filled.FolderOpen, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("打开文件夹")
        }
    }
}

@Composable
private fun InstanceOverviewPage(
    controller: LauncherController,
    instance: DesktopInstance,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        HclCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = instance.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = instanceSummary(instance),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Badge(
                            text = if (instance.gameInstalled) "游戏核心已就绪" else "游戏核心未完成",
                            color = if (instance.gameInstalled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            container = if (instance.gameInstalled) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "已启动 ${instance.launchCount} 次",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Button(
                    onClick = {
                        controller.selectInstance(instance.id)
                        controller.launchInstance(instance.id)
                    },
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (instance.gameInstalled) "启动" else "安装并启动")
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        HclCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text(
                    text = "快捷方式",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { controller.openInstanceFolder(instance.id) }) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("实例文件夹")
                    }
                    OutlinedButton(onClick = { controller.openInstanceSavesFolder(instance.id) }) {
                        Icon(Icons.Filled.Folder, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("存档文件夹")
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun InstanceGameSettingsPage(
    controller: LauncherController,
    instance: DesktopInstance,
    settings: DesktopSettings,
) {
    val runtimes by controller.javaRuntimes.collectAsState()
    LaunchedEffect(Unit) { controller.refreshJavaRuntimes() }
    val globalJavaLabel = selectedJavaOptionLabel(settings.javaPath, runtimes, "自动切换")
    val instanceJavaLabel = selectedJavaOptionLabel(instance.javaPath, runtimes, "跟随全局")

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        HclCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text(
                    text = "游戏设置",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.height(10.dp))
                SettingDropdownRow(
                    label = "版本隔离",
                    hint = "当前：${if (instance.effectiveIsolation(settings)) "独立游戏数据目录" else "共享游戏数据目录"}",
                    value = when (instance.isolated) {
                        null -> "跟随全局"
                        true -> "开启"
                        false -> "关闭"
                    },
                    options = listOf(
                        "跟随全局" to { controller.setInstanceIsolation(instance.id, null) },
                        "开启" to { controller.setInstanceIsolation(instance.id, true) },
                        "关闭" to { controller.setInstanceIsolation(instance.id, false) },
                    ),
                )
                Spacer(Modifier.height(8.dp))
                SettingDropdownRow(
                    label = "游戏窗口",
                    hint = "当前：${instance.effectiveWindowMode(settings).label}",
                    value = instance.windowMode?.label ?: "跟随全局",
                    options = buildList {
                        add("跟随全局" to { controller.setInstanceWindowMode(instance.id, null) })
                        GameWindowMode.entries.forEach { mode ->
                            add(mode.label to { controller.setInstanceWindowMode(instance.id, mode) })
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
                SettingDropdownRow(
                    label = "游戏 Java",
                    hint = if (instance.javaPath.isBlank()) {
                        "当前：跟随全局（$globalJavaLabel）"
                    } else {
                        "当前：$instanceJavaLabel；不兼容时会自动改用合适版本"
                    },
                    value = if (instance.javaPath.isBlank()) "跟随全局" else instanceJavaLabel,
                    options = buildList {
                        add("跟随全局" to { controller.setInstanceJavaPath(instance.id, "") })
                        runtimes.forEach { runtime ->
                            add(
                                javaRuntimeOptionLabel(runtime) to {
                                    controller.setInstanceJavaPath(instance.id, runtime.home.absolutePath)
                                },
                            )
                        }
                    },
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun InstanceContentPage(
    controller: LauncherController,
    instance: DesktopInstance,
    kind: DesktopInstanceContentKind,
    contentRevision: Long,
) {
    var contentItems by remember(instance.id, kind) { mutableStateOf<List<DesktopInstanceContentItem>>(emptyList()) }
    var loading by remember(instance.id, kind) { mutableStateOf(true) }
    var selectionMode by remember(instance.id, kind) { mutableStateOf(false) }
    var selected by remember(instance.id, kind) { mutableStateOf<Set<String>>(emptySet()) }
    var pendingSingleDelete by remember(instance.id, kind) { mutableStateOf<DesktopInstanceContentItem?>(null) }
    var pendingBatchDelete by remember(instance.id, kind) { mutableStateOf(false) }
    val contentFocusRequester = remember(instance.id, kind) { FocusRequester() }
    val pasteChordHeld = remember(instance.id, kind) { booleanArrayOf(false) }

    LaunchedEffect(instance.id, kind, contentRevision) {
        loading = true
        val loaded = controller.listInstanceContent(instance.id, kind)
        contentItems = loaded
        selected = selected.intersect(loaded.mapTo(HashSet()) { it.name })
        loading = false
    }
    LaunchedEffect(instance.id, kind) {
        runCatching { contentFocusRequester.requestFocus() }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(contentFocusRequester)
            .onFocusChanged { if (!it.hasFocus) pasteChordHeld[0] = false }
            .onPreviewKeyEvent { event ->
                val pasteCombo = event.isCtrlPressed && event.key == Key.V
                when {
                    event.type == KeyEventType.KeyUp && event.key == Key.V -> {
                        pasteChordHeld[0] = false
                        false
                    }
                    event.type == KeyEventType.KeyDown && pasteCombo -> {
                        if (!pasteChordHeld[0]) {
                            pasteChordHeld[0] = true
                            controller.pasteClipboardToInstanceContent(instance.id, kind)
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "${kind.label} · ${contentItems.size} 项",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = kindHint(kind),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!selectionMode) {
                        TextButton(
                            onClick = {
                                selectionMode = true
                                selected = emptySet()
                            },
                            enabled = contentItems.isNotEmpty(),
                        ) {
                            Text("多选")
                        }
                    }
                }
                if (!selectionMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                controller.openInstanceContentFolder(instance.id, kind)
                            },
                        ) {
                            Icon(
                                Icons.Filled.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("打开${kind.label}文件夹")
                        }
                        OutlinedButton(
                            onClick = {
                                controller.pasteClipboardToInstanceContent(instance.id, kind)
                            },
                        ) {
                            Icon(
                                Icons.Filled.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("粘贴剪贴板文件")
                        }
                        if (kind.canImport) {
                            TextButton(
                                onClick = {
                                    val source = chooseInstanceContentFile(
                                        kind,
                                        controller.contentDownloadDirectory(),
                                    )
                                    if (source != null) {
                                        controller.importInstanceContent(instance.id, kind, source)
                                    }
                                },
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("添加")
                            }
                        }
                    }
                }
            }
        }
        if (!selectionMode && kind.canToggle && contentItems.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    TextButton(
                        onClick = {
                            controller.setInstanceContentEnabledBatch(
                                instance.id,
                                kind,
                                contentItems.mapTo(HashSet()) { it.name },
                                true,
                            )
                        },
                    ) {
                        Text("全部启用")
                    }
                    TextButton(
                        onClick = {
                            controller.setInstanceContentEnabledBatch(
                                instance.id,
                                kind,
                                contentItems.mapTo(HashSet()) { it.name },
                                false,
                            )
                        },
                    ) {
                        Text("全部禁用")
                    }
                }
            }
        }
        if (selectionMode) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "已选 ${selected.size} 项",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    TextButton(onClick = { selected = contentItems.mapTo(HashSet()) { it.name } }) {
                        Text("全选")
                    }
                    TextButton(onClick = { selected = emptySet() }) {
                        Text("清空")
                    }
                    if (kind.canToggle) {
                        TextButton(
                            onClick = {
                                controller.setInstanceContentEnabledBatch(
                                    instance.id,
                                    kind,
                                    selected,
                                    true,
                                )
                                selectionMode = false
                                selected = emptySet()
                            },
                            enabled = selected.isNotEmpty(),
                        ) {
                            Text("启用")
                        }
                        TextButton(
                            onClick = {
                                controller.setInstanceContentEnabledBatch(
                                    instance.id,
                                    kind,
                                    selected,
                                    false,
                                )
                                selectionMode = false
                                selected = emptySet()
                            },
                            enabled = selected.isNotEmpty(),
                        ) {
                            Text("禁用")
                        }
                    }
                    TextButton(
                        onClick = { pendingBatchDelete = true },
                        enabled = selected.isNotEmpty(),
                    ) {
                        Text("删除所选")
                    }
                    TextButton(
                        onClick = {
                            selectionMode = false
                            selected = emptySet()
                        },
                    ) {
                        Text("结束多选")
                    }
                }
            }
        }
        when {
            loading -> item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "正在读取${kind.label}…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            contentItems.isEmpty() -> item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = emptyContentHint(kind),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> items(contentItems, key = { it.name }) { item ->
                InstanceContentRow(
                    item = item,
                    kind = kind,
                    selectionMode = selectionMode,
                    selected = item.name in selected,
                    onSelect = {
                        selected = if (item.name in selected) {
                            selected - item.name
                        } else {
                            selected + item.name
                        }
                    },
                    onToggle = { enabled ->
                        controller.setInstanceContentEnabled(
                            instance.id,
                            kind,
                            item.name,
                            enabled,
                        )
                    },
                    onDelete = { pendingSingleDelete = item },
                )
            }
        }
    }

    pendingSingleDelete?.let { item ->
        ConfirmDialog(
            title = "删除${kind.label}",
            message = "确定删除“${item.displayName}”吗？此操作无法恢复。",
            confirmLabel = "删除",
            onConfirm = {
                controller.deleteInstanceContent(instance.id, kind, item.name)
                pendingSingleDelete = null
            },
            onDismiss = { pendingSingleDelete = null },
        )
    }
    if (pendingBatchDelete) {
        ConfirmDialog(
            title = "删除所选${kind.label}",
            message = "确定删除已选的 ${selected.size} 项${kind.label}吗？此操作无法恢复。",
            confirmLabel = "删除",
            onConfirm = {
                val names = selected.toList()
                pendingBatchDelete = false
                selectionMode = false
                selected = emptySet()
                controller.deleteInstanceContentBatch(instance.id, kind, names.toSet())
            },
            onDismiss = { pendingBatchDelete = false },
        )
    }
}

@Composable
private fun InstanceAdvancedPage(
    controller: LauncherController,
    instance: DesktopInstance,
) {
    var confirmRemove by remember { mutableStateOf(false) }
    var confirmDeleteFolder by remember { mutableStateOf(false) }
    val deleteTargets = controller.instanceFolderDeleteTargets(instance.id)

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        HclCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text(
                    text = "从列表中删除",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "只移除 HCL 的实例记录，不删除 Minecraft 版本文件夹、模组、存档或配置。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { confirmRemove = true }) {
                    Text("从列表中删除")
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        HclCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text(
                    text = "删除实例文件夹",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "删除该实例的隔离游戏数据目录和版本核心文件夹，然后从列表移除。共享的游戏数据目录不会被删除；如果其他实例共用同一版本文件夹，也会一并受影响。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (deleteTargets.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        deleteTargets.forEach { target ->
                            Text(
                                text = target.absolutePath,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { confirmDeleteFolder = true },
                    enabled = deleteTargets.isNotEmpty(),
                ) {
                    Icon(Icons.Filled.DeleteForever, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("删除实例文件夹")
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmRemove) {
        ConfirmDialog(
            title = "警告：从列表中删除",
            message = "确定从 HCL 实例列表删除“${instance.name}”吗？游戏文件会被保留。",
            confirmLabel = "删除",
            onConfirm = {
                confirmRemove = false
                controller.deleteInstance(instance.id)
            },
            onDismiss = { confirmRemove = false },
        )
    }
    if (confirmDeleteFolder) {
        ConfirmDialog(
            title = "警告：删除实例文件夹",
            message = "以下文件夹及其中的全部内容将被永久删除，无法恢复：\n" +
                deleteTargets.joinToString("\n") { it.absolutePath } +
                "\n\n共享游戏数据目录不会删除。",
            confirmLabel = "永久删除",
            onConfirm = {
                confirmDeleteFolder = false
                controller.deleteInstanceFolderAndRecord(instance.id)
            },
            onDismiss = { confirmDeleteFolder = false },
        )
    }
}

private fun selectedJavaOptionLabel(
    path: String,
    runtimes: List<JavaRuntime>,
    fallback: String,
): String {
    if (path.isBlank()) return fallback
    val runtime = runtimes.firstOrNull { runtimeMatchesJavaPath(it, path) }
    return runtime?.let(::javaRuntimeOptionLabel) ?: "自定义路径"
}

private fun javaRuntimeOptionLabel(runtime: JavaRuntime): String =
    "Java ${runtime.major} · ${runtime.home.name}"

private fun runtimeMatchesJavaPath(runtime: JavaRuntime, path: String): Boolean {
    fun normalize(file: File): String =
        runCatching { file.canonicalPath }
            .getOrElse { file.absolutePath }
            .trimEnd('\\', '/')
            .lowercase()

    val target = path.trim().trimEnd('\\', '/').lowercase()
    if (target.isEmpty()) return false
    return target == normalize(runtime.home) ||
        target == normalize(runtime.executable) ||
        target == normalize(runtime.launchExecutable)
}

@Composable
private fun SettingDropdownRow(
    label: String,
    hint: String,
    value: String,
    options: List<Pair<String, () -> Unit>>,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(value)
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                options.forEach { (option, action) ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            expanded = false
                            action()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun InstanceContentRow(
    item: DesktopInstanceContentItem,
    kind: DesktopInstanceContentKind,
    selectionMode: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    HclCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = if (selectionMode) onSelect else null,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = null,
                    modifier = Modifier.size(30.dp),
                )
                Spacer(Modifier.width(10.dp))
            }
            ContentIcon(item = item, kind = kind)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (item.isDirectory) "文件夹" else formatBytes(item.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!item.enabled) {
                        Badge(
                            text = "已禁用",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            container = MaterialTheme.colorScheme.surfaceContainerHigh,
                        )
                    }
                }
            }
            if (!selectionMode) {
                if (kind.canToggle) {
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = item.enabled, onCheckedChange = onToggle)
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "删除${item.displayName}",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

private fun chooseInstanceContentFile(
    kind: DesktopInstanceContentKind,
    startDirectory: File,
): File? {
    val initial = startDirectory.takeIf { it.isDirectory }
        ?: File(System.getProperty("user.home"))
    val chooser = JFileChooser(initial).apply {
        dialogTitle = "添加${kind.label}"
        fileSelectionMode = JFileChooser.FILES_ONLY
        isAcceptAllFileFilterUsed = false
        fileFilter = FileNameExtensionFilter(
            "${kind.label} (${kind.acceptedExtensions.joinToString(" / ") { ".$it" }})",
            *kind.acceptedExtensions.toTypedArray(),
        )
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile
    } else {
        null
    }
}

private val contentIconCache = ConcurrentHashMap<String, ImageBitmap>()

@Composable
private fun rememberContentIcon(iconFile: File?): ImageBitmap? {
    val path = iconFile?.absolutePath
    val state = produceState<ImageBitmap?>(
        initialValue = path?.let(contentIconCache::get),
        key1 = path,
    ) {
        if (iconFile == null || path == null) return@produceState
        contentIconCache[path]?.let { cached ->
            value = cached
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = iconFile.readBytes()
                SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
            }.getOrNull()?.also { bitmap ->
                if (contentIconCache.size >= MAX_CACHED_CONTENT_ICONS) contentIconCache.clear()
                contentIconCache[path] = bitmap
            }
        }
    }
    return state.value
}

@Composable
private fun ContentIcon(
    item: DesktopInstanceContentItem,
    kind: DesktopInstanceContentKind,
) {
    val icon = rememberContentIcon(item.iconFile)
    Box(
        modifier = Modifier.size(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        } else {
            Icon(
                imageVector = contentIcon(kind),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

private fun contentIcon(kind: DesktopInstanceContentKind): ImageVector = when (kind) {
    DesktopInstanceContentKind.MOD -> Icons.Filled.Extension
    DesktopInstanceContentKind.SHADER -> Icons.Filled.Brush
    DesktopInstanceContentKind.RESOURCEPACK -> Icons.Filled.Palette
    DesktopInstanceContentKind.SAVE -> Icons.Filled.Folder
}

private const val MAX_CACHED_CONTENT_ICONS = 512

private fun instanceSummary(instance: DesktopInstance): String {
    val loader = if (instance.loaderVersion.isBlank()) {
        instance.loader
    } else {
        "${instance.loader} ${instance.loaderVersion}"
    }
    return "Minecraft ${instance.minecraftVersion} · $loader"
}

private fun kindHint(kind: DesktopInstanceContentKind): String = when (kind) {
    DesktopInstanceContentKind.MOD -> "可启用/禁用模组；支持添加 .jar / .zip；Ctrl+V 粘贴剪贴板文件"
    DesktopInstanceContentKind.SHADER -> "支持 .zip 光影包和文件夹；Ctrl+V 粘贴；需要 Iris 或 OptiFine 生效"
    DesktopInstanceContentKind.RESOURCEPACK -> "支持 .zip 资源包和文件夹；Ctrl+V 粘贴剪贴板文件"
    DesktopInstanceContentKind.SAVE -> "世界存档目录；Ctrl+V 粘贴剪贴板中的存档文件夹"
}

private fun emptyContentHint(kind: DesktopInstanceContentKind): String = when (kind) {
    DesktopInstanceContentKind.MOD -> "还没有模组文件，点击“添加”或粘贴剪贴板文件。"
    DesktopInstanceContentKind.SHADER -> "还没有光影包，点击“添加”或粘贴剪贴板文件。"
    DesktopInstanceContentKind.RESOURCEPACK -> "还没有资源包，点击“添加”或粘贴剪贴板文件。"
    DesktopInstanceContentKind.SAVE -> "还没有世界存档。可粘贴剪贴板中的存档文件夹（Ctrl+V）。"
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 0) return ""
    return when {
        bytes >= 1_000_000_000L -> "${bytes / 1_000_000_000L} GB"
        bytes >= 1_000_000L -> "${bytes / 100_000 / 10.0} MB"
        bytes >= 1_000L -> "${bytes / 1_000L} KB"
        else -> "$bytes B"
    }
}
