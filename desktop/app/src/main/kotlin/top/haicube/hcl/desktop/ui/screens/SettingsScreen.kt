package top.haicube.hcl.desktop.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.math.roundToInt
import top.haicube.hcl.desktop.DesktopBuildInfo
import top.haicube.hcl.desktop.LauncherController
import top.haicube.hcl.desktop.data.GameWindowMode
import top.haicube.hcl.desktop.data.INSTANCE_DELETE_FOLDER
import top.haicube.hcl.desktop.data.INSTANCE_DELETE_LIST_ONLY
import top.haicube.hcl.desktop.data.IP_PREFERENCE_IPV4
import top.haicube.hcl.desktop.data.IP_PREFERENCE_IPV6
import top.haicube.hcl.desktop.data.IP_PREFERENCE_SYSTEM
import top.haicube.hcl.desktop.data.MEMORY_MAX_MB
import top.haicube.hcl.desktop.data.MEMORY_MIN_MB
import top.haicube.hcl.desktop.data.MEMORY_MODE_AUTO
import top.haicube.hcl.desktop.data.MEMORY_MODE_MANUAL
import top.haicube.hcl.desktop.data.LAUNCHER_VISIBILITY_EXIT
import top.haicube.hcl.desktop.data.LAUNCHER_VISIBILITY_KEEP
import top.haicube.hcl.desktop.data.LAUNCHER_VISIBILITY_MINIMIZE
import top.haicube.hcl.desktop.data.PROCESS_PRIORITY_ABOVE_NORMAL
import top.haicube.hcl.desktop.data.PROCESS_PRIORITY_BELOW_NORMAL
import top.haicube.hcl.desktop.data.PROCESS_PRIORITY_HIGH
import top.haicube.hcl.desktop.data.PROCESS_PRIORITY_NORMAL
import top.haicube.hcl.desktop.game.AutoMemory
import top.haicube.hcl.desktop.game.JavaRuntime
import top.haicube.hcl.desktop.ui.HCL_ACCENTS
import top.haicube.hcl.desktop.ui.Badge
import top.haicube.hcl.desktop.ui.ChoiceChip
import top.haicube.hcl.desktop.ui.CompactTextField
import top.haicube.hcl.desktop.ui.HclCard
import top.haicube.hcl.desktop.ui.PageHeader
import top.haicube.hcl.desktop.ui.UpdateSettingsCard
import top.haicube.hcl.desktop.ui.pageSwitchTransition

private enum class SettingsCategory(
    val title: String,
    val icon: ImageVector,
) {
    GAME("游戏", Icons.Filled.SportsEsports),
    JAVA("Java", Icons.Filled.Coffee),
    MANAGE("管理", Icons.Filled.Settings),
    LAUNCHER("启动器", Icons.Filled.Home),
    ABOUT("关于", Icons.Filled.Info),
}

