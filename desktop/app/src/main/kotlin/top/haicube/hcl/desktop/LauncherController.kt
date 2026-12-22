package top.haicube.hcl.desktop

import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.millida.launcher.core.GameLayout
import net.millida.launcher.core.account.DeviceCodePrompt
import net.millida.launcher.core.account.DevicePoll
import net.millida.launcher.core.account.GameSession
import net.millida.launcher.core.account.MicrosoftAuth
import net.millida.launcher.core.account.MicrosoftSignInRequired
import net.millida.launcher.core.account.OfflineAuth
import net.millida.launcher.core.http.DownloadSource
import net.millida.launcher.core.http.Downloader
import net.millida.launcher.core.http.RemoteFile
import net.millida.launcher.core.loader.ForgeVersions
import net.millida.launcher.core.loader.LoaderMirror
import net.millida.launcher.core.loader.LoaderVersion
import net.millida.launcher.core.loader.MetaLoaderInstaller
import net.millida.launcher.core.loader.NeoForgeVersions
import net.millida.launcher.core.mojang.HostProfile
import net.millida.launcher.core.mojang.VersionManifest
import net.millida.launcher.core.mojang.VersionResolver
import net.millida.launcher.core.packs.PackArchive
import net.millida.launcher.core.packs.PackContent
import net.millida.launcher.core.packs.PackFormat
import net.millida.launcher.core.skins.MsCape
import net.millida.launcher.core.skins.TexturePng
import net.millida.launcher.core.servers.ServerPing
import top.haicube.hcl.desktop.data.DesktopAccount
import top.haicube.hcl.desktop.data.DesktopAccountKind
import top.haicube.hcl.desktop.data.DesktopCustomServer
import top.haicube.hcl.desktop.data.DesktopInstance
import top.haicube.hcl.desktop.data.DesktopInstanceContentItem
import top.haicube.hcl.desktop.data.DesktopInstanceContentKind
import top.haicube.hcl.desktop.data.DesktopInstanceContentManager
import top.haicube.hcl.desktop.data.DesktopInstanceContentPasteResult
import top.haicube.hcl.desktop.data.DesktopModrinthFile
import top.haicube.hcl.desktop.data.DesktopModpackArchiveReader
import top.haicube.hcl.desktop.data.DesktopModpackContentInstaller
import top.haicube.hcl.desktop.data.ParsedDesktopModpack
import top.haicube.hcl.desktop.data.desktopPackFormatLabel
import top.haicube.hcl.desktop.data.DesktopSettings
import top.haicube.hcl.desktop.data.DesktopStore
import top.haicube.hcl.desktop.data.DesktopVault
import top.haicube.hcl.desktop.data.DesktopWindowsRelease
import top.haicube.hcl.desktop.data.GameWindowMode
import top.haicube.hcl.desktop.data.INSTANCE_DELETE_FOLDER
import top.haicube.hcl.desktop.data.INSTANCE_DELETE_LIST_ONLY
import top.haicube.hcl.desktop.data.LAUNCHER_VISIBILITY_MINIMIZE
import top.haicube.hcl.desktop.data.MEMORY_MAX_MB
import top.haicube.hcl.desktop.data.MEMORY_MIN_MB
import top.haicube.hcl.desktop.data.MEMORY_MODE_AUTO
import top.haicube.hcl.desktop.data.MEMORY_MODE_MANUAL
import top.haicube.hcl.desktop.data.SkinVariant
import top.haicube.hcl.desktop.data.UPDATE_CHECK_DAILY
import top.haicube.hcl.desktop.data.UPDATE_CHECK_DEFAULT
import top.haicube.hcl.desktop.data.UPDATE_CHECK_INTERVALS
import top.haicube.hcl.desktop.data.UPDATE_CHECK_LAUNCH
import top.haicube.hcl.desktop.data.UPDATE_CHECK_MONTHLY
import top.haicube.hcl.desktop.data.UPDATE_CHECK_WEEKLY
import top.haicube.hcl.desktop.game.GameLauncher
import top.haicube.hcl.desktop.game.JavaRuntime
import top.haicube.hcl.desktop.game.JavaRuntimeManager
import top.haicube.hcl.desktop.game.MicrosoftSkinService
import top.haicube.hcl.desktop.game.MinecraftInstallation
import top.haicube.hcl.desktop.game.MinecraftInstallationScanner
import top.haicube.hcl.desktop.game.MinecraftProfile
import top.haicube.hcl.desktop.game.RunningGameTracker
import top.haicube.hcl.desktop.update.WindowsUpdater

data class DesktopMicrosoftLoginState(
    val starting: Boolean = false,
    val userCode: String? = null,
    val verificationUri: String = "",
    val error: String? = null,
)

data class DesktopOperationState(
    val title: String,
    val stage: String,
    val progress: Float? = null,
    val running: Boolean = true,
    val error: String? = null,
)

data class DesktopModpackPrompt(
    val id: Long,
    val title: String,
    val fileName: String,
    val defaultName: String,
    val formatLabel: String,
    val isGeneric: Boolean,
)

data class DesktopModpackProgress(
    val fileName: String,
    val stage: String,
    val progress: Float? = null,
    val current: Int = 0,
    val total: Int = 0,
)

private sealed interface PendingDesktopModpack {
    val fileName: String

    data class Archive(
        override val fileName: String,
        val workDir: File,
        val parsed: ParsedDesktopModpack,
    ) : PendingDesktopModpack

    data class Download(
        override val fileName: String,
        val displayName: String,
        val file: DesktopModrinthFile,
    ) : PendingDesktopModpack
}

private val APP_LOADERS = setOf("Vanilla", "Fabric", "Forge", "NeoForge")

data class DesktopUpdateState(
    val checking: Boolean = false,
    val latest: DesktopWindowsRelease? = null,
    val available: Boolean = false,
    val dialogVisible: Boolean = false,
    val downloading: Boolean = false,
    val preparing: Boolean = false,
    val progress: Float = 0f,
    val preparedDir: String? = null,
    val error: String? = null,
    val installRequested: Boolean = false,
)

data class DesktopCapeState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val capes: List<MsCape> = emptyList(),
    val busyCapeId: String? = null,
    val error: String? = null,
    val revision: Long = 0L,
) {
    val activeCape: MsCape? get() = capes.firstOrNull { it.active }
}

object DesktopBuildInfo {
    const val VERSION = "2.5.3"
    const val VERSION_CODE = 61
    const val MICROSOFT_CLIENT_ID = "b9255dfc-01d9-45a9-8f57-d6d37d9aa58e"
    const val DEFAULT_SERVER_URL = "https://hcl.fengchunye.top"

    /** The update/status service is fixed; HCL_DESKTOP_SERVER_URL exists only for development. */
    val serverUrl: String
        get() = System.getenv("HCL_DESKTOP_SERVER_URL")
            ?.trim()
            ?.trimEnd('/')
            ?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?: DEFAULT_SERVER_URL
}

/**
 * Application-wide state for the Windows launcher. It deliberately owns no
 * Compose objects so every long-running operation (login, Java download, game
 * installation) can be tested without the UI.
 */
