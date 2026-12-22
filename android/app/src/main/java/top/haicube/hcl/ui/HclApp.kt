package top.haicube.hcl.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import top.haicube.hcl.BuildConfig
import top.haicube.hcl.HclViewModel
import top.haicube.hcl.ui.components.HclLogo
import top.haicube.hcl.ui.screens.BootstrapScreen
import top.haicube.hcl.ui.screens.DownloadsScreen
import top.haicube.hcl.ui.screens.InstancesScreen
import top.haicube.hcl.ui.screens.SettingsScreen
import top.haicube.hcl.ui.screens.StatusScreen

private data class DockItem(
    val tab: HclTab,
    val icon: ImageVector,
)

private val DOCK_ITEMS = listOf(
    DockItem(HclTab.INSTANCES, Icons.Filled.Home),
    DockItem(HclTab.DOWNLOADS, Icons.Filled.Download),
    DockItem(HclTab.STATUS, Icons.Filled.Dns),
    DockItem(HclTab.SETTINGS, Icons.Filled.Tune),
)

@Composable
fun HclApp(viewModel: HclViewModel) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        HclAppContent(viewModel)
    }
}

@Composable
private fun HclAppContent(viewModel: HclViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val instances by viewModel.instances.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()
    val updateSuccess by viewModel.updateSuccessVisible.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val bootstrap by viewModel.bootstrap.collectAsStateWithLifecycle()
    val install by viewModel.install.collectAsStateWithLifecycle()
    val modpackImport by viewModel.modpackImport.collectAsStateWithLifecycle()
    val modpackPrompt by viewModel.modpackPrompt.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = HclTab.INSTANCES.ordinal,
        pageCount = { HclTab.entries.size },
    )
    val pageStateHolder = rememberSaveableStateHolder()
    val homeRequests by AppNavigation.homeRequests.collectAsStateWithLifecycle()
    var handledHomeRequest by rememberSaveable { mutableStateOf(0) }
    var homeResetGeneration by rememberSaveable { mutableStateOf(0) }
    val currentTab = HclTab.entries[pagerState.currentPage]
    val goToTab: (HclTab) -> Unit = { tab ->
        scope.launch {
            if (settings.animationsEnabled) {
                pagerState.animateScrollToPage(tab.ordinal)
            } else {
                pagerState.scrollToPage(tab.ordinal)
            }
        }
    }
    val modpackPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importModpack(uri)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(homeRequests) {
        if (homeRequests > handledHomeRequest) {
            handledHomeRequest = homeRequests
            homeResetGeneration += 1
            pagerState.scrollToPage(HclTab.INSTANCES.ordinal)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (!settings.loaded) {
            SplashScreen()
        } else if (!settings.bootstrapCompleted) {
            BootstrapScreen(viewModel = viewModel, state = bootstrap)
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        key = { page -> HclTab.entries[page].name },
                        userScrollEnabled = settings.animationsEnabled,
                    ) { page ->
                        val tab = HclTab.entries[page]
                        val stateKey = if (tab == HclTab.INSTANCES) {
                            "instances-$homeResetGeneration"
                        } else {
                            tab.name
                        }
                        pageStateHolder.SaveableStateProvider(stateKey) {
                            when (tab) {
                                HclTab.INSTANCES -> InstancesScreen(
                                    viewModel = viewModel,
                                    account = account,
                                    instances = instances,
                                    install = install,
                                    onOpenDownloads = { goToTab(HclTab.DOWNLOADS) },
                                    onImportModpack = { modpackPicker.launch(arrayOf("*/*")) },
                                )
                                HclTab.DOWNLOADS -> DownloadsScreen(
                                    viewModel = viewModel,
                                    downloads = downloads,
                                    instances = instances,
                                    onOpenInstances = { goToTab(HclTab.INSTANCES) },
                                    onImportModpack = { modpackPicker.launch(arrayOf("*/*")) },
                                )
                                HclTab.STATUS -> StatusScreen(
                                    viewModel = viewModel,
                                    state = status,
                                    refreshSeconds = HclViewModel.STATUS_REFRESH_SECONDS,
                                    twoColumns = settings.statusTwoColumns,
                                    onTwoColumnsChange = viewModel::setStatusTwoColumns,
                                )
                                HclTab.SETTINGS -> SettingsScreen(
                                    viewModel = viewModel,
                                    settings = settings,
                                    update = update,
                                )
                            }
                        }
                    }
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .widthIn(max = 350.dp),
                    ) { data ->
                        TopRightNotice(data.visuals.message)
                    }
                }
                BottomDock(
                    selected = currentTab,
                    onSelect = goToTab,
                )
            }
        }

        if (update.dialogVisible && !updateSuccess && settings.bootstrapCompleted) {
            UpdateDialog(viewModel, update)
        }
        if (updateSuccess && settings.bootstrapCompleted) {
            AlertDialog(
                onDismissRequest = { viewModel.dismissUpdateSuccess() },
                title = {
                    Text(
                        text = "更新成功",
                        fontWeight = FontWeight.ExtraBold,
                    )
                },
                text = {
                    Text("已更新到 HaiCubeLauncher ${BuildConfig.VERSION_NAME}。")
                },
                confirmButton = {
                    Button(onClick = { viewModel.dismissUpdateSuccess() }) {
                        Text("知道了")
                    }
                },
            )
        }
        modpackImport?.let { state ->
            ModpackImportDialog(state)
        }
        modpackPrompt?.let { prompt ->
            ModpackPromptDialog(
                prompt = prompt,
                instances = instances,
                versions = downloads.versions,
                loadingVersions = downloads.loadingVersions,
                onLoadVersions = { viewModel.loadMinecraftVersions() },
                onLoadLoaderVersions = viewModel::loadModpackLoaderVersions,
                onConfirm = { name, targetId, gameVersion, loader, loaderVersion ->
                    viewModel.confirmModpackPrompt(
                        name = name,
                        targetInstanceId = targetId,
                        gameVersion = gameVersion,
                        loader = loader,
                        loaderVersion = loaderVersion,
                    )
                },
                onDismiss = viewModel::cancelModpackPrompt,
            )
        }
    }
}