@Composable
fun SettingsScreen(controller: LauncherController) {
    val settings by controller.settings.collectAsState()
    var category by remember { mutableStateOf(SettingsCategory.GAME) }

    Column(Modifier.fillMaxSize()) {
        PageHeader(
            title = "设置",
            subtitle = "按类别管理游戏、Java、实例与启动器选项。",
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingsCategory.entries.forEach { item ->
                SettingsNavItem(
                    category = item,
                    selected = item == category,
                    onClick = { category = item },
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AnimatedContent(
                targetState = category,
                transitionSpec = { pageSwitchTransition(settings.animationsEnabled) },
                modifier = Modifier.fillMaxSize(),
                label = "settings-category",
            ) { targetCategory ->
                when (targetCategory) {
                    SettingsCategory.GAME -> GameSettingsPage(controller, settings)
                    SettingsCategory.JAVA -> JavaSettingsPage(controller, settings)
                    SettingsCategory.MANAGE -> ManageSettingsPage(controller, settings)
                    SettingsCategory.LAUNCHER -> LauncherSettingsPage(controller, settings)
                    SettingsCategory.ABOUT -> AboutSettingsPage(controller)
                }
            }
        }
    }
}

@Composable
private fun SettingsNavItem(
    category: SettingsCategory,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = Modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(9.dp))
            Text(
                text = category.title,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun GameSettingsPage(
    controller: LauncherController,
    settings: top.haicube.hcl.desktop.data.DesktopSettings,
) {
    val runtimes by controller.javaRuntimes.collectAsState()
    val scanning by controller.javaScanning.collectAsState()
    LaunchedEffect(Unit) { controller.refreshJavaRuntimes() }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        SettingsCard("启动选项") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("版本隔离（默认）", fontWeight = FontWeight.Bold)
                    Text(
                        if (settings.versionIsolationDefault) {
                            "导入版本使用各自的 versions/<版本> 目录；新建实例使用实例安装路径下的独立数据目录。"
                        } else {
                            "未单独设置的版本共用实例安装路径中的游戏数据目录。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.versionIsolationDefault,
                    onCheckedChange = { checked ->
                        controller.updateSettings { it.copy(versionIsolationDefault = checked) }
                    },
                )
            }
            Spacer(Modifier.height(16.dp))
            Text("游戏窗口启动状态（默认）", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GameWindowMode.entries.forEach { mode ->
                    ChoiceChip(
                        label = mode.label,
                        selected = settings.gameWindowMode == mode,
                        onClick = {
                            controller.updateSettings { it.copy(gameWindowMode = mode) }
                        },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "版本设置可继承全局或单独覆盖。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        SettingsCard("游戏 Java") {
            Text(
                "选择启动 Minecraft 时使用的 Java。默认自动切换，会根据游戏版本和加载器选择合适的运行时。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            GameJavaSelector(
                selectedPath = settings.javaPath,
                runtimes = runtimes,
                scanning = scanning,
                onSelect = { path -> controller.setJavaPath(path) },
            )
        }
        Spacer(Modifier.height(12.dp))
        SettingsCard("启动器可见性（游戏启动后）") {
            Text(
                "游戏启动后让启动器保持当前状态、最小化或直接关闭。选择最小化时，游戏退出后会重新显示启动器；关闭启动器不会结束游戏。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    LAUNCHER_VISIBILITY_KEEP to "保持不变",
                    LAUNCHER_VISIBILITY_MINIMIZE to "最小化",
                    LAUNCHER_VISIBILITY_EXIT to "关闭启动器",
                ).forEach { (value, label) ->
                    ChoiceChip(
                        label = label,
                        selected = settings.launcherVisibility == value,
                        onClick = {
                            controller.updateSettings { it.copy(launcherVisibility = value) }
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        AdvancedLaunchSettingsCard(controller, settings)
        Spacer(Modifier.height(12.dp))
        MemorySettingsCard(controller, settings)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun GameJavaSelector(
    selectedPath: String,
    runtimes: List<JavaRuntime>,
    scanning: Boolean,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = javaSelectionLabel(selectedPath, runtimes, "自动切换")
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("游戏 Java", fontWeight = FontWeight.Bold)
            Text(
                when {
                    selectedPath.isBlank() && scanning && runtimes.isEmpty() ->
                        "当前：自动切换（正在检测 Java…）"
                    selectedPath.isBlank() -> "当前：自动切换"
                    else -> "当前：$selectedLabel"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(selectedLabel)
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text("自动切换") },
                    onClick = {
                        expanded = false
                        onSelect("")
                    },
                )
                runtimes.forEach { runtime ->
                    DropdownMenuItem(
                        text = { Text("Java ${runtime.major} · ${runtime.home.name}") },
                        onClick = {
                            expanded = false
                            onSelect(runtime.home.absolutePath)
                        },
                    )
                }
            }
        }
    }
}

private fun javaSelectionLabel(
    path: String,
    runtimes: List<JavaRuntime>,
    fallback: String,
): String {
    if (path.isBlank()) return fallback
    val runtime = runtimes.firstOrNull { javaRuntimeMatchesPath(it, path) }
    return runtime?.let { "Java ${it.major} · ${it.home.name}" } ?: "自定义路径"
}

private fun javaRuntimeMatchesPath(runtime: JavaRuntime, path: String): Boolean {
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
private fun AdvancedLaunchSettingsCard(
    controller: LauncherController,
    settings: top.haicube.hcl.desktop.data.DesktopSettings,
) {
    var customInfo by remember(settings.launchCustomInfo) {
        mutableStateOf(settings.launchCustomInfo)
    }
    SettingsCard("高级启动选项") {
        Text("自定义信息", fontWeight = FontWeight.Bold)
        Text(
            "显示在 F3 调试屏幕等启动信息中；留空恢复默认的 HaiCubeLauncher 版本信息。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompactTextField(
                value = customInfo,
                onValueChange = { customInfo = it.take(80) },
                placeholder = "默认：HaiCubeLauncher ${DesktopBuildInfo.VERSION}",
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = {
                    controller.updateSettings {
                        it.copy(launchCustomInfo = customInfo.trim().take(80))
                    }
                    controller.notifyUser("自定义信息已保存")
                },
            ) {
                Text("保存")
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("IP 协议偏好", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                IP_PREFERENCE_SYSTEM to "跟随系统",
                IP_PREFERENCE_IPV4 to "优先 IPv4",
                IP_PREFERENCE_IPV6 to "优先 IPv6",
            ).forEach { (value, label) ->
                ChoiceChip(
                    label = label,
                    selected = settings.ipPreference == value,
                    onClick = {
                        controller.updateSettings { it.copy(ipPreference = value) }
                    },
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "仅在遇到 IPv4 / IPv6 连接兼容问题时调整；会为游戏 JVM 添加对应网络参数。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Text("进程优先级", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                PROCESS_PRIORITY_BELOW_NORMAL to "低于正常",
                PROCESS_PRIORITY_NORMAL to "正常",
                PROCESS_PRIORITY_ABOVE_NORMAL to "高于正常",
                PROCESS_PRIORITY_HIGH to "高",
            ).forEach { (value, label) ->
                ChoiceChip(
                    label = label,
                    selected = settings.processPriority == value,
                    onClick = {
                        controller.updateSettings { it.copy(processPriority = value) }
                    },
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "在下次启动 Minecraft 时应用到游戏进程；不提供实时优先级。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MemorySettingsCard(
    controller: LauncherController,
    settings: top.haicube.hcl.desktop.data.DesktopSettings,
) {
    var memoryGb by remember(settings.memoryMb) { mutableStateOf(settings.memoryMb / 1024f) }
    val manualMemory = settings.memoryMode == MEMORY_MODE_MANUAL
    val totalMb = AutoMemory.systemMemoryMb()
    val recommendedMb = AutoMemory.recommendedMb(totalMb)
    SettingsCard("游戏内存") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("内存上限", fontWeight = FontWeight.Bold)
                Text(
                    text = if (manualMemory) {
                        "手动设置：${AutoMemory.formatMb(settings.memoryMb)}；每次启动使用该堆上限。"
                    } else {
                        buildString {
                            append("自动分配：")
                            append(AutoMemory.formatMb(recommendedMb))
                            if (totalMb != null) {
                                append("（本机物理内存约 ")
                                append((totalMb + 511) / 1024)
                                append(" GB）")
                            }
                            append("；每次启动时按本机内存重新计算。")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Badge(if (manualMemory) "手动" else "自动")
        }
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MemoryModeChoice(
                label = "自动分配",
                selected = !manualMemory,
                onClick = {
                    controller.updateSettings { it.copy(memoryMode = MEMORY_MODE_AUTO) }
                },
            )
            MemoryModeChoice(
                label = "手动设置",
                selected = manualMemory,
                onClick = {
                    controller.updateSettings { it.copy(memoryMode = MEMORY_MODE_MANUAL) }
                },
            )
        }
        if (manualMemory) {
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = memoryGb.coerceIn(1f, 16f),
                    onValueChange = { memoryGb = it },
                    onValueChangeFinished = {
                        controller.updateSettings {
                            it.copy(
                                memoryMb = (memoryGb.roundToInt() * 1024)
                                    .coerceIn(MEMORY_MIN_MB, MEMORY_MAX_MB),
                            )
                        }
                    },
                    valueRange = 1f..16f,
                    steps = 14,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "${memoryGb.roundToInt()} GB",
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(64.dp),
                )
            }
        }
    }
}

@Composable
private fun JavaSettingsPage(
    controller: LauncherController,
    settings: top.haicube.hcl.desktop.data.DesktopSettings,
) {
    var javaPath by remember(settings.javaPath) { mutableStateOf(settings.javaPath) }
    val runtimes by controller.javaRuntimes.collectAsState()
    val scanning by controller.javaScanning.collectAsState()
    LaunchedEffect(Unit) { controller.refreshJavaRuntimes() }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        SettingsCard("手动 Java 路径") {
            Text(
                "这里可以直接填写或导入 java.exe 路径；游戏分类中的“游戏 Java”默认为自动切换，也可以选择下面检测到的运行时。兼容所选版本的 Java 会优先使用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompactTextField(
                    value = javaPath,
                    onValueChange = { javaPath = it },
                    placeholder = "例如 C:\\Program Files\\Java\\jdk-25\\bin\\java.exe",
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = { controller.setJavaPath(javaPath) },
                ) {
                    Text("保存")
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = controller::refreshJavaRuntimes,
                    enabled = !scanning,
                ) {
                    if (scanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(7.dp))
                        Text("检测中…")
                    } else {
                        Text("自动检测 Java")
                    }
                }
                OutlinedButton(
                    onClick = {
                        val chosen = chooseJavaExecutable()
                        if (chosen != null && !chosen.name.equals("java.exe", ignoreCase = true)) {
                            controller.notifyUser("请选择 Java 的 bin\\java.exe")
                        } else if (chosen != null) {
                            controller.setJavaPath(chosen.absolutePath)
                            controller.notifyUser("已设置手动 Java：${chosen.absolutePath}")
                        }
                    },
                ) {
                    Text("手动导入 Java…")
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "如果版本要求的 Java 主版本没有安装，HCL 会从 Adoptium 下载对应的 Windows x64 Temurin JRE 并验证 SHA-256。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        SettingsCard("已检测到的 Java（${runtimes.size}）") {
            if (scanning && runtimes.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("正在查找本机 Java…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (runtimes.isEmpty()) {
                Text(
                    "没有检测到可用的 Java。可以点击“自动检测 Java”重试，或手动导入 java.exe。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    runtimes.forEach { runtime ->
                        JavaRuntimeRow(runtime)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun JavaRuntimeRow(runtime: JavaRuntime) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Badge("Java ${runtime.major}")
            if (runtime.manual) {
                Spacer(Modifier.width(6.dp))
                Badge("手动")
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = runtime.executable.absolutePath,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ManageSettingsPage(
    controller: LauncherController,
    settings: top.haicube.hcl.desktop.data.DesktopSettings,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        SettingsCard("首页实例删除") {
            Text(
                "首页实例右侧垃圾桶按钮的删除方式",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    label = "只从列表删除",
                    selected = settings.instanceDeleteMode == INSTANCE_DELETE_LIST_ONLY,
                    onClick = {
                        controller.updateSettings { it.copy(instanceDeleteMode = INSTANCE_DELETE_LIST_ONLY) }
                    },
                )
                ChoiceChip(
                    label = "删除实例文件夹",
                    selected = settings.instanceDeleteMode == INSTANCE_DELETE_FOLDER,
                    onClick = {
                        controller.updateSettings { it.copy(instanceDeleteMode = INSTANCE_DELETE_FOLDER) }
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "只从列表删除：移除 HCL 的实例记录，保留游戏文件、模组和存档。\n" +
                    "删除实例文件夹：永久删除该实例的隔离游戏数据和版本核心文件夹，再从列表移除；共享游戏数据目录不会删除。\n" +
                    "实例设置页中的两种删除按钮不受此处影响。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        SettingsCard("下载源") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (settings.downloadSource == "official") {
                    Button(onClick = {}) { Text("官方源") }
                } else {
                    OutlinedButton(onClick = {
                        controller.updateSettings { it.copy(downloadSource = "official") }
                    }) { Text("官方源") }
                }
                if (settings.downloadSource == "bmclapi") {
                    Button(onClick = {}) { Text("BMCLAPI 镜像") }
                } else {
                    OutlinedButton(onClick = {
                        controller.updateSettings { it.copy(downloadSource = "bmclapi") }
                    }) { Text("BMCLAPI 镜像") }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "镜像覆盖 Mojang 版本清单、客户端、依赖库、资源和 Fabric 元数据，失败时会自动回退官方源。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        SettingsCard("数据目录") {
            Text(
                text = "启动器配置：${controller.configRoot.absolutePath}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "账户与用户数据：${controller.dataRoot.absolutePath}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "游戏目录固定在：${controller.minecraftDirectory.absolutePath}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = controller::openConfigFolder) {
                    Text("打开配置目录")
                }
                OutlinedButton(onClick = controller::openDataFolder) {
                    Text("打开用户数据目录")
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "settings.json、实例记录和窗口位置保存在 EXE 所在目录的 .hcl 文件夹；accounts.json、DPAPI 加密登录令牌、皮肤/披风缓存、Java 运行时、缓存与日志保存在用户目录。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LauncherSettingsPage(
    controller: LauncherController,
    settings: top.haicube.hcl.desktop.data.DesktopSettings,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        SettingsCard("外观") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("深色主题", fontWeight = FontWeight.Bold)
                    Text(
                        "界面使用深色配色，适合夜间启动游戏。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.darkTheme,
                    onCheckedChange = { checked ->
                        controller.updateSettings { it.copy(darkTheme = checked) }
                    },
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("界面切换动画", fontWeight = FontWeight.Bold)
                    Text(
                        "页面、设置分类和实例分类切换时播放淡入滑动动画；关闭后立即切换。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.animationsEnabled,
                    onCheckedChange = { checked ->
                        controller.updateSettings { it.copy(animationsEnabled = checked) }
                    },
                )
            }
            Spacer(Modifier.height(16.dp))
            Text("强调色", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HCL_ACCENTS.forEach { accent ->
                    val selected = settings.accentId == accent.id
                    Surface(
                        onClick = {
                            controller.updateSettings { it.copy(accentId = accent.id) }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) accent.color else MaterialTheme.colorScheme.surfaceContainer,
                        border = if (selected) BorderStroke(1.dp, accent.color) else null,
                    ) {
                        Text(
                            text = accent.name,
                            color = if (selected) {
                                if (accent.color.luminanceSimple() > 0.56f) {
                                    Color.Black
                                } else {
                                    Color.White
                                }
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        UpdateSettingsCard(controller)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AboutSettingsPage(controller: LauncherController) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        SettingsCard("HaiCubeLauncher") {
            Text(
                text = "版本 ${DesktopBuildInfo.VERSION}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "基于 Millida Launcher 开源内核；Windows 桌面层负责进程、原生 DLL、DPAPI 凭据存储和界面。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "配置：${controller.configRoot.absolutePath}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "用户数据：${controller.dataRoot.absolutePath}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    HclCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun MemoryModeChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Text(
            text = label,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
        )
    }
}

private fun chooseJavaExecutable(): File? {
    val chooser = JFileChooser().apply {
        dialogTitle = "选择 Java 的 java.exe"
        fileSelectionMode = JFileChooser.FILES_ONLY
        isAcceptAllFileFilterUsed = false
        fileFilter = FileNameExtensionFilter("Java 可执行文件 (*.exe)", "exe")
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile
    } else {
        null
    }
}

private fun androidx.compose.ui.graphics.Color.luminanceSimple(): Float =
    0.2126f * red + 0.7152f * green + 0.0722f * blue