class LauncherController(
    private val store: DesktopStore = DesktopStore(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
) {
    private val vault = DesktopVault(store.vaultDir)
    private val microsoftAuth = MicrosoftAuth(Downloader.shared(), DesktopBuildInfo.MICROSOFT_CLIENT_ID)
    private val skinService = MicrosoftSkinService(store)
    private val javaManager = JavaRuntimeManager(store)
    private val gameLauncher = GameLauncher(store, javaManager)
    private val runningGames = RunningGameTracker()
    private val updater = WindowsUpdater(store)
    private val refreshLock = Mutex()
    private val skinSyncs = mutableSetOf<String>()
    private val profileSkinUploadJobs = mutableMapOf<String, Job>()
    private var loginJob: Job? = null
    private var launchJob: Job? = null
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var updateCheckSuppressedUntil = 0L
    private val modpackReader = DesktopModpackArchiveReader()
    private var modpackJob: Job? = null
    private var contentPasteJob: Job? = null
    private var autoImportJob: Job? = null
    private var pendingModpack: PendingDesktopModpack? = null
    private var modpackPromptId = 0L

    val settings = MutableStateFlow(store.loadSettings())
    val accounts = MutableStateFlow(store.loadAccounts())
    val instances = MutableStateFlow(store.loadInstances())
    val login = MutableStateFlow<DesktopMicrosoftLoginState?>(null)
    val operation = MutableStateFlow<DesktopOperationState?>(null)
    val modpackPrompt = MutableStateFlow<DesktopModpackPrompt?>(null)
    val modpackProgress = MutableStateFlow<DesktopModpackProgress?>(null)
    val update = MutableStateFlow(DesktopUpdateState())
    val skinRevision = MutableStateFlow(0L)
    /** Number of Minecraft processes launched during this launcher session. */
    val runningGameCount: StateFlow<Int> = runningGames.count
    val capeStates = MutableStateFlow<Map<String, DesktopCapeState>>(emptyMap())
    val contentRevision = MutableStateFlow(0L)
    val updateSuccessVisible = MutableStateFlow(false)
    val events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    /** Emitted after a Minecraft process has successfully started. */
    val gameLaunched = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    /** Emitted after a started Minecraft process exits. */
    val gameExited = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val javaRuntimes = MutableStateFlow<List<JavaRuntime>>(emptyList())
    val javaScanning = MutableStateFlow(false)
    private var javaScanGeneration = 0
    private var javaScanJob: Job? = null

    init {
        // Keep the portable game folder discoverable beside the launcher EXE.
        runCatching { store.installationRoot().mkdirs() }
        val hadSettings = store.hasSettings()
        val previousVersionCode = settings.value.lastLaunchedVersionCode
        if (
            (previousVersionCode > 0 && previousVersionCode < DesktopBuildInfo.VERSION_CODE) ||
            (previousVersionCode == 0 && hadSettings && DesktopBuildInfo.VERSION_CODE > 1)
        ) {
            updateSuccessVisible.value = true
        }
        if (previousVersionCode != DesktopBuildInfo.VERSION_CODE) {
            updateSettings { it.copy(lastLaunchedVersionCode = DesktopBuildInfo.VERSION_CODE) }
        }
        if (settings.value.launcherVisibility == LEGACY_LAUNCHER_VISIBILITY_HIDE) {
            updateSettings { it.copy(launcherVisibility = LAUNCHER_VISIBILITY_MINIMIZE) }
        }
        normalizeSelections()
        accounts.value
            .filter { it.kind == DesktopAccountKind.MICROSOFT && it.autoSkin }
            .forEach { account -> startMicrosoftSkinSync(account, null) }
        startUpdateScheduler()
        startMinecraftAutoImport()
    }

    fun activeAccount(): DesktopAccount? =
        accounts.value.firstOrNull { it.id == settings.value.activeAccountId }

    fun activeInstance(): DesktopInstance? =
        instances.value.firstOrNull { it.id == settings.value.selectedInstanceId }

    fun skinFileFor(account: DesktopAccount): File = store.skinFile(account.id)

    fun openDataFolder() {
        runCatching {
            store.root.mkdirs()
            Desktop.getDesktop().open(store.root)
        }.onFailure {
            notify("无法打开数据目录：${it.message ?: "未知错误"}")
        }
    }

    fun openConfigFolder() {
        runCatching {
            store.configDir.mkdirs()
            Desktop.getDesktop().open(store.configDir)
        }.onFailure {
            notify("无法打开配置目录：${it.message ?: "未知错误"}")
        }
    }

    val dataRoot: File get() = store.root
    val configRoot: File get() = store.configDir
    val minecraftDirectory: File get() = store.installationRoot()
    val serverUrl: String get() = DesktopBuildInfo.serverUrl

    fun contentInstallDirectory(instanceId: String, projectType: String): File? {
        val instance = instances.value.firstOrNull { it.id == instanceId } ?: return null
        val folder = when (projectType) {
            "mod" -> "mods"
            "resourcepack" -> "resourcepacks"
            "shader" -> "shaderpacks"
            else -> return null
        }
        return File(store.ensureGameDataDir(instance, settings.value), folder).also { it.mkdirs() }
    }

    fun contentDownloadDirectory(): File =
        File(System.getProperty("user.home"), "Downloads/HCL").also { it.mkdirs() }

    suspend fun listInstanceContent(
        instanceId: String,
        kind: DesktopInstanceContentKind,
    ): List<DesktopInstanceContentItem> = withContext(Dispatchers.IO) {
        val instance = instances.value.firstOrNull { it.id == instanceId } ?: return@withContext emptyList()
        runCatching {
            DesktopInstanceContentManager.list(
                store.ensureGameDataDir(instance, settings.value),
                kind,
                store.cacheDir,
            )
        }.getOrDefault(emptyList())
    }

    fun importInstanceContent(
        instanceId: String,
        kind: DesktopInstanceContentKind,
        sourceFile: File,
    ) {
        scope.launch {
            try {
                val name = withContext(Dispatchers.IO) {
                    val instance = instances.value.firstOrNull { it.id == instanceId }
                        ?: throw IOException("实例不存在")
                    DesktopInstanceContentManager.import(
                        store.ensureGameDataDir(instance, settings.value),
                        kind,
                        sourceFile,
                    )
                }
                notify("已添加${kind.label}：$name")
                contentRevision.value += 1
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify("添加失败：${error.message ?: "未知错误"}")
            }
        }
    }

    /**
     * Pastes files/folders copied in Windows Explorer into the current instance
     * content folder. File lists use the standard CF_HDROP -> javaFileListFlavor
     * bridge, so folders (such as world saves) are supported as well as archives.
     */
    fun pasteClipboardToInstanceContent(
        instanceId: String,
        kind: DesktopInstanceContentKind,
    ) {
        if (contentPasteJob?.isActive == true) {
            notify("正在粘贴，请稍候")
            return
        }
        contentPasteJob = scope.launch {
            try {
                val sourceFiles = withContext(Dispatchers.IO) { readClipboardFiles() }
                if (sourceFiles.isEmpty()) {
                    notify("剪贴板中没有可粘贴的文件")
                    return@launch
                }
                val result = withContext(Dispatchers.IO) {
                    val instance = instances.value.firstOrNull { it.id == instanceId }
                        ?: throw IOException("实例不存在")
                    DesktopInstanceContentManager.paste(
                        store.ensureGameDataDir(instance, settings.value),
                        kind,
                        sourceFiles,
                    )
                }
                val changed = result.added.size + result.replaced.size
                notify(contentPasteMessage(kind, result))
                if (changed > 0) contentRevision.value += 1
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify("粘贴失败：${error.message ?: "未知错误"}")
            }
        }
    }

    private fun readClipboardFiles(): List<File> {
        val contents = Toolkit.getDefaultToolkit().systemClipboard.getContents(null)
            ?: return emptyList()
        if (!contents.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return emptyList()
        @Suppress("UNCHECKED_CAST")
        val files = contents.getTransferData(DataFlavor.javaFileListFlavor) as? List<File>
            ?: return emptyList()
        return files.filter { it.exists() }.distinctBy { it.absolutePath }
    }

    private fun contentPasteMessage(
        kind: DesktopInstanceContentKind,
        result: DesktopInstanceContentPasteResult,
    ): String {
        val changed = result.added.size + result.replaced.size
        if (changed == 0) {
            return when {
                result.skipped.isNotEmpty() -> "未粘贴：${kind.label}中已存在同名文件夹"
                result.failed.isNotEmpty() -> "粘贴${kind.label}失败"
                else -> "剪贴板中没有可粘贴的${kind.label}内容"
            }
        }
        val details = buildList {
            if (result.replaced.isNotEmpty()) add("替换 ${result.replaced.size} 个同名文件")
            if (result.skipped.isNotEmpty()) add("跳过 ${result.skipped.size} 个已存在文件夹")
            if (result.unsupported.isNotEmpty()) add("忽略 ${result.unsupported.size} 个不支持的项目")
            if (result.failed.isNotEmpty()) add("失败 ${result.failed.size} 个")
        }
        return if (details.isEmpty()) {
            "已粘贴 ${changed} 个${kind.label}"
        } else {
            "已粘贴 ${changed} 个${kind.label}（${details.joinToString("，")}）"
        }
    }

    fun setInstanceContentEnabled(
        instanceId: String,
        kind: DesktopInstanceContentKind,
        name: String,
        enabled: Boolean,
    ) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val instance = instances.value.firstOrNull { it.id == instanceId }
                        ?: throw IOException("实例不存在")
                    DesktopInstanceContentManager.setEnabled(
                        store.ensureGameDataDir(instance, settings.value),
                        kind,
                        name,
                        enabled,
                    )
                }
                contentRevision.value += 1
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify("无法改变启用状态：${error.message ?: "未知错误"}")
            }
        }
    }

    fun deleteInstanceContent(
        instanceId: String,
        kind: DesktopInstanceContentKind,
        name: String,
    ) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val instance = instances.value.firstOrNull { it.id == instanceId }
                        ?: throw IOException("实例不存在")
                    DesktopInstanceContentManager.delete(
                        store.ensureGameDataDir(instance, settings.value),
                        kind,
                        name,
                    )
                }
                notify("已删除：${name.removeSuffix(DesktopInstanceContentManager.DISABLED_SUFFIX)}")
                contentRevision.value += 1
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify("删除失败：${error.message ?: "未知错误"}")
            }
        }
    }

    fun setInstanceContentEnabledBatch(
        instanceId: String,
        kind: DesktopInstanceContentKind,
        names: Set<String>,
        enabled: Boolean,
    ) {
        if (names.isEmpty()) return
        if (!kind.canToggle) {
            notify("${kind.label}不支持启用或禁用")
            return
        }
        scope.launch {
            val instance = instances.value.firstOrNull { it.id == instanceId } ?: run {
                notify("实例不存在")
                return@launch
            }
            val directory = store.ensureGameDataDir(instance, settings.value)
            val result = withContext(Dispatchers.IO) {
                var changed = 0
                var failed = 0
                names.forEach { name ->
                    if (runCatching {
                            DesktopInstanceContentManager.setEnabled(directory, kind, name, enabled)
                        }.isSuccess
                    ) {
                        changed += 1
                    } else {
                        failed += 1
                    }
                }
                changed to failed
            }
            if (result.first > 0) contentRevision.value += 1
            val action = if (enabled) "启用" else "禁用"
            notify(
                "已${action} ${result.first} 项" +
                    if (result.second > 0) "，${result.second} 项失败" else "",
            )
        }
    }

    fun deleteInstanceContentBatch(
        instanceId: String,
        kind: DesktopInstanceContentKind,
        names: Set<String>,
    ) {
        if (names.isEmpty()) return
        scope.launch {
            val instance = instances.value.firstOrNull { it.id == instanceId } ?: run {
                notify("实例不存在")
                return@launch
            }
            val directory = store.ensureGameDataDir(instance, settings.value)
            val result = withContext(Dispatchers.IO) {
                var deleted = 0
                var failed = 0
                names.forEach { name ->
                    if (runCatching {
                            DesktopInstanceContentManager.delete(directory, kind, name)
                        }.isSuccess
                    ) {
                        deleted += 1
                    } else {
                        failed += 1
                    }
                }
                deleted to failed
            }
            if (result.first > 0) contentRevision.value += 1
            notify(
                "已删除 ${result.first} 项" +
                    if (result.second > 0) "，${result.second} 项失败" else "",
            )
        }
    }

    fun openInstanceFolder(instanceId: String) {
        val instance = instances.value.firstOrNull { it.id == instanceId } ?: return
        runCatching {
            val directory = store.ensureGameDataDir(instance, settings.value)
            Desktop.getDesktop().open(directory)
        }.onFailure {
            notify("无法打开实例文件夹：${it.message ?: "未知错误"}")
        }
    }

    fun openInstanceSavesFolder(instanceId: String) {
        openInstanceContentFolder(instanceId, DesktopInstanceContentKind.SAVE)
    }

    fun openInstanceContentFolder(
        instanceId: String,
        kind: DesktopInstanceContentKind,
    ) {
        val instance = instances.value.firstOrNull { it.id == instanceId } ?: return
        runCatching {
            val directory = DesktopInstanceContentManager.directory(
                store.ensureGameDataDir(instance, settings.value),
                kind,
            )
            Desktop.getDesktop().open(directory)
        }.onFailure {
            notify("无法打开${kind.label}文件夹：${it.message ?: "未知错误"}")
        }
    }

    suspend fun downloadContentFile(
        file: DesktopModrinthFile,
        projectType: String,
        targetInstanceId: String?,
        onProgress: (Float?) -> Unit,
    ): File {
        if (file.url.isBlank()) throw IOException("该版本没有可下载的文件")
        val name = safeContentFileName(file.filename)
        val target = if (targetInstanceId == null) {
            File(contentDownloadDirectory(), name)
        } else {
            val directory = contentInstallDirectory(targetInstanceId, projectType)
                ?: throw IOException("该资源类型不能安装到所选实例")
            File(directory, name)
        }
        val remote = RemoteFile(
            url = file.url,
            target = target,
            sha1 = file.sha1,
            size = file.size,
        )
        var received = 0L
        Downloader().fetch(remote) { chunk ->
            received = if (chunk < 0) 0L else received + chunk
            onProgress(
                if (file.size > 0) (received.toFloat() / file.size).coerceIn(0f, 1f) else null,
            )
        }
        onProgress(1f)
        return target
    }

    private fun safeContentFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.replace(Regex("[^A-Za-z0-9._()\\- ]"), "_").trim().trim('.')
        val fallback = cleaned.ifBlank { "download.bin" }
        if (fallback.length <= 120) return fallback
        val dot = fallback.lastIndexOf('.')
        return if (dot > 0 && fallback.length - dot <= 12) {
            fallback.substring(0, 120 - (fallback.length - dot)) + fallback.substring(dot)
        } else {
            fallback.take(120)
        }
    }

    fun requestModpackImport(file: File) {
        if (modpackBusy()) {
            notify("已有整合包任务正在进行，请稍候")
            return
        }
        if (!file.isFile) {
            notify("整合包文件不存在：${file.name}")
            return
        }
        val fileName = file.name
        modpackProgress.value = DesktopModpackProgress(fileName, "读取整合包…")
        modpackJob = scope.launch {
            var workDir: File? = null
            try {
                val cache = File(store.cacheDir, "modpacks").also { it.mkdirs() }
                workDir = File(cache, "work-${UUID.randomUUID()}")
                val hint = modpackNameHint(fileName)
                val unpacked = workDir
                val parsed = withContext(Dispatchers.IO) {
                    PackArchive.unpack(file, unpacked)
                    modpackReader.read(unpacked, hint)
                }
                if (parsed.format != PackFormat.GENERIC) validateStructuredPack(parsed.content)
                pendingModpack = PendingDesktopModpack.Archive(fileName, unpacked, parsed)
                modpackPromptId += 1
                modpackPrompt.value = DesktopModpackPrompt(
                    id = modpackPromptId,
                    title = "导入整合包",
                    fileName = fileName,
                    defaultName = parsed.content.plan.name.trim().take(48).ifBlank { hint },
                    formatLabel = desktopPackFormatLabel(parsed.format),
                    isGeneric = parsed.format == PackFormat.GENERIC,
                )
                modpackProgress.value = null
                workDir = null
            } catch (cancelled: CancellationException) {
                workDir?.deleteRecursively()
                modpackProgress.value = null
                throw cancelled
            } catch (error: Exception) {
                workDir?.deleteRecursively()
                modpackProgress.value = null
                notify("读取整合包失败：${modpackErrorMessage(error)}")
            }
        }
    }

    fun requestModrinthModpackInstall(
        file: DesktopModrinthFile,
        displayName: String,
        defaultName: String,
    ) {
        if (modpackBusy()) {
            notify("已有整合包任务正在进行，请稍候")
            return
        }
        if (file.url.isBlank()) {
            notify("该版本没有可下载的整合包文件")
            return
        }
        pendingModpack = PendingDesktopModpack.Download(displayName, displayName, file)
        modpackPromptId += 1
        modpackPrompt.value = DesktopModpackPrompt(
            id = modpackPromptId,
            title = "下载整合包",
            fileName = displayName,
            defaultName = defaultName.trim().take(48).ifBlank { modpackNameHint(displayName) },
            formatLabel = "Modrinth 整合包",
            isGeneric = false,
        )
    }

    fun confirmModpackPrompt(
        name: String = "",
        targetInstanceId: String? = null,
        gameVersion: String? = null,
        loader: String? = null,
        loaderVersion: String? = null,
    ) {
        val pending = pendingModpack ?: return
        val cleanName = name.trim().take(48)
        val generic = pending is PendingDesktopModpack.Archive && pending.parsed.format == PackFormat.GENERIC
        if (generic) {
            if (targetInstanceId != null) {
                if (instances.value.none { it.id == targetInstanceId }) {
                    notify("目标实例不存在")
                    return
                }
            } else {
                if (cleanName.isEmpty()) {
                    notify("请输入实例名称")
                    return
                }
                if (gameVersion.isNullOrBlank()) {
                    notify("请选择 Minecraft 版本")
                    return
                }
                val chosenLoader = loader?.trim().orEmpty()
                if (chosenLoader !in APP_LOADERS) {
                    notify("请选择加载器")
                    return
                }
                if (chosenLoader != "Vanilla" && loaderVersion.isNullOrBlank()) {
                    notify("请选择加载器版本")
                    return
                }
            }
        } else if (cleanName.isEmpty()) {
            notify("请输入实例名称")
            return
        }
        pendingModpack = null
        modpackPromptId += 1
        modpackPrompt.value = null
        modpackProgress.value = DesktopModpackProgress(pending.fileName, "准备安装整合包…")
        modpackJob = scope.launch {
            try {
                when (pending) {
                    is PendingDesktopModpack.Download -> installDownloadedModpack(pending, cleanName)
                    is PendingDesktopModpack.Archive -> installParsedModpack(
                        pending = pending,
                        chosenName = cleanName,
                        targetInstanceId = targetInstanceId,
                        gameVersion = gameVersion,
                        loader = loader?.trim().orEmpty(),
                        loaderVersion = loaderVersion?.trim().orEmpty(),
                    )
                }
                modpackProgress.value = null
            } catch (cancelled: CancellationException) {
                modpackProgress.value = null
                throw cancelled
            } catch (error: Exception) {
                modpackProgress.value = null
                notify("导入整合包失败：${modpackErrorMessage(error)}")
            }
        }
    }

    fun cancelModpackPrompt() {
        val pending = pendingModpack
        pendingModpack = null
        modpackPromptId += 1
        modpackPrompt.value = null
        modpackProgress.value = null
        if (pending is PendingDesktopModpack.Archive) pending.workDir.deleteRecursively()
    }

    fun cancelModpackOperation() {
        val job = modpackJob ?: return
        if (!job.isActive) return
        val pending = pendingModpack
        pendingModpack = null
        modpackPromptId += 1
        modpackPrompt.value = null
        modpackProgress.value = null
        if (pending is PendingDesktopModpack.Archive) pending.workDir.deleteRecursively()
        job.cancel()
        notify("已取消整合包操作")
    }

    private fun modpackBusy(): Boolean =
        modpackJob?.isActive == true ||
            pendingModpack != null ||
            modpackPrompt.value != null ||
            modpackProgress.value != null

    private suspend fun installParsedModpack(
        pending: PendingDesktopModpack.Archive,
        chosenName: String,
        targetInstanceId: String?,
        gameVersion: String?,
        loader: String,
        loaderVersion: String,
    ) {
        try {
            val content = pending.parsed.content
            if (pending.parsed.format == PackFormat.GENERIC) {
                if (!targetInstanceId.isNullOrBlank()) {
                    val target = instances.value.firstOrNull { it.id == targetInstanceId }
                        ?: throw IOException("目标实例不存在")
                    val root = store.ensureGameDataDir(target, settings.value)
                    installModpackContent(content, root, pending.fileName)
                    notify("已安装整合包内容到 ${target.name}")
                    return
                }
                if (loader != "Vanilla" && loaderVersion.isBlank()) throw IOException("请选择加载器版本")
                val instance = createInstanceRecord(
                    rawName = chosenName,
                    minecraftVersion = gameVersion.orEmpty(),
                    versionType = "release",
                    loader = loader,
                    loaderVersion = loaderVersion,
                ) ?: throw IOException("无法创建整合包实例")
                try {
                    val root = store.ensureGameDataDir(instance, settings.value)
                    installModpackContent(content, root, pending.fileName)
                } catch (error: Exception) {
                    deleteInstance(instance.id)
                    throw error
                }
                notify("已导入整合包：${instance.name}")
                return
            }
            validateStructuredPack(content)
            val plan = content.plan
            val instance = createInstanceRecord(
                rawName = chosenName,
                minecraftVersion = plan.gameVersion,
                versionType = "release",
                loader = packAppLoader(plan.loader.id),
                loaderVersion = plan.loaderVersion,
            ) ?: throw IOException("无法创建整合包实例")
            try {
                val root = store.ensureGameDataDir(instance, settings.value)
                installModpackContent(content, root, pending.fileName)
            } catch (error: Exception) {
                deleteInstance(instance.id)
                throw error
            }
            notify("已导入整合包：${instance.name}")
        } finally {
            pending.workDir.deleteRecursively()
        }
    }

    private suspend fun installDownloadedModpack(
        pending: PendingDesktopModpack.Download,
        chosenName: String,
    ) {
        val cache = File(store.cacheDir, "modpacks").also { it.mkdirs() }
        val packageFile = File(cache, "modpack-${UUID.randomUUID()}.mrpack")
        var workDir: File? = null
        try {
            modpackProgress.value = DesktopModpackProgress(pending.fileName, "下载整合包", 0f)
            var received = 0L
            Downloader().fetch(
                RemoteFile(
                    url = pending.file.url,
                    target = packageFile,
                    sha1 = pending.file.sha1,
                    size = pending.file.size,
                ),
            ) { chunk ->
                received = if (chunk < 0) 0L else received + chunk
                modpackProgress.value = DesktopModpackProgress(
                    fileName = pending.fileName,
                    stage = "下载整合包",
                    progress = if (pending.file.size > 0) {
                        (received.toFloat() / pending.file.size).coerceIn(0f, 1f)
                    } else {
                        null
                    },
                )
            }
            val unpacked = File(cache, "work-${UUID.randomUUID()}")
            workDir = unpacked
            modpackProgress.value = DesktopModpackProgress(pending.fileName, "读取整合包…")
            val parsed = withContext(Dispatchers.IO) {
                PackArchive.unpack(packageFile, unpacked)
                modpackReader.read(unpacked, modpackNameHint(pending.displayName))
            }
            if (parsed.format == PackFormat.GENERIC) throw IOException("下载的文件不是受支持的整合包格式")
            validateStructuredPack(parsed.content)
            val plan = parsed.content.plan
            val instance = createInstanceRecord(
                rawName = chosenName,
                minecraftVersion = plan.gameVersion,
                versionType = "release",
                loader = packAppLoader(plan.loader.id),
                loaderVersion = plan.loaderVersion,
            ) ?: throw IOException("无法创建整合包实例")
            try {
                val root = store.ensureGameDataDir(instance, settings.value)
                installModpackContent(parsed.content, root, pending.fileName)
            } catch (error: Exception) {
                deleteInstance(instance.id)
                throw error
            }
            notify("已导入整合包：${instance.name}")
        } finally {
            packageFile.delete()
            workDir?.deleteRecursively()
        }
    }

    private suspend fun installModpackContent(content: PackContent, root: File, fileName: String) {
        modpackProgress.value = DesktopModpackProgress(fileName, "下载整合包文件", current = 0, total = 0)
        DesktopModpackContentInstaller().install(content, root) { stage, current, total ->
            modpackProgress.value = DesktopModpackProgress(
                fileName = fileName,
                stage = stage,
                progress = if (total > 0) current.toFloat() / total else null,
                current = current,
                total = total,
            )
        }
    }

    private fun validateStructuredPack(content: PackContent) {
        val plan = content.plan
        if (plan.gameVersion.isBlank()) throw IOException("整合包没有声明 Minecraft 版本")
        packAppLoader(plan.loader.id)
        if (plan.loader.id != "vanilla" && plan.loaderVersion.isBlank()) {
            throw IOException("整合包没有声明加载器版本")
        }
    }

    private fun packAppLoader(id: String): String = when (id) {
        "vanilla" -> "Vanilla"
        "fabric" -> "Fabric"
        "forge" -> "Forge"
        "neoforge" -> "NeoForge"
        else -> throw IOException("暂不支持该整合包的加载器：$id")
    }

    private fun modpackNameHint(fileName: String): String =
        fileName.substringBeforeLast('.').substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001f<>:\"/\\\\|?*]"), "")
            .trim()
            .take(48)
            .ifBlank { "整合包" }

    private fun modpackErrorMessage(error: Exception): String {
        val message = error.message.orEmpty()
        return if (message.isBlank() || message.any { it in '\u0400'..'\u04FF' }) {
            "无法读取整合包内容，请检查文件后重试"
        } else {
            message
        }
    }

    fun checkForUpdate(manual: Boolean = false) {
        if (update.value.checking || update.value.downloading || updateDownloadJob?.isActive == true) return
        update.value = update.value.copy(checking = true, error = null)
        updateCheckJob = scope.launch {
            try {
                val release = updater.fetchLatest(DesktopBuildInfo.serverUrl)
                val previous = update.value.latest
                val newest = release?.takeIf { it.versionCode > DesktopBuildInfo.VERSION_CODE }
                val available = newest != null
                val sameRelease = newest != null && previous?.versionCode == newest.versionCode
                val previousPrepared = if (sameRelease) {
                    update.value.preparedDir?.takeIf { File(it, "HaiCubeLauncher.exe").isFile }
                } else {
                    null
                }
                if (previousPrepared == null) updater.discardPreparedPackage()
                markUpdateChecked()
                update.value = update.value.copy(
                    checking = false,
                    latest = newest,
                    available = available,
                    dialogVisible = available,
                    downloading = false,
                    preparing = false,
                    progress = if (previousPrepared != null) 1f else 0f,
                    preparedDir = previousPrepared,
                    error = null,
                    installRequested = false,
                )
                if (!available && manual) notify("当前已是最新版本")
                if (
                    newest != null &&
                    previousPrepared == null &&
                    settings.value.autoDownloadUpdates
                ) {
                    downloadUpdate()
                }
            } catch (cancelled: CancellationException) {
                update.value = update.value.copy(checking = false, error = null)
                throw cancelled
            } catch (error: Throwable) {
                markUpdateChecked()
                val message = error.message ?: error.javaClass.simpleName
                update.value = update.value.copy(
                    checking = false,
                    error = message,
                )
                if (manual) notify("检查更新失败：$message")
            } finally {
                if (updateCheckJob === coroutineContext[Job]) updateCheckJob = null
            }
        }
    }

    fun cancelUpdateCheck() {
        val job = updateCheckJob ?: return
        if (!job.isActive) return
        job.cancel()
        updateCheckJob = null
        val interval = settings.value.updateCheckInterval
        updateCheckSuppressedUntil = System.currentTimeMillis() +
            if (interval == UPDATE_CHECK_LAUNCH) 60_000L else updateCheckPeriodMs(interval)
        update.value = update.value.copy(checking = false, error = null)
        notify("已取消检查更新")
    }

    fun downloadUpdate() {
        val release = update.value.latest ?: return
        if (release.versionCode <= DesktopBuildInfo.VERSION_CODE) return
        if (update.value.checking || update.value.downloading || updateDownloadJob?.isActive == true) return
        update.value = update.value.copy(
            downloading = true,
            preparing = false,
            progress = 0f,
            preparedDir = null,
            error = null,
            installRequested = false,
        )
        updateDownloadJob = scope.launch {
            try {
                val targetRoot = updater.resolveInstallDirectory()
                    ?: throw IOException("当前不是安装版 HaiCubeLauncher，无法自动更新")
                updater.discardPreparedPackage()
                val archive = updater.downloadPortable(release, DesktopBuildInfo.serverUrl) { fraction ->
                    update.value = update.value.copy(progress = fraction)
                }
                update.value = update.value.copy(preparing = true, progress = 1f)
                val prepared = updater.preparePortable(archive, targetRoot)
                update.value = update.value.copy(
                    downloading = false,
                    preparing = false,
                    progress = 1f,
                    preparedDir = prepared.absolutePath,
                    error = null,
                )
                notify("更新已准备好，重启即可完成更新")
            } catch (cancelled: CancellationException) {
                updater.discardPreparedPackage()
                update.value = update.value.copy(
                    downloading = false,
                    preparing = false,
                    progress = 0f,
                    preparedDir = null,
                    error = null,
                )
                throw cancelled
            } catch (error: Throwable) {
                updater.discardPreparedPackage()
                val message = error.message ?: error.javaClass.simpleName
                update.value = update.value.copy(
                    downloading = false,
                    preparing = false,
                    progress = 0f,
                    preparedDir = null,
                    error = message,
                )
                notify("更新失败：$message")
            } finally {
                if (updateDownloadJob === coroutineContext[Job]) updateDownloadJob = null
            }
        }
    }

    fun cancelUpdateDownload() {
        val job = updateDownloadJob ?: return
        if (!job.isActive) return
        job.cancel()
        update.value = update.value.copy(
            downloading = false,
            preparing = false,
            progress = 0f,
            preparedDir = null,
            error = null,
        )
        notify("已取消更新")
    }

    fun installDownloadedUpdate() {
        val prepared = update.value.preparedDir?.let(::File) ?: return
        if (update.value.installRequested) return
        val targetRoot = updater.resolveInstallDirectory()
        if (targetRoot == null) {
            val message = "无法找到 HaiCubeLauncher 安装目录"
            update.value = update.value.copy(error = message)
            notify(message)
            return
        }
        try {
            if (!prepared.isDirectory) throw IOException("更新包已失效，请重新下载")
            updater.launchInPlaceUpdate(targetRoot, prepared)
            update.value = update.value.copy(
                dialogVisible = false,
                error = null,
                installRequested = true,
            )
            notify("正在重启以应用更新…")
        } catch (error: Throwable) {
            val message = error.message ?: error.javaClass.simpleName
            update.value = update.value.copy(error = message)
            notify(message)
        }
    }

    fun showUpdateDialog() {
        if (update.value.latest != null) update.value = update.value.copy(dialogVisible = true)
    }

    fun dismissUpdateDialog() {
        update.value = update.value.copy(dialogVisible = false)
    }

    fun dismissUpdateSuccess() {
        updateSuccessVisible.value = false
    }

    fun addCustomServer(address: String, displayName: String, note: String): Boolean {
        val cleanedAddress = address.trim()
        if (
            cleanedAddress.isBlank() ||
            cleanedAddress.any { it.isWhitespace() } ||
            "://" in cleanedAddress
        ) {
            notify("请输入 host 或 host:port 形式的服务器地址")
            return false
        }
        val host = runCatching { ServerPing.splitHostPort(cleanedAddress).first }
            .getOrNull()
            .orEmpty()
        if (host.isBlank()) {
            notify("服务器地址无效")
            return false
        }
        if (settings.value.customServers.any {
                it.address.equals(cleanedAddress, ignoreCase = true)
            }
        ) {
            notify("这个服务器地址已经添加过了")
            return false
        }
        val entry = DesktopCustomServer(
            id = UUID.randomUUID().toString(),
            address = cleanedAddress,
            name = displayName.trim(),
            note = note.trim(),
        )
        updateSettings { it.copy(customServers = it.customServers + entry) }
        return true
    }

    fun deleteCustomServer(id: String) {
        updateSettings { current ->
            current.copy(
                customServers = current.customServers.filterNot { it.id == id },
            )
        }
    }

    private fun startUpdateScheduler() {
        scope.launch {
            delay(2_000)
            var launchChecked = false
            while (isActive) {
                val current = settings.value
                if (current.updateCheckInterval == UPDATE_CHECK_LAUNCH) {
                    if (!launchChecked) {
                        launchChecked = true
                        checkForUpdate(manual = false)
                    }
                } else {
                    val period = updateCheckPeriodMs(current.updateCheckInterval)
                    val lastCheck = current.lastUpdateCheckAt
                    val now = System.currentTimeMillis()
                    if (now >= updateCheckSuppressedUntil &&
                        (lastCheck <= 0L || now - lastCheck >= period)
                    ) {
                        checkForUpdate(manual = false)
                    }
                }
                delay(60_000)
            }
        }
    }

    private fun markUpdateChecked() {
        updateSettings { it.copy(lastUpdateCheckAt = System.currentTimeMillis()) }
    }

    private fun updateCheckPeriodMs(interval: String): Long = when (interval) {
        UPDATE_CHECK_DAILY -> 24L * 60 * 60 * 1000
        UPDATE_CHECK_WEEKLY -> 7L * 24 * 60 * 60 * 1000
        UPDATE_CHECK_MONTHLY -> 30L * 24 * 60 * 60 * 1000
        else -> 24L * 60 * 60 * 1000
    }

    fun updateSettings(transform: (DesktopSettings) -> DesktopSettings) {
        val previous = settings.value
        val next = transform(previous)
        settings.value = next
        store.saveSettings(next)
        if (previous.versionIsolationDefault != next.versionIsolationDefault) {
            contentRevision.value += 1
        }
    }

    fun selectAccount(id: String) {
        if (accounts.value.none { it.id == id }) return
        updateSettings { it.copy(activeAccountId = id) }
    }

    fun selectInstance(id: String) {
        if (instances.value.none { it.id == id }) return
        updateSettings { it.copy(selectedInstanceId = id) }
    }

    fun toggleInstanceFavorite(id: String) {
        val current = instances.value.firstOrNull { it.id == id } ?: return
        val next = instances.value.map {
            if (it.id == id) it.copy(favorite = !current.favorite) else it
        }
        instances.value = next
        store.saveInstances(next)
        notify(if (current.favorite) "已取消收藏：${current.name}" else "已收藏：${current.name}")
    }

    fun setInstanceIsolation(id: String, isolated: Boolean?) {
        val current = instances.value.firstOrNull { it.id == id } ?: return
        if (current.isolated == isolated) return
        val next = instances.value.map { if (it.id == id) it.copy(isolated = isolated) else it }
        instances.value = next
        store.saveInstances(next)
        contentRevision.value += 1
    }

        fun setInstanceWindowMode(id: String, mode: GameWindowMode?) {
            val current = instances.value.firstOrNull { it.id == id } ?: return
            if (current.windowMode == mode) return
            val next = instances.value.map { if (it.id == id) it.copy(windowMode = mode) else it }
            instances.value = next
            store.saveInstances(next)
        }

        fun setInstanceJavaPath(id: String, path: String) {
            val normalized = path.trim()
            val current = instances.value.firstOrNull { it.id == id } ?: return
            if (current.javaPath == normalized) return
            val next = instances.value.map {
                if (it.id == id) it.copy(javaPath = normalized) else it
            }
            instances.value = next
            store.saveInstances(next)
        }

    fun sharedGameDir(): File = store.sharedGameDir()

    fun refreshJavaRuntimes() {
        val generation = ++javaScanGeneration
        javaScanJob?.cancel()
        javaScanning.value = true
        javaScanJob = scope.launch {
            try {
                val found = withContext(Dispatchers.IO) {
                    javaManager.available(settings.value.javaPath)
                }
                if (generation != javaScanGeneration) return@launch
                javaRuntimes.value = found
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                if (generation == javaScanGeneration) {
                    javaScanning.value = false
                    javaScanJob = null
                }
            }
        }
    }

    fun setJavaPath(path: String) {
        val normalized = path.trim()
        if (normalized == settings.value.javaPath) return
        updateSettings { it.copy(javaPath = normalized) }
        refreshJavaRuntimes()
    }

    fun uploadLocalMicrosoftSkin(accountId: String) {
        startMicrosoftProfileSkinUpload(accountId)
    }

    fun setAccountSkinModel(accountId: String, variant: SkinVariant) {
        val current = accounts.value.firstOrNull { it.id == accountId } ?: return
        if (current.skinVariant == variant) return
        updateAccount(accountId) { it.copy(skinVariant = variant) }
        skinRevision.value += 1
        if (current.kind == DesktopAccountKind.MICROSOFT && !current.autoSkin) {
            startMicrosoftProfileSkinUpload(accountId)
        }
    }

    fun importAccountSkin(accountId: String, source: File): Boolean {
        val account = accounts.value.firstOrNull { it.id == accountId } ?: return false
        val bytes = runCatching { source.readBytes() }.getOrElse { error ->
            notify("无法读取皮肤文件：${error.message ?: "未知错误"}")
            return false
        }
        if (!isValidSkinBytes(bytes)) {
            notify("请选择有效的 PNG 皮肤（64×64、64×32 或 128/256 高清倍数）")
            return false
        }
        val target = store.skinFile(accountId)
        try {
            target.parentFile?.mkdirs()
            val temporary = File(target.parentFile, target.name + ".part")
            temporary.writeBytes(bytes)
            try {
                Files.move(
                    temporary.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Exception) {
                Files.move(
                    temporary.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } catch (error: Exception) {
            notify("保存皮肤失败：${error.message ?: "未知错误"}")
            return false
        }
        updateAccount(accountId) {
            it.copy(autoSkin = if (it.kind == DesktopAccountKind.MICROSOFT) false else it.autoSkin)
        }
        skinRevision.value += 1
        if (account.kind == DesktopAccountKind.MICROSOFT) {
            startMicrosoftProfileSkinUpload(accountId)
        } else {
            notify("已更新 ${account.nick} 的皮肤（离线账号仅用于启动器预览）")
        }
        return true
    }

    fun clearAccountSkin(accountId: String) {
        val account = accounts.value.firstOrNull { it.id == accountId } ?: return
        store.removeSkin(accountId)
        updateAccount(accountId) {
            it.copy(autoSkin = if (it.kind == DesktopAccountKind.MICROSOFT) false else it.autoSkin)
        }
        skinRevision.value += 1
        notify("已恢复默认皮肤：${account.skinVariant.label}")
    }

    fun restoreMicrosoftSkin(accountId: String) {
        val account = accounts.value.firstOrNull { it.id == accountId } ?: return
        if (account.kind != DesktopAccountKind.MICROSOFT) return
        val added = synchronized(skinSyncs) { skinSyncs.add(accountId) }
        if (!added) {
            notify("正在同步 Microsoft 官方皮肤，请稍候")
            return
        }
        scope.launch {
            try {
                val result = skinService.sync(account.id, account.uuid, null)
                if (!result.fetched) {
                    notify("无法获取 Microsoft 官方皮肤，请检查网络后重试")
                    return@launch
                }
                val current = accounts.value.firstOrNull { it.id == accountId }
                if (current == null) {
                    store.removeSkin(accountId)
                    return@launch
                }
                val variant = result.slim?.let(::skinVariantFor)
                updateAccount(accountId) {
                    it.copy(
                        autoSkin = true,
                        skinVariant = variant ?: it.skinVariant,
                    )
                }
                skinRevision.value += 1
                notify("已恢复 Microsoft 官方皮肤")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notify("无法获取 Microsoft 官方皮肤，请检查网络后重试")
            } finally {
                synchronized(skinSyncs) { skinSyncs.remove(accountId) }
            }
        }
    }

    fun capeFileFor(account: DesktopAccount, capeId: String): File =
        store.capeFile(account.id, capeId)

    /** Fetches the official cape list and refreshes every cached cape texture. */
    fun refreshMicrosoftCapes(accountId: String) {
        val account = accounts.value.firstOrNull { it.id == accountId } ?: return
        if (account.kind != DesktopAccountKind.MICROSOFT) return
        val current = capeStates.value[accountId] ?: DesktopCapeState()
        if (current.loading || current.busyCapeId != null) return
        updateCapeState(accountId) { it.copy(loading = true, error = null) }
        scope.launch {
            try {
                val session = microsoftSession(account)
                val capes = skinService.ownedCapes(accountId, session.accessToken)
                if (accounts.value.none { it.id == accountId && it.kind == DesktopAccountKind.MICROSOFT }) {
                    return@launch
                }
                updateCapeState(accountId) {
                    it.copy(
                        loading = false,
                        loaded = true,
                        capes = capes,
                        busyCapeId = null,
                        error = null,
                        revision = it.revision + 1,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (accounts.value.none { it.id == accountId }) return@launch
                val message = microsoftCapeErrorText(error)
                updateCapeState(accountId) {
                    it.copy(
                        loading = false,
                        busyCapeId = null,
                        error = message,
                        revision = it.revision + 1,
                    )
                }
                notify(message)
            }
        }
    }

    /** [capeId] null unmounts the cape; otherwise it must be one the account owns. */
    fun selectMicrosoftCape(accountId: String, capeId: String?) {
        val account = accounts.value.firstOrNull { it.id == accountId } ?: return
        if (account.kind != DesktopAccountKind.MICROSOFT) return
        val current = capeStates.value[accountId] ?: DesktopCapeState()
        if (current.loading || current.busyCapeId != null) return
        val activeId = current.activeCape?.id
        if (capeId == activeId) return
        updateCapeState(accountId) { it.copy(busyCapeId = capeId ?: "", error = null) }
        scope.launch {
            try {
                val session = microsoftSession(account)
                if (capeId == null) {
                    skinService.clearCape(session.accessToken)
                } else {
                    skinService.equipCape(session.accessToken, capeId)
                }
                // The core client returns Unit, so read the profile again to confirm
                // which cape Mojang now reports as active.
                val capes = skinService.ownedCapes(accountId, session.accessToken)
                if (accounts.value.none { it.id == accountId && it.kind == DesktopAccountKind.MICROSOFT }) {
                    return@launch
                }
                updateCapeState(accountId) {
                    it.copy(
                        loading = false,
                        loaded = true,
                        capes = capes,
                        busyCapeId = null,
                        error = null,
                        revision = it.revision + 1,
                    )
                }
                notify(if (capeId == null) "已卸下披风" else "已切换披风")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (accounts.value.none { it.id == accountId }) return@launch
                val message = microsoftCapeErrorText(error)
                updateCapeState(accountId) {
                    it.copy(
                        busyCapeId = null,
                        error = message,
                        revision = it.revision + 1,
                    )
                }
                notify(message)
            }
        }
    }

    private fun updateCapeState(accountId: String, transform: (DesktopCapeState) -> DesktopCapeState) {
        val states = capeStates.value
        val current = states[accountId] ?: DesktopCapeState()
        capeStates.value = states + (accountId to transform(current))
    }

    private fun microsoftCapeErrorText(error: Throwable): String {
        val raw = error.message?.trim().orEmpty()
        val code = Regex("""Mojang ответил (\d+)""").find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return when {
            raw.any { it in '\u4e00'..'\u9fff' } -> raw
            raw.contains("Сессия Microsoft истекла") || code == 401 ->
                "Microsoft 登录已过期，请重新登录后再管理披风"
            raw.contains("На аккаунте нет Minecraft Java") || code == 404 ->
                "该账号没有 Minecraft Java 版授权"
            raw.contains("Mojang просит подождать") || code == 429 ->
                "Mojang 请求过于频繁，请稍后再试"
            code == 400 -> "该账号未拥有这件披风，或请求被 Mojang 拒绝"
            code == 403 -> "Minecraft 账号授权已失效，请重新登录"
            code != null -> "Mojang 服务返回错误（HTTP $code），请稍后重试"
            raw.contains("Minecraft не отвечает") -> "Minecraft 服务无响应，请检查网络后重试"
            raw.contains("Плащ должен быть") -> "官方披风纹理格式不受支持"
            else -> "披风操作失败，请稍后重试"
        }
    }

    /** Adds a local account. Returns false and reports the validation message on failure. */
    fun addOfflineAccount(rawName: String): Boolean {
        val name = rawName.replace(ILLEGAL_NAME_CHARS, "").trim().take(16)
        if (name.isEmpty()) {
            notify("请输入玩家名")
            return false
        }
        val existing = accounts.value.firstOrNull {
            it.kind == DesktopAccountKind.OFFLINE && it.nick.equals(name, ignoreCase = true)
        }
        if (existing != null) {
            selectAccount(existing.id)
            notify("离线账号已存在：${existing.nick}")
            return true
        }
        val id = UUID.nameUUIDFromBytes("HclAccount:offline:$name".toByteArray(Charsets.UTF_8)).toString()
        val account = DesktopAccount(
            id = id,
            nick = name,
            uuid = OfflineAuth.offlineUuid(name),
            kind = DesktopAccountKind.OFFLINE,
        )
        val next = accounts.value + account
        accounts.value = next
        store.saveAccounts(next)
        updateSettings { it.copy(activeAccountId = account.id) }
        notify("已添加离线账号：$name")
        return true
    }

    fun removeAccount(id: String) {
        val target = accounts.value.firstOrNull { it.id == id } ?: return
        val next = accounts.value.filterNot { it.id == id }
        accounts.value = next
        store.saveAccounts(next)
        if (settings.value.activeAccountId == id) {
            updateSettings { it.copy(activeAccountId = next.firstOrNull()?.id.orEmpty()) }
        }
        store.removeSkin(id)
        store.removeCapes(id)
        capeStates.value = capeStates.value - id
        if (target.kind == DesktopAccountKind.MICROSOFT) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    vault.remove(msTokenKey(id))
                    vault.remove(msRefreshKey(id))
                    vault.remove(msExpiresKey(id))
                }
            }
        }
        skinRevision.value += 1
        notify("已删除账号：${target.nick}")
    }

    fun startMicrosoftLogin() {
        loginJob?.cancel()
        login.value = DesktopMicrosoftLoginState(starting = true)
        loginJob = scope.launch {
            try {
                val prompt = microsoftAuth.startDeviceFlow()
                login.value = DesktopMicrosoftLoginState(
                    userCode = prompt.userCode,
                    verificationUri = prompt.verificationUri,
                )
                presentMicrosoftLogin(prompt)
                val deadline = System.currentTimeMillis() + prompt.expiresInSec * 1000L
                while (System.currentTimeMillis() < deadline) {
                    delay(prompt.intervalSec.coerceAtLeast(3) * 1000L)
                    when (val poll = microsoftAuth.poll(prompt.deviceCode)) {
                        DevicePoll.Pending -> Unit
                        is DevicePoll.Ready -> {
                            val account = saveMicrosoftAccount(poll)
                            login.value = null
                            notify("已登录微软账号：${account.nick}")
                            startMicrosoftSkinSync(account, poll.session.accessToken)
                            return@launch
                        }
                    }
                }
                login.value = DesktopMicrosoftLoginState(error = "Microsoft 登录代码已过期，请重试")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                login.value = DesktopMicrosoftLoginState(error = microsoftErrorText(error))
            }
        }
    }

    fun cancelMicrosoftLogin() {
        loginJob?.cancel()
        loginJob = null
        login.value = null
    }

    fun copyMicrosoftCode(code: String) {
        runCatching {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(code), null)
        }.onFailure {
            runCatching { notify("无法复制登录代码，请手动选择代码") }
        }
    }

    fun openMicrosoftLoginPage(uri: String) {
        runCatching {
            Desktop.getDesktop().browse(URI(uri.takeIf { it.isNotBlank() } ?: "https://www.microsoft.com/link"))
        }.onFailure {
            runCatching { notify("无法打开浏览器，请手动打开登录地址") }
        }
    }

    private fun presentMicrosoftLogin(prompt: DeviceCodePrompt) {
        copyMicrosoftCode(prompt.userCode)
        openMicrosoftLoginPage(prompt.verificationUri)
    }

    private suspend fun saveMicrosoftAccount(ready: DevicePoll.Ready): DesktopAccount {
        val session = ready.session
        if (session.uuid.isBlank()) throw IOException("Microsoft 没有返回 Minecraft 档案 UUID")
        val existing = accounts.value.firstOrNull {
            it.kind == DesktopAccountKind.MICROSOFT && it.uuid.equals(session.uuid, ignoreCase = true)
        }
        val account = existing?.copy(
            nick = session.nick.ifBlank { existing.nick },
            uuid = session.uuid,
            xuid = session.xuid,
            autoSkin = true,
        ) ?: DesktopAccount(
            id = "microsoft:${session.uuid.lowercase()}",
            nick = session.nick,
            uuid = session.uuid,
            kind = DesktopAccountKind.MICROSOFT,
            xuid = session.xuid,
            autoSkin = true,
        )
        val now = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            vault.write(msTokenKey(account.id), session.accessToken)
            vault.write(msRefreshKey(account.id), ready.refreshToken)
            vault.write(msExpiresKey(account.id), (now + ready.expiresInSec * 1000L).toString())
        }
        val next = if (existing == null) {
            accounts.value + account
        } else {
            accounts.value.map { if (it.id == account.id) account else it }
        }
        accounts.value = next
        store.saveAccounts(next)
        updateSettings { it.copy(activeAccountId = account.id) }
        return account
    }

    private fun microsoftErrorText(error: Throwable): String {
        val raw = error.message?.trim().orEmpty()
        return when {
            raw.contains("AADSTS70002", ignoreCase = true) ||
                raw.contains("public client", ignoreCase = true) ->
                "Azure 应用未开启公共客户端流，请检查应用注册。"
            raw.contains("AADSTS50011", ignoreCase = true) ->
                "Microsoft 返回了重定向错误。"
            raw.contains("Invalid app registration", ignoreCase = true) ->
                "Minecraft API 尚未放行这个应用 ID。"
            raw.contains("лицензии", ignoreCase = true) ->
                "该 Microsoft 账号没有 Minecraft Java Edition 正版授权。"
            raw.contains("Xbox Live", ignoreCase = true) ||
                raw.contains("XSTS", ignoreCase = true) ->
                "Xbox Live 登录失败：请确认账号可用、地区支持且网络正常。"
            raw.contains("Minecraft", ignoreCase = true) ->
                "Minecraft 登录失败：请确认账号拥有正版授权且应用已通过审批。"
            raw.contains("Сервер входа Microsoft", ignoreCase = true) ||
                raw.contains("Microsoft не выдал", ignoreCase = true) ||
                raw.contains("Microsoft не ответил", ignoreCase = true) ->
                "Microsoft 登录服务暂时没有响应，请重试。"
            raw.isBlank() -> "Microsoft 登录失败，请重试。"
            else -> "Microsoft 登录失败：$raw"
        }
    }

    private fun startMicrosoftSkinSync(
        account: DesktopAccount,
        accessToken: String?,
    ) {
        if (account.kind != DesktopAccountKind.MICROSOFT || !account.autoSkin) return
        synchronized(skinSyncs) {
            if (!skinSyncs.add(account.id)) return
        }
        scope.launch {
            try {
                val result = skinService.sync(account.id, account.uuid, accessToken)
                if (!result.fetched && result.slim == null) return@launch
                val current = accounts.value.firstOrNull { it.id == account.id }
                if (current == null) {
                    store.removeSkin(account.id)
                } else if (current.autoSkin) {
                    val variant = result.slim?.let(::skinVariantFor)
                    if (variant != null && variant != current.skinVariant) {
                        updateAccount(account.id) { it.copy(skinVariant = variant) }
                    }
                    skinRevision.value += 1
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A missing skin must not block sign-in or launching.
            } finally {
                synchronized(skinSyncs) { skinSyncs.remove(account.id) }
            }
        }
    }

    private fun startMicrosoftProfileSkinUpload(accountId: String) {
        synchronized(profileSkinUploadJobs) {
            profileSkinUploadJobs.remove(accountId)?.cancel()
        }
        val job = scope.launch {
            delay(200)
            try {
                val account = accounts.value.firstOrNull { it.id == accountId } ?: return@launch
                if (account.kind != DesktopAccountKind.MICROSOFT || account.autoSkin) return@launch
                val file = store.skinFile(accountId)
                if (!file.isFile) return@launch
                notify("正在将 ${account.nick} 的皮肤同步到 Minecraft 账号…")
                val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                val session = microsoftSession(account)
                skinService.upload(
                    accessToken = session.accessToken,
                    png = bytes,
                    slim = account.skinVariant == SkinVariant.ALEX,
                )
                notify("已将 ${account.nick} 的皮肤同步到 Minecraft 账号")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify("同步 Minecraft 账号皮肤失败：${error.message ?: "未知错误"}")
            }
        }
        synchronized(profileSkinUploadJobs) {
            profileSkinUploadJobs[accountId] = job
        }
    }

    private fun skinVariantFor(slim: Boolean): SkinVariant =
        if (slim) SkinVariant.ALEX else SkinVariant.STEVE

    suspend fun listVersions(): List<VersionManifest.ManifestEntry> {
        val layout = GameLayout(store.root).also { it.ensure() }
        val downloader = Downloader(source = DownloadSource.fromId(settings.value.downloadSource))
        val resolver = VersionResolver(layout, downloader, host = HostProfile.WINDOWS_X64)
        return resolver.manifest().versions
    }

    suspend fun listLoaderVersions(gameVersion: String, loader: String): List<LoaderVersion> {
        if (loader == "Vanilla") return emptyList()
        val layout = GameLayout(store.root).also { it.ensure() }
        val downloader = Downloader(source = DownloadSource.fromId(settings.value.downloadSource))
        return when (loader) {
            "Fabric" -> MetaLoaderInstaller.fabric(layout, downloader).versions(gameVersion)
            "Forge" -> ForgeVersions(LoaderMirror(downloader)).builds(gameVersion)
            "NeoForge" -> NeoForgeVersions(LoaderMirror(downloader)).builds(gameVersion)
            else -> emptyList()
        }
    }

    fun createInstance(
        rawName: String,
        minecraftVersion: String,
        versionType: String,
        loader: String,
        loaderVersion: String,
    ): Boolean = createInstanceRecord(
        rawName = rawName,
        minecraftVersion = minecraftVersion,
        versionType = versionType,
        loader = loader,
        loaderVersion = loaderVersion,
    ) != null

    private fun createInstanceRecord(
        rawName: String,
        minecraftVersion: String,
        versionType: String,
        loader: String,
        loaderVersion: String,
    ): DesktopInstance? {
        val name = rawName.trim().take(48)
        if (name.isEmpty()) {
            notify("请输入实例名称")
            return null
        }
        if (minecraftVersion.isBlank()) {
            notify("请选择 Minecraft 版本")
            return null
        }
        if (loader !in setOf("Vanilla", "Fabric", "Forge", "NeoForge")) {
            notify("暂不支持加载器：$loader")
            return null
        }
        if (loader != "Vanilla" && loaderVersion.isBlank()) {
            notify("请选择 ${loader} 版本")
            return null
        }
        val root = store.installationRoot()
        if (!runCatching { root.mkdirs() || root.isDirectory }.getOrDefault(false)) {
            notify("无法创建游戏目录：${root.absolutePath}")
            return null
        }
        val dataFolder = allocateDataFolder(root, name)
        val instance = DesktopInstance(
            id = UUID.randomUUID().toString(),
            name = name,
            minecraftVersion = minecraftVersion,
            versionType = versionType,
            loader = loader,
            loaderVersion = loaderVersion.trim(),
            gameDir = root.absolutePath,
            dataFolder = dataFolder,
        )
        runCatching { store.ensureGameDataDir(instance, settings.value) }
            .onFailure { error ->
                notify("无法准备实例游戏目录：${error.message ?: "未知错误"}")
                return null
            }
        val next = instances.value + instance
        instances.value = next
        store.saveInstances(next)
        updateSettings { it.copy(selectedInstanceId = instance.id) }
        notify("已创建实例：$name")
        return instance
    }

    private fun allocateDataFolder(root: File, name: String): String {
        val versions = File(root, "versions")
        val taken = instances.value
            .mapNotNull { it.dataFolder.takeIf(String::isNotBlank) }
            .map { it.lowercase() }
            .toMutableSet()
        val candidateBase = sanitizeDataFolderName(name).ifBlank { "HCLInstance" }
        var candidate = candidateBase
        var suffix = 2
        while (
            candidate.lowercase() in taken ||
            File(versions, candidate).exists()
        ) {
            candidate = "$candidateBase-$suffix"
            suffix += 1
        }
        return candidate
    }

    private fun sanitizeDataFolderName(name: String): String {
        var value = name
            .replace(Regex("[<>:\"/\\\\|?*\\u0000-\\u001F]"), "_")
            .trim()
            .trimEnd('.', ' ')
            .take(48)
        if (value.isBlank() || value == "." || value == "..") return ""
        if (value.substringBefore('.').uppercase() in WINDOWS_RESERVED_NAMES) {
            value = "_$value"
        }
        return value
    }

    private fun startMinecraftAutoImport() {
        if (autoImportJob?.isActive == true) return
        autoImportJob = scope.launch {
            while (isActive) {
                try {
                    autoImportMinecraftInstances()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // A temporary filesystem error must not disable automatic
                    // discovery for the rest of this session.
                }
                delay(AUTO_IMPORT_INTERVAL_MS)
            }
        }
    }

    private suspend fun autoImportMinecraftInstances() {
        if (
            operation.value?.running == true ||
            launchJob?.isActive == true ||
            modpackProgress.value != null ||
            modpackJob?.isActive == true
        ) return
        val installation = withContext(Dispatchers.IO) {
            MinecraftInstallationScanner.detect(store.installationRoot())
        } ?: return
        val profileIds = installation.profiles.mapTo(HashSet()) { it.versionId }
        val ignored = settings.value.ignoredAutoImportVersions
        val pruned = ignored.filter { it in profileIds }
        if (pruned != ignored) {
            updateSettings { it.copy(ignoredAutoImportVersions = pruned) }
        }
        val added = importMinecraftProfiles(
            installation,
            installation.profiles,
            notifyResult = false,
            automatic = true,
        )
        if (added > 0) notify("已自动识别 $added 个 Minecraft 实例")
    }

    fun importMinecraftProfiles(
        installation: MinecraftInstallation,
        profiles: List<MinecraftProfile>,
        notifyResult: Boolean = true,
        automatic: Boolean = false,
    ): Int {
        if (profiles.isEmpty()) {
            if (notifyResult) notify("请选择要导入的实例")
            return 0
        }
        val source = canonicalInstancePath(installation.gameDir)
        val settingsNow = settings.value
        val ignored = if (automatic) settingsNow.ignoredAutoImportVersions.toSet() else emptySet()
        val existingIds = instances.value
            .filter { it.gameDir.isNotBlank() }
            .filter { canonicalInstancePath(File(it.gameDir)).equals(source, ignoreCase = true) }
            .flatMap { listOf(it.launchVersionId, it.dataFolder) }
            .filter { it.isNotBlank() }
            .toSet()
        val requested = profiles.distinctBy { it.versionId }
        val fresh = requested
            .filterNot { it.versionId in existingIds }
            .filterNot { it.versionId in ignored }
        if (fresh.isEmpty()) {
            if (notifyResult) notify("所选版本已经在实例列表中")
            return 0
        }
        val now = System.currentTimeMillis()
        val created = fresh.map { profile ->
            val name = profile.versionId.trim().take(48)
            DesktopInstance(
                id = UUID.randomUUID().toString(),
                name = name.ifEmpty { "Minecraft ${profile.minecraftVersion}" },
                minecraftVersion = profile.minecraftVersion,
                versionType = profile.versionType,
                loader = profile.loader,
                loaderVersion = profile.loaderVersion,
                createdAt = now,
                gameInstalled = true,
                gameDir = installation.gameDir.absolutePath,
                launchVersionId = profile.versionId,
            )
        }
        val next = instances.value + created
        instances.value = next
        store.saveInstances(next)
        val selected = if (automatic) {
            settingsNow.selectedInstanceId.takeIf { id -> next.any { it.id == id } }
                ?: created.first().id
        } else {
            created.last().id
        }
        val importedIds = requested.mapTo(HashSet()) { it.versionId }
        val ignoredNext = if (canonicalInstancePath(store.installationRoot()).equals(source, ignoreCase = true)) {
            settingsNow.ignoredAutoImportVersions.filterNot { it in importedIds }
        } else {
            settingsNow.ignoredAutoImportVersions
        }
        if (selected != settingsNow.selectedInstanceId || ignoredNext != settingsNow.ignoredAutoImportVersions) {
            updateSettings {
                it.copy(
                    selectedInstanceId = selected,
                    ignoredAutoImportVersions = ignoredNext,
                )
            }
        }
        if (notifyResult) {
            val skipped = requested.size - created.size
            notify(
                when {
                    skipped > 0 -> "已导入 ${created.size} 个实例，跳过 $skipped 个已在列表中的版本"
                    else -> "已导入 ${created.size} 个实例"
                },
            )
        }
        return created.size
    }

    private fun canonicalInstancePath(file: File): String =
        runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)

    private fun rememberIgnoredAutoImport(instance: DesktopInstance) {
        if (instance.gameDir.isBlank()) return
        if (!canonicalInstancePath(File(instance.gameDir))
                .equals(canonicalInstancePath(store.installationRoot()), ignoreCase = true)
        ) return
        val versionId = instance.launchVersionId.takeIf { it.isNotBlank() }
            ?: instance.dataFolder.takeIf { it.isNotBlank() }
            ?: return
        if (versionId in settings.value.ignoredAutoImportVersions) return
        updateSettings { it.copy(ignoredAutoImportVersions = it.ignoredAutoImportVersions + versionId) }
    }

    fun deleteInstance(id: String) {
        val existing = instances.value.firstOrNull { it.id == id }
        if (existing != null) rememberIgnoredAutoImport(existing)
        val target = removeInstanceRecord(id) ?: return
        notify("已从列表移除实例：${target.name}")
    }

    /** Applies the configured home-page trash-button behavior to one instance. */
    fun deleteInstanceFromHome(id: String) {
        val instance = instances.value.firstOrNull { it.id == id } ?: return
        if (
            settings.value.instanceDeleteMode == INSTANCE_DELETE_FOLDER &&
            instanceDeletionTargets(instance).isNotEmpty()
        ) {
            deleteInstanceFolderAndRecord(id)
        } else {
            deleteInstance(id)
        }
    }

    fun instanceFolderDeleteTargets(instanceId: String): List<File> {
        val instance = instances.value.firstOrNull { it.id == instanceId } ?: return emptyList()
        return instanceDeletionTargets(instance)
    }

    /**
     * Deletes the instance's isolated game data and version profile folder, then
     * removes the HCL record. Shared, non-isolated game data is never deleted.
     */
    fun deleteInstanceFolderAndRecord(instanceId: String) {
        val target = instances.value.firstOrNull { it.id == instanceId } ?: return
        val targets = instanceDeletionTargets(target)
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    targets.forEach { directory ->
                        if (directory.exists() && !directory.deleteRecursively()) {
                            throw IOException("无法删除文件夹：${directory.absolutePath}")
                        }
                    }
                }
                removeInstanceRecord(instanceId)
                notify("已删除实例文件夹：${target.name}")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify("删除实例文件夹失败：${error.message ?: "未知错误"}")
            }
        }
    }

    private fun removeInstanceRecord(id: String): DesktopInstance? {
        val target = instances.value.firstOrNull { it.id == id } ?: return null
        val next = instances.value.filterNot { it.id == id }
        instances.value = next
        store.saveInstances(next)
        if (settings.value.selectedInstanceId == id) {
            updateSettings { it.copy(selectedInstanceId = next.firstOrNull()?.id.orEmpty()) }
        }
        return target
    }

    private fun instanceDeletionTargets(instance: DesktopInstance): List<File> {
        if (instance.gameDir.isBlank()) {
            return listOf(File(store.instanceRoot, instance.id))
        }
        val targets = LinkedHashSet<File>()
        val dataFolder = instance.dataFolder.takeIf { it.isNotBlank() }
        if (dataFolder != null) {
            versionFolderInsideMinecraft(instance, dataFolder)?.let { targets += it }
        }
        val versionId = instance.launchVersionId.takeIf { it.isNotBlank() }
        if (versionId != null) {
            versionFolderInsideMinecraft(instance, versionId)?.let { targets += it }
        }
        return targets.toList()
    }

    private fun versionFolderInsideMinecraft(instance: DesktopInstance, folderName: String): File? {
        if (instance.gameDir.isBlank() || folderName.isBlank()) return null
        val versions = File(instance.gameDir, "versions")
        val root = runCatching { versions.canonicalFile }.getOrNull() ?: return null
        val target = runCatching { File(versions, folderName).canonicalFile }.getOrNull() ?: return null
        val prefix = root.path + File.separator
        if (!target.path.startsWith(prefix, ignoreCase = true)) return null
        return target
    }

    fun launchInstance(id: String) {
        if (operation.value?.running == true || launchJob?.isActive == true) {
            notify("已有任务正在进行，请稍候")
            return
        }
        val instance = instances.value.firstOrNull { it.id == id } ?: return
        val player = activeAccount()
        if (player == null) {
            notify("请先在账号页面添加账号")
            return
        }
        operation.value = DesktopOperationState("启动 ${instance.name}", "检查账号登录…")
        launchJob = scope.launch {
            try {
                val session = sessionFor(player)
                if (player.kind == DesktopAccountKind.MICROSOFT && player.autoSkin) {
                    startMicrosoftSkinSync(player, session.accessToken)
                }
                val result = gameLauncher.launch(instance, session, settings.value) { stage, fraction ->
                    operation.value = operation.value?.copy(stage = stage, progress = fraction)
                }
                val process = result.process
                runningGames.register(process, instance.name)
                markInstalled(instance.id, result.versionId)
                operation.value = null
                notify("已启动 ${instance.name}")
                gameLaunched.tryEmit(Unit)
                scope.launch {
                    val code = withContext(Dispatchers.IO) { runCatching { process.waitFor() }.getOrNull() }
                    val stoppedByUser = runningGames.markExited(process)
                    if (!stoppedByUser && code != null && code != 0) {
                        notify("Minecraft 异常退出（代码 $code）")
                    }
                    gameExited.tryEmit(Unit)
                }
            } catch (cancelled: CancellationException) {
                operation.value = null
                throw cancelled
            } catch (error: Exception) {
                val message = error.message?.takeIf { it.isNotBlank() } ?: "启动失败"
                operation.value = DesktopOperationState(
                    title = "启动 ${instance.name} 失败",
                    stage = "",
                    running = false,
                    error = message,
                )
                notify("启动失败：$message")
            } finally {
                if (launchJob === coroutineContext[Job]) launchJob = null
            }
        }
    }

    fun cancelOperation() {
        val job = launchJob ?: return
        if (!job.isActive) return
        operation.value = null
        job.cancel()
        notify("已取消启动")
    }

    /** Forcibly ends every Minecraft process started during this session. */
    fun stopAllRunningGames() {
        val count = runningGames.stopAll()
        if (count == 0) {
            notify("没有正在运行的 Minecraft 实例")
        } else {
            notify("已结束 $count 个运行中的 Minecraft 实例")
        }
    }

    fun dismissOperationError() {
        if (operation.value?.running == false) operation.value = null
    }

    private fun markInstalled(id: String, versionId: String = "") {
        val updated = instances.value.map {
            if (it.id != id) return@map it
            val installed = it.copy(
                launchCount = it.launchCount + 1,
                gameInstalled = true,
                launchVersionId = it.launchVersionId.ifBlank { versionId },
            )
            if (installed == it) it else installed
        }
        if (updated == instances.value) return
        instances.value = updated
        store.saveInstances(updated)
    }

    private fun updateAccount(
        accountId: String,
        transform: (DesktopAccount) -> DesktopAccount,
    ) {
        val next = accounts.value.map { if (it.id == accountId) transform(it) else it }
        accounts.value = next
        store.saveAccounts(next)
    }

    private fun isValidSkinBytes(bytes: ByteArray): Boolean {
        if (bytes.isEmpty() || bytes.size > SKIN_MAX_BYTES) return false
        if (!TexturePng.isPng(bytes)) return false
        val (width, height) = TexturePng.size(bytes) ?: return false
        if (width <= 0 || height <= 0 || width % 64 != 0) return false
        val scale = width / 64
        if (scale !in 1..4) return false
        return height == 64 * scale || height == 32 * scale
    }

    private suspend fun sessionFor(account: DesktopAccount): GameSession {
        if (account.kind == DesktopAccountKind.OFFLINE) {
            return OfflineAuth.session(account.nick)
        }
        return microsoftSession(account)
    }

    private data class StoredTokens(
        val access: String?,
        val refresh: String?,
        val expiresAt: Long,
    )

    private suspend fun readTokens(accountId: String): StoredTokens = withContext(Dispatchers.IO) {
        StoredTokens(
            access = vault.read(msTokenKey(accountId)),
            refresh = vault.read(msRefreshKey(accountId)),
            expiresAt = vault.read(msExpiresKey(accountId))?.toLongOrNull() ?: 0L,
        )
    }

    private suspend fun writeTokens(accountId: String, ready: DevicePoll.Ready) {
        withContext(Dispatchers.IO) {
            vault.write(msTokenKey(accountId), ready.session.accessToken)
            vault.write(msRefreshKey(accountId), ready.refreshToken)
            vault.write(
                msExpiresKey(accountId),
                (System.currentTimeMillis() + ready.expiresInSec * 1000L).toString(),
            )
        }
    }

    private fun tokenDue(expiresAt: Long): Boolean =
        expiresAt <= 0L || System.currentTimeMillis() >= expiresAt - REFRESH_MARGIN_MS

    private suspend fun microsoftSession(account: DesktopAccount): GameSession {
        val stored = readTokens(account.id)
        var rejected = false
        if (!stored.access.isNullOrEmpty() && !tokenDue(stored.expiresAt)) {
            if (microsoftAuth.tokenAccepted(stored.access) != false) {
                return GameSession(account.nick, account.uuid, stored.access, account.xuid)
            }
            rejected = true
        }
        return refreshLock.withLock {
            val current = readTokens(account.id)
            val access = current.access
            if (!access.isNullOrEmpty() && access != stored.access && !tokenDue(current.expiresAt)) {
                return@withLock GameSession(account.nick, account.uuid, access, account.xuid)
            }
            val refreshToken = current.refresh
            if (refreshToken.isNullOrEmpty()) {
                if (!access.isNullOrEmpty() && !rejected && System.currentTimeMillis() < current.expiresAt) {
                    return@withLock GameSession(account.nick, account.uuid, access, account.xuid)
                }
                throw IOException("Microsoft 登录已失效，请在账号页面重新登录")
            }
            val ready = try {
                microsoftAuth.refresh(refreshToken)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (required: MicrosoftSignInRequired) {
                clearMicrosoftTokens(account.id)
                throw IOException("Microsoft 登录已失效，请在账号页面重新登录", required)
            } catch (error: IOException) {
                if (!access.isNullOrEmpty() && !rejected && System.currentTimeMillis() < current.expiresAt) {
                    notify("Microsoft 登录未能刷新，使用未过期缓存启动")
                    return@withLock GameSession(account.nick, account.uuid, access, account.xuid)
                }
                throw IOException("Microsoft 登录刷新失败，请检查网络或在账号页面重新登录", error)
            }
            writeTokens(account.id, ready)
            GameSession(ready.session.nick, ready.session.uuid, ready.session.accessToken, ready.session.xuid)
        }
    }

    private suspend fun clearMicrosoftTokens(accountId: String) {
        withContext(Dispatchers.IO) {
            vault.remove(msTokenKey(accountId))
            vault.remove(msRefreshKey(accountId))
            vault.remove(msExpiresKey(accountId))
        }
    }

    private fun normalizeSelections() {
        val settingsNow = settings.value
        val active = settingsNow.activeAccountId.takeIf { id -> accounts.value.any { it.id == id } }
            ?: accounts.value.firstOrNull()?.id.orEmpty()
        val selected = settingsNow.selectedInstanceId.takeIf { id -> instances.value.any { it.id == id } }
            ?: instances.value.firstOrNull()?.id.orEmpty()
        val interval = settingsNow.updateCheckInterval
            .takeIf { it in UPDATE_CHECK_INTERVALS } ?: UPDATE_CHECK_DEFAULT
        val memoryMode = settingsNow.memoryMode
            .takeIf { it == MEMORY_MODE_MANUAL } ?: MEMORY_MODE_AUTO
        val memoryMb = settingsNow.memoryMb.coerceIn(MEMORY_MIN_MB, MEMORY_MAX_MB)
        val deleteMode = settingsNow.instanceDeleteMode.takeIf {
            it == INSTANCE_DELETE_LIST_ONLY || it == INSTANCE_DELETE_FOLDER
        } ?: INSTANCE_DELETE_LIST_ONLY
        if (active != settingsNow.activeAccountId ||
            selected != settingsNow.selectedInstanceId ||
            interval != settingsNow.updateCheckInterval ||
            memoryMode != settingsNow.memoryMode ||
            memoryMb != settingsNow.memoryMb ||
            deleteMode != settingsNow.instanceDeleteMode
        ) {
            val next = settingsNow.copy(
                activeAccountId = active,
                selectedInstanceId = selected,
                updateCheckInterval = interval,
                memoryMode = memoryMode,
                memoryMb = memoryMb,
                instanceDeleteMode = deleteMode,
            )
            settings.value = next
            store.saveSettings(next)
        }
    }

    private fun notify(message: String) {
        events.tryEmit(message)
    }

    fun notifyUser(message: String) {
        notify(message)
    }

    private fun msTokenKey(accountId: String) = "$accountId:ms-token"
    private fun msRefreshKey(accountId: String) = "$accountId:ms-refresh"
    private fun msExpiresKey(accountId: String) = "$accountId:ms-expires"

    private companion object {
        const val LEGACY_LAUNCHER_VISIBILITY_HIDE = "hide"
        const val AUTO_IMPORT_INTERVAL_MS = 10_000L
        const val REFRESH_MARGIN_MS = 60 * 60 * 1000L
        const val SKIN_MAX_BYTES = 4 * 1024 * 1024
        val ILLEGAL_NAME_CHARS = Regex("[\\u0000-\\u001f\\u007f<>/\\\\:]")
        val WINDOWS_RESERVED_NAMES: Set<String> = setOf(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
        )
    }
}