/** A global event notice, styled and placed like the desktop launch operation card. */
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

@Composable
private fun ModpackImportDialog(state: ModpackImportState) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("导入整合包") },
        text = {
            Column {
                Text(
                    text = state.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = state.stage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                if (state.total > 0) {
                    Text(
                        text = "${state.current}/${state.total}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = {
                            (state.current.toFloat() / state.total).coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (state.progress != null) {
                    Text(
                        text = "${(state.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "支持 Modrinth .mrpack、CurseForge 清单、MultiMC/Prism 与通用 ZIP；新实例完成后会下载游戏核心。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {}, enabled = false) {
                Text("导入中…")
            }
        },
    )
}

@Composable
private fun SplashScreen() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HclLogo(76.dp)
        Spacer(Modifier.height(18.dp))
        Text(
            text = "HaiCubeLauncher",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
        )
        Spacer(Modifier.height(14.dp))
        CircularProgressIndicator(Modifier.size(24.dp))
    }
}

@Composable
private fun BottomDock(
    selected: HclTab,
    onSelect: (HclTab) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DOCK_ITEMS.forEach { item ->
                val isSelected = selected == item.tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSelect(item.tab) }
                        .background(
                            if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        )
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.tab.label,
                        modifier = Modifier.size(22.dp),
                        tint = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = item.tab.label,
                        modifier = Modifier.padding(top = 2.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = 10.5.sp,
                        lineHeight = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateDialog(
    viewModel: HclViewModel,
    update: UpdateUiState,
) {
    val latest = update.latest ?: return
    AlertDialog(
        onDismissRequest = { viewModel.dismissUpdateDialog() },
        title = {
            Text(
                text = "发现新版本 v${latest.versionName}",
                fontWeight = FontWeight.ExtraBold,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "当前 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) → 最新 v${latest.versionName} (${latest.versionCode})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                if (latest.notes.isEmpty()) {
                    Text(
                        text = "常规改进与修复",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    latest.notes.forEach { note ->
                        Row(modifier = Modifier.padding(bottom = 6.dp)) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = note,
                                modifier = Modifier.padding(start = 7.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                if (update.downloading) {
                    Spacer(Modifier.height(8.dp))
                    if (update.progress > 0f) {
                        LinearProgressIndicator(
                            progress = { update.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        text = if (update.progress > 0f) {
                            "正在下载更新包… ${(update.progress * 100).toInt()}%"
                        } else {
                            "正在下载更新包…"
                        },
                        modifier = Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (update.downloadedFile != null && !update.downloading) {
                    Text(
                        text = "安装包已下载并通过 SHA-256 校验，可以安装。",
                        modifier = Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (update.error != null && !update.downloading) {
                    Text(
                        text = "更新失败：${update.error}",
                        modifier = Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            when {
                update.downloadedFile != null && !update.downloading -> {
                    Button(
                        onClick = { viewModel.installDownloadedUpdate() },
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("安装更新")
                    }
                }
                update.downloading -> {
                    Button(
                        onClick = {},
                        enabled = false,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("下载中…")
                    }
                }
                else -> {
                    Button(
                        onClick = { viewModel.downloadUpdate() },
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("立即更新")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                Text("稍后")
            }
        },
    )
}
