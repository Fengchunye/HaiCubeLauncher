package top.haicube.hcl.desktop.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.launch
import top.haicube.hcl.desktop.LauncherController
import top.haicube.hcl.desktop.data.DesktopAccount
import top.haicube.hcl.desktop.data.DesktopAccountKind
import top.haicube.hcl.desktop.data.DesktopInstance
import top.haicube.hcl.desktop.data.LauncherPaths
import top.haicube.hcl.desktop.game.MinecraftInstallation
import top.haicube.hcl.desktop.game.MinecraftInstallationScanner
import top.haicube.hcl.desktop.ui.AccountAvatar
import top.haicube.hcl.desktop.ui.Badge
import top.haicube.hcl.desktop.ui.HclCard
import top.haicube.hcl.desktop.ui.NewInstanceDialog
import top.haicube.hcl.desktop.ui.PageHeader

@Composable
fun HomeScreen(
    controller: LauncherController,
    onOpenDownloads: () -> Unit,
    onOpenAccounts: () -> Unit,
) {
    val accounts by controller.accounts.collectAsState()
    val instances by controller.instances.collectAsState()
    val settings by controller.settings.collectAsState()
    val skinRevision by controller.skinRevision.collectAsState()
    val runningGameCount by controller.runningGameCount.collectAsState()
    val activeAccount = accounts.firstOrNull { it.id == settings.activeAccountId }
    var showNewInstance by remember { mutableStateOf(false) }
    var importInstallation by remember { mutableStateOf<MinecraftInstallation?>(null) }
    var settingsInstanceId by remember { mutableStateOf<String?>(null) }
    val orderedInstances = instances.sortedByDescending { it.favorite }
    val favorites = orderedInstances.filter { it.favorite }
    val others = orderedInstances.filterNot { it.favorite }
    val instanceListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val toggleFavorite: (DesktopInstance) -> Unit = { instance ->
        val wasFavorite = instance.favorite
        controller.toggleInstanceFavorite(instance.id)
        if (!wasFavorite) {
            scope.launch { instanceListState.animateScrollToItem(0) }
        }
    }
    val selectedInstance = instances.firstOrNull { it.id == settings.selectedInstanceId }
        ?: orderedInstances.firstOrNull()

    fun pickMinecraftFolder(startDirectory: File?) {
        val folder = chooseMinecraftDirectory(startDirectory) ?: return
        val detected = MinecraftInstallationScanner.detect(folder)
        if (detected == null) {
            controller.notifyUser("未检测到可导入的 .minecraft 版本")
        } else {
            importInstallation = detected
        }
    }

    val openImport: () -> Unit = {
        pickMinecraftFolder(
            LauncherPaths.executableDirectory()
                ?: MinecraftInstallationScanner.defaultMinecraftDir()?.parentFile,
        )
    }

    val settingsInstance = settingsInstanceId?.let { id ->
        instances.firstOrNull { it.id == id }
    }
    if (settingsInstance != null) {
        InstanceSettingsScreen(
            controller = controller,
            instance = settingsInstance,
            onBack = { settingsInstanceId = null },
        )
        return
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(
                title = "首页",
                subtitle = if (activeAccount == null) {
                    "先添加一个账号，再安装并启动 Minecraft。"
                } else {
                    "点击右下角启动胶囊选择版本并启动；首次启动会自动补齐游戏文件。"
                },
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onOpenDownloads) { Text("版本下载") }
                        OutlinedButton(onClick = openImport) {
                            Icon(
                                Icons.Filled.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("导入实例")
                        }
                        Button(onClick = { showNewInstance = true }) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("新建实例")
                        }
                    }
                },
            )
            Spacer(Modifier.height(18.dp))
            AccountOverview(activeAccount, controller, skinRevision, onOpenAccounts)
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "实例",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (instances.isEmpty()) "还没有实例" else "共 ${instances.size} 个实例",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
            if (instances.isEmpty()) {
                HclCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "还没有实例",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "新建一个 Minecraft 实例，首次启动时会自动下载游戏核心、依赖和资源。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showNewInstance = true }) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("新建实例")
                            }
                            OutlinedButton(onClick = openImport) {
                                Icon(
                                    Icons.Filled.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("导入实例")
                            }
                            OutlinedButton(onClick = onOpenDownloads) { Text("浏览版本") }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = instanceListState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    items(favorites, key = { it.id }) { instance ->
                        InstanceCapsuleRow(
                            instance = instance,
                            selected = instance.id == selectedInstance?.id,
                            onSelect = { controller.selectInstance(instance.id) },
                            onToggleFavorite = { toggleFavorite(instance) },
                            onOpenSettings = {
                                controller.selectInstance(instance.id)
                                settingsInstanceId = instance.id
                            },
                        )
                    }
                    if (favorites.isNotEmpty() && others.isNotEmpty()) {
                        item(key = "favorite-divider") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                )
                                Text(
                                    text = "未收藏",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                )
                            }
                        }
                    }
                    items(others, key = { it.id }) { instance ->
                        InstanceCapsuleRow(
                            instance = instance,
                            selected = instance.id == selectedInstance?.id,
                            onSelect = { controller.selectInstance(instance.id) },
                            onToggleFavorite = { toggleFavorite(instance) },
                            onOpenSettings = {
                                controller.selectInstance(instance.id)
                                settingsInstanceId = instance.id
                            },
                        )
                    }
                }
            }
        }
        if (instances.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (runningGameCount > 0) {
                    StopAllGamesButton(
                        runningGameCount = runningGameCount,
                        onClick = controller::stopAllRunningGames,
                    )
                }
                LaunchCapsule(
                    instances = orderedInstances,
                    selected = selectedInstance,
                    onSelect = { controller.selectInstance(it) },
                    onLaunch = {
                        selectedInstance?.let { instance ->
                            controller.selectInstance(instance.id)
                            controller.launchInstance(instance.id)
                        }
                    },
                )
            }
        }
    }

    if (showNewInstance) {
        NewInstanceDialog(
            controller = controller,
            onDismiss = { showNewInstance = false },
        )
    }
    importInstallation?.let { installation ->
        MinecraftImportDialog(
            controller = controller,
            installation = installation,
            onDismiss = { importInstallation = null },
            onChooseOther = {
                pickMinecraftFolder(importInstallation?.gameDir)
            },
        )
    }
}

