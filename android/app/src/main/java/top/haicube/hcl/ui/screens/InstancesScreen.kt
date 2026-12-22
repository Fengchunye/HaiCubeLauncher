package top.haicube.hcl.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import top.haicube.hcl.HclViewModel
import top.haicube.hcl.data.GameAccount
import top.haicube.hcl.data.GameInstance
import top.haicube.hcl.data.SkinVariant
import top.haicube.hcl.ui.GameInstallState
import top.haicube.hcl.ui.components.AccountFaceAvatar
import top.haicube.hcl.ui.components.HclCard
import top.haicube.hcl.ui.components.ScreenHeading
import top.haicube.hcl.ui.components.TagChip
import top.haicube.hcl.ui.components.loaderIconRes

@Composable
fun InstancesScreen(
    viewModel: HclViewModel,
    account: GameAccount?,
    instances: List<GameInstance>,
    install: GameInstallState?,
    onOpenDownloads: () -> Unit,
    onImportModpack: () -> Unit,
) {
    var showAccountManager by rememberSaveable { mutableStateOf(false) }
    var detailInstanceId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedInstanceId by viewModel.selectedInstanceId.collectAsStateWithLifecycle()
    val detailInstance = detailInstanceId?.let { id -> instances.firstOrNull { it.id == id } }
    LaunchedEffect(detailInstanceId, instances) {
        if (detailInstanceId != null && detailInstance == null) detailInstanceId = null
    }
    if (showAccountManager) {
        AccountManagerScreen(
            viewModel = viewModel,
            onBack = { showAccountManager = false },
        )
        return
    }
    if (detailInstance != null) {
        InstanceDetailScreen(
            viewModel = viewModel,
            instance = detailInstance,
            install = install,
            onBack = { detailInstanceId = null },
        )
        return
    }
    val orderedInstances = remember(instances) { instances.sortedByDescending { it.favorite } }
    val favorites = orderedInstances.filter { it.favorite }
    val others = orderedInstances.filterNot { it.favorite }
    val instanceListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val toggleFavorite: (GameInstance) -> Unit = { instance ->
        val wasFavorite = instance.favorite
        viewModel.toggleInstanceFavorite(instance.id)
        if (!wasFavorite) {
            scope.launch { instanceListState.animateScrollToItem(3) }
        }
    }
    val selectedInstance = instances.firstOrNull { it.id == selectedInstanceId } ?: orderedInstances.firstOrNull()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = instanceListState,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = if (instances.isEmpty()) 26.dp else 114.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
        item {
            ScreenHeading(
                eyebrow = "HaiCubeLauncher",
                title = "实例管理",
                subtitle = "本地实例与账号",
                trailing = {
                    IconButton(onClick = onOpenDownloads) {
                        Icon(Icons.Filled.Add, contentDescription = "去下载页新建实例")
                    }
                },
            )
        }

        item {
            AccountCard(
                account = account,
                onOpen = { showAccountManager = true },
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "我的实例",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = if (instances.isEmpty()) {
                            "还没有创建实例"
                        } else {
                            "共 ${instances.size} 个实例"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onImportModpack) {
                    Text("导入整合包")
                }
                TextButton(onClick = onOpenDownloads) {
                    Text("新建实例")
                }
            }
        }

        if (instances.isEmpty()) {
            item {
                HclCard(
                    modifier = Modifier.padding(horizontal = 20.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(46.dp),
                            ) {}
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 12.dp),
                        ) {
                            Text(
                                text = "创建第一个实例",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "前往下载页选择 Minecraft 版本，或导入整合包，即可创建本地实例。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onOpenDownloads,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("去下载页选择版本")
                    }
                }
            }
        } else {
            items(favorites, key = { it.id }) { instance ->
                InstanceRow(
                    instance = instance,
                    selected = instance.id == selectedInstance?.id,
                    installState = install?.takeIf { it.instanceId == instance.id },
                    onSelect = { viewModel.selectInstance(instance.id) },
                    onOpenSettings = {
                        viewModel.selectInstance(instance.id)
                        detailInstanceId = instance.id
                    },
                    onToggleFavorite = { toggleFavorite(instance) },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            if (favorites.isNotEmpty() && others.isNotEmpty()) {
                item(key = "favorite-divider") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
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
                InstanceRow(
                    instance = instance,
                    selected = instance.id == selectedInstance?.id,
                    installState = install?.takeIf { it.instanceId == instance.id },
                    onSelect = { viewModel.selectInstance(instance.id) },
                    onOpenSettings = {
                        viewModel.selectInstance(instance.id)
                        detailInstanceId = instance.id
                    },
                    onToggleFavorite = { toggleFavorite(instance) },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }
    }

        if (instances.isNotEmpty()) {
            LaunchCapsule(
                selected = selectedInstance,
                onLaunch = {
                    selectedInstance?.let(viewModel::launchInstance)
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 18.dp),
            )
        }
    }

}

@Composable
private fun AccountCard(
    account: GameAccount?,
    onOpen: () -> Unit,
) {
    HclCard(
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .clickable(onClick = onOpen),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccountFaceAvatar(
                skinFile = account?.skinFile,
                variant = account?.skinVariant ?: SkinVariant.STEVE,
                fallbackText = account?.initial ?: "?",
                contentDescription = account?.let { "${it.name} 的皮肤头像" } ?: "默认皮肤头像",
                modifier = Modifier.size(54.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                Text(
                    text = account?.name ?: "未添加账号",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = account?.typeLabel ?: "离线账号 / 微软账号",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = "进入账号管理",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InstanceRow(
    instance: GameInstance,
    selected: Boolean,
    installState: GameInstallState?,
    onSelect: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val loaderLabel = if (instance.loaderVersion.isBlank()) {
        instance.loader
    } else {
        "${instance.loader} ${instance.loaderVersion}"
    }
    HclCard(
        modifier = modifier.clickable(onClick = onSelect),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(loaderIconRes(instance.loader)),
                contentDescription = "${instance.loader} 实例",
                modifier = Modifier.size(44.dp),
                contentScale = ContentScale.Fit,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = instance.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Minecraft ${instance.minecraftVersion} · $loaderLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Spacer(Modifier.width(4.dp))
                TagChip("当前")
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (instance.favorite) {
                        Icons.Filled.Favorite
                    } else {
                        Icons.Filled.FavoriteBorder
                    },
                    contentDescription = if (instance.favorite) "取消收藏" else "收藏实例",
                    tint = if (instance.favorite) {
                        Color(0xFFE25268)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "实例设置",
                )
            }
        }
        if (installState != null) {
            Spacer(Modifier.height(6.dp))
            if (installState.total > 0) {
                LinearProgressIndicator(
                    progress = {
                        (installState.current.toFloat() / installState.total).coerceIn(0f, 1f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                )
            }
        }
    }
}

@Composable
private fun LaunchCapsule(
    selected: GameInstance?,
    onLaunch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .clickable(enabled = selected != null, onClick = onLaunch)
                .padding(start = 16.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(5.dp))
            Column(Modifier.widthIn(max = 164.dp)) {
                Text(
                    text = "启动",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = selected?.name ?: "选择版本",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun instanceSummary(instance: GameInstance): String {
    return "Minecraft ${instance.minecraftVersion} · " +
        if (instance.loaderVersion.isBlank()) {
            instance.loader
        } else {
            "${instance.loader} ${instance.loaderVersion}"
        }
}

private fun versionTypeLabel(type: String): String {
    return when (type) {
        "release" -> "正式版"
        "snapshot" -> "快照"
        "old_beta" -> "旧测试版"
        "old_alpha" -> "旧版"
        else -> type
    }
}