@Composable
private fun AccountOverview(
    account: DesktopAccount?,
    controller: LauncherController,
    skinRevision: Long,
    onOpenAccounts: () -> Unit,
) {
    HclCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpenAccounts,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (account != null) {
                AccountAvatar(controller, account, 62.dp, skinRevision)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = account.nick,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Spacer(Modifier.width(8.dp))
                        Badge(account.kind.label)
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = when (account.kind) {
                            DesktopAccountKind.OFFLINE -> "本地离线账号"
                            DesktopAccountKind.MICROSOFT -> "正版登录"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onOpenAccounts) { Text("管理账号") }
            } else {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "还没有账号",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "添加离线账号或登录 Microsoft 正版账号后即可启动游戏。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = onOpenAccounts) { Text("添加账号") }
            }
        }
    }
}

@Composable
private fun InstanceCapsuleRow(
    instance: DesktopInstance,
    selected: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        append(instance.name)
                    }
                    append("  ")
                    withStyle(
                        SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    ) {
                        append(instanceSummary(instance))
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Spacer(Modifier.width(8.dp))
                Badge("当前")
            }
            Spacer(Modifier.width(2.dp))
            CompactIconButton(
                onClick = onToggleFavorite,
                icon = if (instance.favorite) {
                    Icons.Filled.Favorite
                } else {
                    Icons.Filled.FavoriteBorder
                },
                description = if (instance.favorite) "取消收藏" else "收藏实例",
                tint = if (instance.favorite) {
                    Color(0xFFE25268)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            CompactIconButton(
                onClick = onOpenSettings,
                icon = Icons.Filled.Settings,
                description = "实例设置",
            )
        }
    }
}

@Composable
private fun CompactIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    description: String,
    tint: Color? = null,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(36.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint ?: LocalContentColor.current,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun StopAllGamesButton(
    runningGameCount: Int,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(54.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shadowElevation = 8.dp,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.PowerSettingsNew,
                contentDescription = if (runningGameCount == 1) {
                    "结束运行中的 Minecraft 实例"
                } else {
                    "结束全部 $runningGameCount 个运行中的 Minecraft 实例"
                },
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun LaunchCapsule(
    instances: List<DesktopInstance>,
    selected: DesktopInstance?,
    onSelect: (String) -> Unit,
    onLaunch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 0f else 180f,
        animationSpec = tween(durationMillis = 160),
        label = "launchCapsuleArrow",
    )
    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shadowElevation = 8.dp,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clickable(enabled = selected != null, onClick = onLaunch)
                        .padding(start = 18.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.widthIn(min = 126.dp, max = 164.dp)) {
                        Text(
                            text = "启动",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                        )
                        Text(
                            text = selected?.name ?: "选择版本",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(34.dp)
                        .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.28f)),
                )
                Box(
                    modifier = Modifier
                        .clickable { expanded = true }
                        .padding(horizontal = 12.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = "选择版本",
                        modifier = Modifier.rotate(arrowRotation),
                    )
                }
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            instances.forEach { instance ->
                val isSelected = instance.id == selected?.id
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = instance.name,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = instanceSummary(instance),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    leadingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "当前版本",
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        onSelect(instance.id)
                        expanded = false
                    },
                )
            }
        }
    }
}

private fun instanceSummary(instance: DesktopInstance): String = buildString {
    append("Minecraft ")
    append(instance.minecraftVersion)
    append(" · ")
    append(instance.loader)
    if (instance.loaderVersion.isNotBlank()) {
        append(' ')
        append(instance.loaderVersion)
    }
}
