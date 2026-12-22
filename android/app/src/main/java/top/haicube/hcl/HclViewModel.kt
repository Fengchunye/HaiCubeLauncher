package top.haicube.hcl

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.MediaStore
import android.text.Html
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.millida.launcher.core.account.DevicePoll
import net.millida.launcher.core.account.DeviceCodePrompt
import net.millida.launcher.core.account.GameSession
import net.millida.launcher.core.account.MicrosoftAuth
import net.millida.launcher.core.account.MicrosoftSignInRequired
import net.millida.launcher.core.account.MILLIDA_API
import net.millida.launcher.core.account.OfflineAuth
import net.millida.launcher.core.account.SecretVault
import net.millida.launcher.core.catalog.CatalogItem
import net.millida.launcher.core.catalog.CatalogVersion
import net.millida.launcher.core.catalog.ContentKind
import net.millida.launcher.core.catalog.CurseForgeCatalog
import net.millida.launcher.core.GameLayout
import net.millida.launcher.core.http.DownloadSource
import net.millida.launcher.core.http.Downloader
import net.millida.launcher.core.http.TransferProgress
import net.millida.launcher.core.loader.LoaderKind
import net.millida.launcher.core.packs.PackArchive
import net.millida.launcher.core.packs.PackContent
import net.millida.launcher.core.packs.PackFormat
import net.millida.launcher.core.packs.ForgeCdn
import net.millida.launcher.core.runtime.RuntimeInstaller
import net.millida.launcher.core.runtime.runtimeManifestUrl
import top.haicube.hcl.data.AccountKind
import top.haicube.hcl.data.AccountSkins
import top.haicube.hcl.data.AppSettings
import top.haicube.hcl.data.AvatarExportResult
import top.haicube.hcl.data.CustomServer
import top.haicube.hcl.data.EncryptedVault
import top.haicube.hcl.data.GameAccount
import top.haicube.hcl.data.GameInstance
import top.haicube.hcl.data.HclApi
import top.haicube.hcl.data.InstancePaths
import top.haicube.hcl.data.InstanceContentItem
import top.haicube.hcl.data.InstanceContentKind
import top.haicube.hcl.data.InstanceContentManager
import top.haicube.hcl.data.LauncherStore
import top.haicube.hcl.data.MinecraftVersion
import top.haicube.hcl.data.MinecraftCoreInstaller
import top.haicube.hcl.data.MicrosoftSkins
import top.haicube.hcl.data.ModpackArchiveReader
import top.haicube.hcl.data.ModpackContentInstaller
import top.haicube.hcl.data.ParsedModpack
import top.haicube.hcl.data.packFormatLabel
import top.haicube.hcl.data.ModrinthInstallRules
import top.haicube.hcl.data.ModrinthFile
import top.haicube.hcl.data.ModrinthProject
import top.haicube.hcl.data.ModrinthSearchFilters
import top.haicube.hcl.data.ModrinthVersion
import top.haicube.hcl.data.ProjectSource
import top.haicube.hcl.data.SettingsRepository
import top.haicube.hcl.data.SkinVariant
import top.haicube.hcl.data.UPDATE_CHECK_LAUNCH
import top.haicube.hcl.data.isValidServerUrl
import top.haicube.hcl.data.normalizeServerUrl
import top.haicube.hcl.data.validateCustomServerAddress
import top.haicube.hcl.game.GameActivity
import top.haicube.hcl.ui.DownloadsUiState
import top.haicube.hcl.ui.BootstrapTaskState
import top.haicube.hcl.ui.BootstrapTaskStatus
import top.haicube.hcl.ui.BootstrapUiState
import top.haicube.hcl.ui.GameInstallState
import top.haicube.hcl.ui.MicrosoftLoginUiState
import top.haicube.hcl.ui.ModpackImportState
import top.haicube.hcl.ui.ModpackPromptState
import top.haicube.hcl.ui.StatusUiState
import top.haicube.hcl.ui.UpdateUiState
import top.haicube.hcl.ui.initialBootstrapUiState
import top.haicube.hcl.util.ApkInstaller
import top.haicube.hcl.util.InstallOutcome
import top.haicube.hcl.util.sha1Of
import top.haicube.hcl.util.sha256Of
import top.haicube.hcl.work.UpdateScheduler

private sealed interface PendingModpack {
    val fileName: String

    data class Archive(
        override val fileName: String,
        val packageFile: File,
        val workDir: File,
        val parsed: ParsedModpack,
    ) : PendingModpack

    data class Download(
        override val fileName: String,
        val displayName: String,
        val project: ModrinthProject,
        val version: ModrinthVersion,
        val file: ModrinthFile,
    ) : PendingModpack
}

private val APP_LOADERS = setOf("Vanilla", "Fabric", "Forge", "NeoForge")

class HclViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SettingsRepository(application)
    private val store = LauncherStore(application)
    private val app: Application = application
    private val secretVault: SecretVault by lazy { EncryptedVault(app) }
    private val microsoftAuth: MicrosoftAuth by lazy {
        MicrosoftAuth(Downloader.shared(), BuildConfig.MICROSOFT_CLIENT_ID)
    }
    private val microsoftRefreshLock = Mutex()
    private var microsoftLoginJob: Job? = null
    private val microsoftSkinSyncs = mutableSetOf<String>()

    val settings: StateFlow<AppSettings> = repository.settings.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AppSettings(),
    )

    private val initialAccountState = store.loadAccountState()
    val accounts = MutableStateFlow(initialAccountState.accounts)
    val activeAccountId = MutableStateFlow(initialAccountState.activeAccountId)
    val account = MutableStateFlow(
        initialAccountState.accounts.firstOrNull { it.id == initialAccountState.activeAccountId },
    )
    val instances = MutableStateFlow(store.loadInstances())
    val selectedInstanceId = MutableStateFlow(
        store.loadSelectedInstanceId()?.takeIf { id -> instances.value.any { it.id == id } },
    )
    val downloads = MutableStateFlow(DownloadsUiState())
    val update = MutableStateFlow(UpdateUiState())
    val updateSuccessVisible = MutableStateFlow(false)
    val status = MutableStateFlow(StatusUiState())
    val bootstrap = MutableStateFlow(initialBootstrapUiState())
    val install = MutableStateFlow<GameInstallState?>(null)
    val modpackImport = MutableStateFlow<ModpackImportState?>(null)
    val modpackPrompt = MutableStateFlow<ModpackPromptState?>(null)
    val contentRevision = MutableStateFlow(0)
    val events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val microsoftLogin = MutableStateFlow<MicrosoftLoginUiState?>(null)

    private val api = HclApi()
    private val curseForge = CurseForgeCatalog(Downloader())
    private val modpackReader = ModpackArchiveReader()
    private var pendingModpack: PendingModpack? = null
    private var modpackPromptGeneration = 0L
    private val contentManager = InstanceContentManager(app)
    private var updateScheduleApplied: String? = null
    private var serverGeneration = 0
    private var initialUpdateCheckStarted = false
    private var updateLaunchRecorded = false
    private var modrinthSearchGeneration = 0
    private var modrinthDetailGeneration = 0
    private var modrinthCategoriesGeneration = 0
    private var loaderGeneration = 0
    private var installJob: Job? = null
    private val installQueue = ArrayDeque<GameInstance>()
    private var statusJob: Job? = null
    private var lastStatusServerUrl: String? = null
    private val statusMutex = Mutex()
    private var bootstrapJob: Job? = null
    private var bootstrapStarted = false

    init {
        if (selectedInstanceId.value == null) {
            val first = instances.value.firstOrNull()?.id
            if (first != null) {
                selectedInstanceId.value = first
                store.saveSelectedInstanceId(first)
            }
        }
        accounts.value
            .filter { it.kind == AccountKind.MICROSOFT && it.autoSkin && it.skinFile == null }
            .forEach { account ->
                startMicrosoftSkinSync(account, accessToken = null, replaceExisting = false)
            }
        viewModelScope.launch {
            settings.collect { value ->
                if (!value.loaded) return@collect
                if (!updateLaunchRecorded) {
                    updateLaunchRecorded = true
                    val previousVersion = value.lastLaunchedVersionCode
                    val hadExistingData = accounts.value.isNotEmpty() || instances.value.isNotEmpty()
                    if (
                        (previousVersion > 0 && previousVersion < BuildConfig.VERSION_CODE) ||
                        (previousVersion == 0 && hadExistingData && BuildConfig.VERSION_CODE > 1)
                    ) {
                        updateSuccessVisible.value = true
                    }
                    if (previousVersion != BuildConfig.VERSION_CODE) {
                        repository.setLastLaunchedVersionCode(BuildConfig.VERSION_CODE)
                    }
                }
                api.downloadSource = DownloadSource.fromId(value.downloadSource)
                if (updateScheduleApplied != value.updateCheckInterval) {
                    updateScheduleApplied = value.updateCheckInterval
                    UpdateScheduler.apply(app, value.updateCheckInterval)
                }
                // "每次打开" checks from the app on every launch; daily/weekly/monthly are
                // handled by WorkManager (UpdateScheduler), so no in-app check here.
                if (!initialUpdateCheckStarted
                    && value.updateCheckInterval == UPDATE_CHECK_LAUNCH
                    && value.serverUrl.isNotBlank()
                ) {
                    initialUpdateCheckStarted = true
                    checkForUpdate(manual = false)
                }
                if (value.serverUrl != lastStatusServerUrl) {
                    lastStatusServerUrl = value.serverUrl
                    startStatusLoop(value.serverUrl)
                }
                if (!bootstrapStarted && !value.bootstrapCompleted) {
                    bootstrapStarted = true
                    startBootstrap()
                }
            }
        }
    }

    /* ---------- first-run runtime components ---------- */

    private fun startBootstrap() {
        bootstrapJob?.cancel()
        bootstrap.value = initialBootstrapUiState().copy(running = true)
        bootstrapJob = viewModelScope.launch {
            try {
                val abi = deviceAbi()
                if (abi != "arm64-v8a") {
                    throw IOException(
                        "当前设备架构 ${abi.ifBlank { "未知" }} 暂不支持运行时组件；HCL 目前只提供 arm64-v8a 运行时。",
                    )
                }
                val engineLayout = GameLayout(File(app.filesDir, "engine")).also { it.ensure() }
                val downloader = Downloader()
                val installer = RuntimeInstaller(
                    layout = engineLayout,
                    downloader = downloader,
                    manifestUrl = runtimeManifestUrl(abi),
                )
                runBootstrapTask("manifest") {
                    installer.manifest()
                }
                runBootstrapTask("graphics") {
                    installer.installLayer(rendererId = null) { progress ->
                        updateBootstrapProgress("graphics", progress)
                    }
                }
                runBootstrapTask("java8") {
                    installer.installJava(javaMajor = 8, abi = abi) { progress ->
                        updateBootstrapProgress("java8", progress)
                    }
                }
                runBootstrapTask("java21") {
                    installer.installJava(javaMajor = 21, abi = abi) { progress ->
                        updateBootstrapProgress("java21", progress)
                    }
                }
                runBootstrapTask("java25") {
                    installer.installJava(javaMajor = 25, abi = abi) { progress ->
                        updateBootstrapProgress("java25", progress)
                    }
                }
                bootstrap.update { it.copy(running = false, error = null) }
                repository.setBootstrapCompleted(true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                bootstrap.update {
                    it.copy(
                        running = false,
                        error = error.message ?: "运行时组件准备失败",
                    )
                }
            }
        }
    }

    private suspend fun runBootstrapTask(
        id: String,
        block: suspend () -> Unit,
    ) {
        updateBootstrapTask(id) {
            it.copy(status = BootstrapTaskStatus.RUNNING, progress = null, detail = null)
        }
        try {
            withContext(Dispatchers.IO) { block() }
            updateBootstrapTask(id) {
                it.copy(status = BootstrapTaskStatus.DONE, progress = 1f, detail = "已完成")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            updateBootstrapTask(id) {
                it.copy(
                    status = BootstrapTaskStatus.FAILED,
                    detail = error.message ?: "下载失败",
                )
            }
            throw error
        }
    }

    private fun updateBootstrapTask(id: String, transform: (BootstrapTaskState) -> BootstrapTaskState) {
        bootstrap.update { state ->
            state.copy(
                tasks = state.tasks.map { task ->
                    if (task.id == id) transform(task) else task
                },
            )
        }
    }

    private fun updateBootstrapProgress(id: String, progress: TransferProgress) {
        val fraction = if (progress.totalBytes > 0) {
            (progress.doneBytes.toFloat() / progress.totalBytes).coerceIn(0f, 1f)
        } else {
            null
        }
        updateBootstrapTask(id) { it.copy(progress = fraction) }
    }

    fun retryBootstrap() {
        bootstrapStarted = true
        startBootstrap()
    }

    fun skipBootstrap() {
        viewModelScope.launch {
            bootstrapJob?.cancel()
            bootstrap.update { it.copy(running = false) }
            repository.setBootstrapCompleted(true)
        }
    }

    private fun deviceAbi(): String {
        val abi = when (File(app.applicationInfo.nativeLibraryDir.orEmpty()).name) {
            "arm64" -> "arm64-v8a"
            "arm" -> "armeabi-v7a"
            "x86_64" -> "x86_64"
            "x86" -> "x86"
            else -> null
        }
        return abi ?: Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
    }

    /* ---------- server status ---------- */

    private fun startStatusLoop(serverUrl: String) {
        statusJob?.cancel()
        statusJob = null
        status.value = StatusUiState()
        if (serverUrl.isBlank()) return
        statusJob = viewModelScope.launch {
            while (isActive) {
                refreshStatusInternal(serverUrl, force = false, manual = false)
                delay(STATUS_REFRESH_SECONDS * 1000L)
            }
        }
    }

    fun refreshStatusNow() {
        val serverUrl = lastStatusServerUrl?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            refreshStatusInternal(serverUrl, force = true, manual = true)
        }
    }

    private suspend fun refreshStatusInternal(
        serverUrl: String,
        force: Boolean,
        manual: Boolean,
    ) {
        if (serverUrl != lastStatusServerUrl) return
        statusMutex.withLock {
            if (serverUrl != lastStatusServerUrl) return
            status.update {
                it.copy(
                    refreshing = true,
                    error = if (it.snapshot == null) null else it.error,
                )
            }
            try {
                val snapshot = api.getStatus(serverUrl, force)
                if (serverUrl == lastStatusServerUrl) {
                    status.value = StatusUiState(
                        snapshot = snapshot,
                        refreshing = false,
                        error = null,
                        lastLoadedAt = System.currentTimeMillis(),
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (serverUrl == lastStatusServerUrl) {
                    val message = error.message ?: "无法获取服务器状态"
                    status.update { it.copy(refreshing = false, error = message) }
                    if (manual) notifyUser(message)
                }
            } finally {
                if (serverUrl == lastStatusServerUrl) {
                    status.update { it.copy(refreshing = false) }
                }
            }
        }
    }

    companion object {
        const val STATUS_REFRESH_SECONDS = 30
        private const val MICROSOFT_LOGIN_URL = "https://www.microsoft.com/link"
        private const val MS_REFRESH_MARGIN_MS = 60 * 60 * 1000L
    }

    /* ---------- settings ---------- */

    fun setTheme(value: String) {
        viewModelScope.launch { repository.setTheme(value) }
    }

    fun setAccent(value: String) {
        viewModelScope.launch { repository.setAccent(value) }
    }

    fun saveServerUrl(raw: String): Boolean {
        val normalized = normalizeServerUrl(raw)
        if (!isValidServerUrl(normalized)) {
            notifyUser("更新服务地址无效")
            return false
        }
        viewModelScope.launch {
            repository.setServerUrl(normalized)
            serverGeneration += 1
            notifyUser("更新服务地址已保存")
        }
        return true
    }

    fun setUpdateCheckInterval(value: String) {
        viewModelScope.launch { repository.setUpdateCheckInterval(value) }
    }

    fun setAutoDownloadUpdates(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoDownloadUpdates(enabled) }
        if (enabled) {
            val state = update.value
            if (state.latest != null && state.downloadedFile == null && !state.downloading) {
                downloadUpdate()
            }
        }
    }

    fun addCustomServer(address: String, displayName: String, note: String): Boolean {
        val cleanedAddress = address.trim()
        val problem = validateCustomServerAddress(
            cleanedAddress,
            settings.value.customServers,
        )
        if (problem != null) {
            notifyUser(problem)
            return false
        }
        val entry = CustomServer(
            id = UUID.randomUUID().toString(),
            address = cleanedAddress,
            name = displayName.trim(),
            note = note.trim(),
        )
        viewModelScope.launch {
            val current = settings.value.customServers
            if (current.any { it.address.equals(cleanedAddress, ignoreCase = true) }) {
                notifyUser("这个服务器地址已经添加过了")
                return@launch
            }
            repository.setCustomServers(current + entry)
        }
        return true
    }

    fun deleteCustomServer(id: String) {
        viewModelScope.launch {
            repository.setCustomServers(
                settings.value.customServers.filterNot { it.id == id },
            )
        }
    }

    fun setDownloadSource(value: String) {
        viewModelScope.launch { repository.setDownloadSource(value) }
    }

    fun setStatusTwoColumns(value: Boolean) {
        viewModelScope.launch { repository.setStatusTwoColumns(value) }
    }

    fun setPureBlack(value: Boolean) {
        viewModelScope.launch { repository.setPureBlack(value) }
    }

    fun setAnimationsEnabled(value: Boolean) {
        viewModelScope.launch { repository.setAnimationsEnabled(value) }
    }

    fun setVersionIsolationDefault(value: Boolean) {
        viewModelScope.launch {
            repository.setVersionIsolationDefault(value)
            contentRevision.update { it + 1 }
        }
    }

    fun isVersionIsolated(instance: GameInstance): Boolean =
        instance.isolated ?: settings.value.versionIsolationDefault

    /* ---------- account ---------- */

    fun addOfflineAccount(name: String): Boolean {
        if (!LauncherStore.isValidOfflineName(name)) {
            notifyUser("请输入 1–16 个字符的离线玩家名，不能包含 <>/\\ 等符号")
            return false
        }
        val normalized = LauncherStore.normalizeOfflineName(name)
        if (accounts.value.any {
                it.kind == AccountKind.OFFLINE && it.name.equals(normalized, ignoreCase = true)
            }
        ) {
            notifyUser("已存在同名离线账号：$normalized")
            return false
        }
        val added = GameAccount(
            id = UUID.randomUUID().toString(),
            name = normalized,
            uuid = LauncherStore.offlineUuid(normalized),
            kind = AccountKind.OFFLINE,
        )
        applyAccountState(accounts.value + added, added.id)
        notifyUser("已添加离线账号：${added.name}")
        return true
    }

    fun selectAccount(id: String) {
        val target = accounts.value.firstOrNull { it.id == id } ?: return
        if (activeAccountId.value == id) return
        applyAccountState(accounts.value, id)
    }

    /** Starts (or restarts) Microsoft's device-code sign-in and keeps polling until it settles. */
    fun startMicrosoftLogin() {
        microsoftLoginJob?.cancel()
        microsoftLogin.value = MicrosoftLoginUiState(starting = true)
        microsoftLoginJob = viewModelScope.launch {
            try {
                val prompt = microsoftAuth.startDeviceFlow()
                microsoftLogin.value = MicrosoftLoginUiState(
                    userCode = prompt.userCode,
                    verificationUri = prompt.verificationUri,
                )
                openMicrosoftLogin(prompt)
                val deadline = System.currentTimeMillis() + prompt.expiresInSec * 1000L
                while (System.currentTimeMillis() < deadline) {
                    delay(prompt.intervalSec.coerceAtLeast(3) * 1000L)
                    when (val poll = microsoftAuth.poll(prompt.deviceCode)) {
                        DevicePoll.Pending -> Unit
                        is DevicePoll.Ready -> {
                            val account = saveMicrosoftAccount(poll)
                            microsoftLogin.value = null
                            notifyUser("已登录微软账号：${account.name}")
                            if (account.autoSkin) {
                                startMicrosoftSkinSync(
                                    account,
                                    accessToken = poll.session.accessToken,
                                    replaceExisting = true,
                                )
                            }
                            return@launch
                        }
                    }
                }
                microsoftLogin.value = MicrosoftLoginUiState(error = "Microsoft 登录代码已过期，请重试")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                microsoftLogin.value = MicrosoftLoginUiState(error = microsoftErrorText(error))
            }
        }
    }

    fun cancelMicrosoftLogin() {
        microsoftLoginJob?.cancel()
        microsoftLoginJob = null
        microsoftLogin.value = null
    }

    /**
     * Device-code sign-in is meant to be a one-tap action: put the code on the
     * clipboard and send the user straight to Microsoft's page. Both buttons stay
     * in the dialog as fallbacks when the browser Intent cannot be resolved.
     */
    private fun openMicrosoftLogin(prompt: DeviceCodePrompt) {
        runCatching {
            val clipboard = app.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Microsoft 登录代码", prompt.userCode))
        }
        runCatching {
            app.startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(prompt.verificationUri.ifBlank { MICROSOFT_LOGIN_URL }),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /**
     * Keeps a Microsoft account's avatar on the profile skin. A fresh login
     * replaces the previous automatic face; an app start or launch only fills a
     * missing one. Manually picked skins and default faces opt out via autoSkin.
     */
    private fun startMicrosoftSkinSync(
        account: GameAccount,
        accessToken: String?,
        replaceExisting: Boolean,
    ) {
        if (account.kind != AccountKind.MICROSOFT || !account.autoSkin) return
        synchronized(microsoftSkinSyncs) {
            if (!microsoftSkinSyncs.add(account.id)) return
        }
        viewModelScope.launch {
            try {
                val fetchedSkin = try {
                    withContext(Dispatchers.IO) {
                        MicrosoftSkins.fetch(
                            app,
                            account.id,
                            account.uuid,
                            accessToken,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                val newSkinFile = fetchedSkin ?: return@launch
                val current = accounts.value.firstOrNull { it.id == account.id }
                if (current == null || !current.autoSkin) {
                    AccountSkins.deleteSkinFile(app, newSkinFile)
                    return@launch
                }
                val previousSkinFile = current.skinFile
                if (!replaceExisting && !previousSkinFile.isNullOrBlank()) {
                    AccountSkins.deleteSkinFile(app, newSkinFile)
                    return@launch
                }
                val updated = current.copy(skinFile = newSkinFile)
                applyAccountState(
                    accounts.value.map { if (it.id == account.id) updated else it },
                    activeAccountId.value,
                )
                if (!previousSkinFile.isNullOrBlank() && previousSkinFile != newSkinFile) {
                    AccountSkins.deleteSkinFile(app, previousSkinFile)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Best effort: an unavailable texture must not break login or launch.
            } finally {
                synchronized(microsoftSkinSyncs) { microsoftSkinSyncs.remove(account.id) }
            }
        }
    }

    private suspend fun saveMicrosoftAccount(ready: DevicePoll.Ready): GameAccount {
        val session = ready.session
        if (session.uuid.isBlank()) throw IOException("Microsoft 返回的账号资料缺少 UUID")
        val existing = accounts.value.firstOrNull {
            it.kind == AccountKind.MICROSOFT && it.uuid.equals(session.uuid, ignoreCase = true)
        }
        val account = existing?.copy(
            name = session.nick.ifBlank { existing.name },
            uuid = session.uuid,
            xuid = session.xuid,
            autoSkin = true,
        ) ?: GameAccount(
            id = "microsoft:${session.uuid.lowercase()}",
            name = session.nick,
            uuid = session.uuid,
            kind = AccountKind.MICROSOFT,
            xuid = session.xuid,
            autoSkin = true,
        )
        storeMicrosoftTokens(account.id, ready)
        val next = if (existing == null) {
            accounts.value + account
        } else {
            accounts.value.map { if (it.id == account.id) account else it }
        }
        applyAccountState(next, account.id)
        return account
    }

    private fun microsoftErrorText(error: Throwable): String {
        val raw = error.message?.trim().orEmpty()
        return when {
            raw.contains("AADSTS70002", ignoreCase = true) ||
                raw.contains("public client", ignoreCase = true) ->
                "Azure 应用未开启公共客户端流。请在应用注册的“身份验证”中启用“允许公共客户端流”后重试。"
            raw.contains("AADSTS50011", ignoreCase = true) ->
                "Microsoft 返回了重定向 URI 错误，请检查应用注册。"
            raw.contains("Invalid app registration", ignoreCase = true) ->
                "Minecraft API 尚未放行这个应用 ID，请确认审批已通过。"
            raw.contains("лицензии", ignoreCase = true) ->
                "该 Microsoft 账号没有 Minecraft Java Edition 正版授权。"
            raw.contains("Xbox Live", ignoreCase = true) ||
                raw.contains("XSTS", ignoreCase = true) ->
                "Xbox Live 登录失败：请确认账号可用、地区支持 Xbox Live 且网络正常。"
            raw.contains("Minecraft", ignoreCase = true) ->
                "Minecraft 登录失败：请确认账号拥有正版授权且应用已通过 API 审批。"
            raw.contains("Сервер входа Microsoft", ignoreCase = true) ||
                raw.contains("Microsoft не выдал", ignoreCase = true) ||
                raw.contains("Microsoft не ответил", ignoreCase = true) ->
                "Microsoft 登录服务暂时没有响应，请稍后重试。"
            raw.isBlank() -> "Microsoft 登录失败，请稍后重试。"
            else -> "Microsoft 登录失败：$raw"
        }
    }

    private data class StoredMicrosoftTokens(
        val access: String?,
        val refresh: String?,
        val expiresAt: Long,
    )

    private suspend fun readMicrosoftTokens(accountId: String): StoredMicrosoftTokens =
        withContext(Dispatchers.IO) {
            StoredMicrosoftTokens(
                access = secretVault.read(msTokenKey(accountId)),
                refresh = secretVault.read(msRefreshKey(accountId)),
                expiresAt = secretVault.read(msExpiresKey(accountId))?.toLongOrNull() ?: 0L,
            )
        }

    private suspend fun storeMicrosoftTokens(accountId: String, ready: DevicePoll.Ready) {
        withContext(Dispatchers.IO) {
            secretVault.write(msTokenKey(accountId), ready.session.accessToken)
            secretVault.write(msRefreshKey(accountId), ready.refreshToken)
            secretVault.write(
                msExpiresKey(accountId),
                (System.currentTimeMillis() + ready.expiresInSec * 1000L).toString(),
            )
        }
    }

    private suspend fun clearMicrosoftTokens(accountId: String) {
        withContext(Dispatchers.IO) {
            secretVault.remove(msTokenKey(accountId))
            secretVault.remove(msRefreshKey(accountId))
            secretVault.remove(msExpiresKey(accountId))
        }
    }

    private fun microsoftTokenDue(expiresAt: Long): Boolean =
        expiresAt <= 0L || System.currentTimeMillis() >= expiresAt - MS_REFRESH_MARGIN_MS

    /**
     * Reuses a still-valid Minecraft access token, renewing it through the stored
     * Microsoft refresh token when it is due or rejected. The refresh is serialised
     * because a refresh token can only be spent once.
     */
    private suspend fun microsoftSession(account: GameAccount): GameSession {
        val stored = readMicrosoftTokens(account.id)
        val storedAccess = stored.access
        var rejected = false
        if (!storedAccess.isNullOrEmpty() && !microsoftTokenDue(stored.expiresAt)) {
            if (microsoftAuth.tokenAccepted(storedAccess) != false) {
                return GameSession(account.name, account.uuid, storedAccess, account.xuid)
            }
            rejected = true
        }
        return microsoftRefreshLock.withLock {
            val current = readMicrosoftTokens(account.id)
            val currentAccess = current.access
            if (!currentAccess.isNullOrEmpty() &&
                currentAccess != storedAccess &&
                !microsoftTokenDue(current.expiresAt)
            ) {
                return@withLock GameSession(account.name, account.uuid, currentAccess, account.xuid)
            }
            val refreshToken = current.refresh
            if (refreshToken.isNullOrEmpty()) {
                if (!currentAccess.isNullOrEmpty() && !rejected && System.currentTimeMillis() < current.expiresAt) {
                    return@withLock GameSession(account.name, account.uuid, currentAccess, account.xuid)
                }
                throw IOException("微软登录已失效，请在账号管理中重新登录 Microsoft 账号")
            }
            val ready = try {
                microsoftAuth.refresh(refreshToken)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (required: MicrosoftSignInRequired) {
                clearMicrosoftTokens(account.id)
                throw IOException("微软登录已失效，请在账号管理中重新登录 Microsoft 账号", required)
            } catch (error: IOException) {
                if (!currentAccess.isNullOrEmpty() && !rejected && System.currentTimeMillis() < current.expiresAt) {
                    notifyUser("Microsoft 登录未能刷新，使用未过期的缓存继续启动")
                    return@withLock GameSession(account.name, account.uuid, currentAccess, account.xuid)
                }
                throw IOException("Microsoft 登录刷新失败，请检查网络或重新登录", error)
            }
            storeMicrosoftTokens(account.id, ready)
            GameSession(
                nick = ready.session.nick,
                uuid = ready.session.uuid,
                accessToken = ready.session.accessToken,
                xuid = ready.session.xuid,
            )
        }
    }

    private fun msTokenKey(accountId: String) = "$accountId:ms-token"

    private fun msRefreshKey(accountId: String) = "$accountId:ms-refresh"

    private fun msExpiresKey(accountId: String) = "$accountId:ms-expires"

    fun deleteAccount(id: String) {
        val current = accounts.value
        val index = current.indexOfFirst { it.id == id }
        if (index < 0) return
        val target = current[index]
        val remaining = current.filterNot { it.id == id }
        val nextActiveId = if (activeAccountId.value == id) {
            remaining.getOrNull(index)?.id ?: remaining.lastOrNull()?.id
        } else {
            activeAccountId.value
        }
        applyAccountState(remaining, nextActiveId)
        // Imported skins live in app-private storage and belong to the account; drop them too.
        AccountSkins.deleteSkinFile(app, target.skinFile)
        if (target.kind == AccountKind.MICROSOFT) {
            runCatching {
                secretVault.remove(msTokenKey(target.id))
                secretVault.remove(msRefreshKey(target.id))
                secretVault.remove(msExpiresKey(target.id))
            }
        }
        notifyUser("已删除账号：${target.name}")
    }

    fun renameAccount(id: String, newName: String): Boolean {
        val target = accounts.value.firstOrNull { it.id == id } ?: return false
        if (target.kind != AccountKind.OFFLINE) {
            notifyUser("暂不支持重命名${target.kind.label}")
            return false
        }
        if (!LauncherStore.isValidOfflineName(newName)) {
            notifyUser("请输入 1–16 个字符的离线玩家名，不能包含 <>/\\ 等符号")
            return false
        }
        val normalized = LauncherStore.normalizeOfflineName(newName)
        if (accounts.value.any {
                it.id != id &&
                    it.kind == AccountKind.OFFLINE &&
                    it.name.equals(normalized, ignoreCase = true)
            }
        ) {
            notifyUser("已存在同名离线账号：$normalized")
            return false
        }
        if (normalized == target.name) return true
        val updated = target.copy(name = normalized, uuid = LauncherStore.offlineUuid(normalized))
        applyAccountState(
            accounts.value.map { if (it.id == id) updated else it },
            activeAccountId.value,
        )
        notifyUser("已重命名为：${updated.name}")
        return true
    }

    /** Keeps the account list, active id and launch-visible account in sync and persisted. */
    private fun applyAccountState(nextAccounts: List<GameAccount>, requestedActiveId: String?) {
        val activeId = requestedActiveId?.takeIf { id -> nextAccounts.any { it.id == id } }
            ?: nextAccounts.firstOrNull()?.id
        accounts.value = nextAccounts
        activeAccountId.value = activeId
        account.value = nextAccounts.firstOrNull { it.id == activeId }
        store.saveAccountState(nextAccounts, activeId)
    }

    /* ---------- account skins ---------- */

    /**
     * Validates and stores a user-picked skin PNG, derives the double-layer face, and persists
     * the new skin file on the account. Returns null on success or a user-facing error message.
     */
    suspend fun importAccountSkin(accountId: String, uri: Uri): String? {
        if (accounts.value.none { it.id == accountId }) return "账号不存在"
        return try {
            val newSkinFile = withContext(Dispatchers.IO) {
                AccountSkins.importSkin(app, accountId, uri)
            }
            val current = accounts.value.firstOrNull { it.id == accountId }
            if (current == null) {
                AccountSkins.deleteSkinFile(app, newSkinFile)
                return "账号已不存在"
            }
            val previousSkinFile = current.skinFile
            val updated = current.copy(skinFile = newSkinFile, autoSkin = false)
            applyAccountState(
                accounts.value.map { if (it.id == accountId) updated else it },
                activeAccountId.value,
            )
            if (!previousSkinFile.isNullOrBlank() && previousSkinFile != newSkinFile) {
                AccountSkins.deleteSkinFile(app, previousSkinFile)
            }
            null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            error.message ?: "无法读取皮肤文件"
        }
    }

    /** Switches the account to a default Steve/Alex avatar, removing any custom skin. */
    fun setDefaultSkin(accountId: String, variant: SkinVariant): Boolean {
        val current = accounts.value.firstOrNull { it.id == accountId } ?: return false
        if (current.skinFile == null && current.skinVariant == variant && !current.autoSkin) return true
        val previousSkinFile = current.skinFile
        val updated = current.copy(skinVariant = variant, skinFile = null, autoSkin = false)
        applyAccountState(
            accounts.value.map { if (it.id == accountId) updated else it },
            activeAccountId.value,
        )
        if (!previousSkinFile.isNullOrBlank()) AccountSkins.deleteSkinFile(app, previousSkinFile)
        return true
    }

    /** Removes a custom skin so the account falls back to its chosen default Steve/Alex face. */
    fun restoreDefaultSkin(accountId: String): Boolean {
        val current = accounts.value.firstOrNull { it.id == accountId } ?: return false
        val previousSkinFile = current.skinFile
        if (previousSkinFile == null && !current.autoSkin) return true
        val updated = current.copy(skinFile = null, autoSkin = false)
        applyAccountState(
            accounts.value.map { if (it.id == accountId) updated else it },
            activeAccountId.value,
        )
        if (!previousSkinFile.isNullOrBlank()) AccountSkins.deleteSkinFile(app, previousSkinFile)
        return true
    }

    /** Saves the current cropped face PNG to Downloads/HCL and reports a user-facing result. */
    suspend fun exportAccountAvatar(accountId: String): AvatarExportResult {
        val account = accounts.value.firstOrNull { it.id == accountId }
            ?: return AvatarExportResult(false, "导出头像失败：账号不存在")
        return try {
            val message = withContext(Dispatchers.IO) {
                AccountSkins.exportFace(app, account.name, account.skinFile, account.skinVariant)
            }
            AvatarExportResult(true, message)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AvatarExportResult(false, error.message ?: "导出头像失败")
        }
    }

    /* ---------- instances ---------- */

    fun createInstance(
        version: MinecraftVersion,
        loader: String = "Vanilla",
        loaderVersion: String = "",
    ): GameInstance {
        val instance = addInstance(version, loader, loaderVersion)
        enqueueInstall(instance, announce = false)
        notifyUser("已创建实例并开始下载游戏核心：${instance.name}")
        return instance
    }

    private fun addInstance(
        version: MinecraftVersion,
        loader: String,
        loaderVersion: String,
        preferredName: String? = null,
        exactName: Boolean = false,
    ): GameInstance {
        val existingNames = instances.value.map { it.name }.toSet()
        val defaultName = if (loader == "Vanilla") {
            version.id
        } else {
            "${version.id}-$loader"
        }
        val baseName = preferredName?.trim()?.takeIf { it.isNotEmpty() } ?: defaultName
        var name = baseName
        if (!exactName) {
            var suffix = 2
            while (name in existingNames) {
                name = "$baseName (${suffix++})"
            }
        }
        val instance = GameInstance(
            id = UUID.randomUUID().toString(),
            name = name,
            minecraftVersion = version.id,
            versionType = version.type,
            loader = loader,
            loaderVersion = loaderVersion,
        )
        val next = instances.value + instance
        instances.value = next
        store.saveInstances(next)
        selectedInstanceId.value = instance.id
        store.saveSelectedInstanceId(instance.id)
        val isolated = isVersionIsolated(instance)
        runCatching { InstancePaths.ensureCoreDirectory(app, instance) }
        runCatching { InstancePaths.ensureGameDirectory(app, instance, isolated) }
        return instance
    }

    fun createLoaderInstance(
        loader: String,
        gameVersion: String,
        loaderVersion: String,
    ) {
        val version = downloads.value.versions.firstOrNull { it.id == gameVersion }
            ?: MinecraftVersion(
                id = gameVersion,
                type = "release",
                releaseTime = "",
                url = "",
            )
        createInstance(version, loader = loader, loaderVersion = loaderVersion)
    }

    fun deleteInstance(id: String) {
        val target = removeInstanceRecord(id) ?: return
        notifyUser("已从列表移除实例：${target.name}")
    }

    fun instanceFolderPath(instance: GameInstance): String =
        InstancePaths.directory(app, instance).absolutePath

    fun deleteInstanceFolderAndRecord(instanceId: String) {
        val target = instances.value.firstOrNull { it.id == instanceId } ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val directory = InstancePaths.directory(app, target)
                    if (directory.exists() && !directory.deleteRecursively()) {
                        throw IOException("无法删除实例文件夹：${directory.absolutePath}")
                    }
                }
                removeInstanceRecord(instanceId)
                notifyUser("已删除实例文件夹：${target.name}")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notifyUser("删除实例文件夹失败：${error.message ?: "未知错误"}")
            }
        }
    }

    private fun removeInstanceRecord(id: String): GameInstance? {
        val target = instances.value.firstOrNull { it.id == id } ?: return null
        installQueue.removeAll { it.id == id }
        val next = instances.value.filterNot { it.id == id }
        instances.value = next
        store.saveInstances(next)
        if (selectedInstanceId.value == id) {
            val nextId = next.firstOrNull()?.id
            selectedInstanceId.value = nextId
            store.saveSelectedInstanceId(nextId)
        }
        return target
    }

    private fun discardInstance(instance: GameInstance) {
        installQueue.removeAll { it.id == instance.id }
        val next = instances.value.filterNot { it.id == instance.id }
        if (next.size != instances.value.size) {
            instances.value = next
            store.saveInstances(next)
        }
        if (selectedInstanceId.value == instance.id) {
            val nextId = next.firstOrNull()?.id
            selectedInstanceId.value = nextId
            store.saveSelectedInstanceId(nextId)
        }
        runCatching { InstancePaths.directory(app, instance).deleteRecursively() }
    }

    fun selectInstance(id: String) {
        if (instances.value.none { it.id == id }) return
        selectedInstanceId.value = id
        store.saveSelectedInstanceId(id)
    }

    fun toggleInstanceFavorite(id: String) {
        val current = instances.value.firstOrNull { it.id == id } ?: return
        val next = instances.value.map {
            if (it.id == id) it.copy(favorite = !current.favorite) else it
        }
        instances.value = next
        store.saveInstances(next)
        notifyUser(if (current.favorite) "已取消收藏：${current.name}" else "已收藏：${current.name}")
    }

    fun setInstanceIsolation(instanceId: String, isolated: Boolean?) {
        val current = instances.value.firstOrNull { it.id == instanceId } ?: return
        if (current.isolated == isolated) return
        val next = instances.value.map {
            if (it.id == instanceId) it.copy(isolated = isolated) else it
        }
        instances.value = next
        store.saveInstances(next)
        contentRevision.update { it + 1 }
    }

    suspend fun listInstanceContent(
        instance: GameInstance,
        kind: InstanceContentKind,
    ): List<InstanceContentItem> = withContext(Dispatchers.IO) {
        contentManager.list(instance, kind, isVersionIsolated(instance))
    }

    fun importInstanceContent(instance: GameInstance, kind: InstanceContentKind, uri: Uri) {
        viewModelScope.launch {
            try {
                val name = withContext(Dispatchers.IO) {
                    contentManager.import(instance, kind, uri, isVersionIsolated(instance))
                }
                notifyUser("已添加到${kind.label}：$name")
                contentRevision.update { it + 1 }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                notifyUser("添加失败：${error.message ?: "未知错误"}")
            }
        }
    }

    fun setInstanceContentEnabled(
        instance: GameInstance,
        kind: InstanceContentKind,
        name: String,
        enabled: Boolean,
    ) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    contentManager.setEnabled(
                        instance,
                        kind,
                        name,
                        enabled,
                        isVersionIsolated(instance),
                    )
                }
                contentRevision.update { it + 1 }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                notifyUser("无法改变启用状态：${error.message ?: "未知错误"}")
            }
        }
    }

    fun deleteInstanceContent(
        instance: GameInstance,
        kind: InstanceContentKind,
        name: String,
    ) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    contentManager.delete(instance, kind, name, isVersionIsolated(instance))
                }
                notifyUser("已删除：${name.removeSuffix(InstanceContentManager.DISABLED_SUFFIX)}")
                contentRevision.update { it + 1 }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                notifyUser("删除失败：${error.message ?: "未知错误"}")
            }
        }
    }

    fun setInstanceContentEnabledBatch(
        instance: GameInstance,
        kind: InstanceContentKind,
        names: Set<String>,
        enabled: Boolean,
    ) {
        if (names.isEmpty()) return
        if (!kind.canToggle) {
            notifyUser("${kind.label}不支持启用或禁用")
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                var changed = 0
                var failed = 0
                names.forEach { name ->
                    if (runCatching {
                            contentManager.setEnabled(
                                instance,
                                kind,
                                name,
                                enabled,
                                isVersionIsolated(instance),
                            )
                        }.isSuccess
                    ) {
                        changed += 1
                    } else {
                        failed += 1
                    }
                }
                changed to failed
            }
            if (result.first > 0) contentRevision.update { it + 1 }
            val action = if (enabled) "启用" else "禁用"
            notifyUser(
                "已${action} ${result.first} 项" +
                    if (result.second > 0) "，${result.second} 项失败" else "",
            )
        }
    }

    fun deleteInstanceContentBatch(
        instance: GameInstance,
        kind: InstanceContentKind,
        names: Set<String>,
    ) {
        if (names.isEmpty()) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                var deleted = 0
                var failed = 0
                names.forEach { name ->
                    if (runCatching {
                            contentManager.delete(
                                instance,
                                kind,
                                name,
                                isVersionIsolated(instance),
                            )
                        }.isSuccess
                    ) {
                        deleted += 1
                    } else {
                        failed += 1
                    }
                }
                deleted to failed
            }
            if (result.first > 0) contentRevision.update { it + 1 }
            notifyUser(
                "已删除 ${result.first} 项" +
                    if (result.second > 0) "，${result.second} 项失败" else "",
            )
        }
    }

    fun importModpack(uri: Uri) {
        if (modpackImport.value != null || modpackPrompt.value != null || pendingModpack != null) {
            notifyUser("已有整合包正在处理，请稍候")
            return
        }
        val fileName = displayName(uri)
        viewModelScope.launch {
            var packageFile: File? = null
            var workDir: File? = null
            try {
                modpackImport.value = ModpackImportState(
                    fileName = fileName,
                    stage = "读取整合包…",
                )
                val extension = if (fileName.endsWith(".mrpack", ignoreCase = true)) "mrpack" else "zip"
                val downloaded = File(app.cacheDir, "modpack-${UUID.randomUUID()}.$extension")
                packageFile = downloaded
                withContext(Dispatchers.IO) {
                    val input = app.contentResolver.openInputStream(uri)
                        ?: throw IOException("无法读取所选文件")
                    input.use { source ->
                        downloaded.outputStream().use { destination -> source.copyTo(destination) }
                    }
                }
                val unpacked = File(app.cacheDir, "modpack-work-${UUID.randomUUID()}")
                workDir = unpacked
                val parsed = withContext(Dispatchers.IO) {
                    PackArchive.unpack(downloaded, unpacked)
                    modpackReader.read(unpacked, nameHint(fileName))
                }
                if (parsed.format != PackFormat.GENERIC) validateStructuredPack(parsed.content)
                val defaultName = parsed.content.plan.name.trim().take(80).ifBlank { nameHint(fileName) }
                pendingModpack = PendingModpack.Archive(fileName, packageFile, unpacked, parsed)
                modpackPromptGeneration += 1
                modpackPrompt.value = ModpackPromptState(
                    id = modpackPromptGeneration,
                    title = "导入整合包",
                    fileName = fileName,
                    defaultName = defaultName,
                    formatLabel = packFormatLabel(parsed.format),
                    isGeneric = parsed.format == PackFormat.GENERIC,
                )
                modpackImport.value = null
                packageFile = null
                workDir = null
            } catch (cancelled: CancellationException) {
                packageFile?.delete()
                workDir?.deleteRecursively()
                modpackImport.value = null
                throw cancelled
            } catch (error: Exception) {
                packageFile?.delete()
                workDir?.deleteRecursively()
                modpackImport.value = null
                notifyUser("导入整合包失败：${modpackErrorMessage(error)}")
            }
        }
    }

    fun cancelModpackPrompt() {
        val pending = pendingModpack
        pendingModpack = null
        modpackPromptGeneration += 1
        modpackPrompt.value = null
        when (pending) {
            is PendingModpack.Archive -> {
                pending.packageFile.delete()
                pending.workDir.deleteRecursively()
            }
            is PendingModpack.Download -> Unit
            null -> Unit
        }
    }

    fun confirmModpackPrompt(
        name: String = "",
        targetInstanceId: String? = null,
        gameVersion: String? = null,
        loader: String? = null,
        loaderVersion: String? = null,
    ) {
        val pending = pendingModpack ?: return
        val cleanName = name.trim().take(80)
        val generic = pending is PendingModpack.Archive && pending.parsed.format == PackFormat.GENERIC
        if (generic) {
            if (targetInstanceId != null) {
                if (instances.value.none { it.id == targetInstanceId }) {
                    notifyUser("目标实例不存在")
                    return
                }
            } else {
                if (cleanName.isEmpty()) {
                    notifyUser("请输入实例名称")
                    return
                }
                if (gameVersion.isNullOrBlank()) {
                    notifyUser("请选择 Minecraft 版本")
                    return
                }
                val chosenLoader = loader?.trim().orEmpty()
                if (chosenLoader !in APP_LOADERS) {
                    notifyUser("请选择加载器")
                    return
                }
                if (chosenLoader != "Vanilla" && loaderVersion.isNullOrBlank()) {
                    notifyUser("请选择加载器版本")
                    return
                }
            }
        } else if (cleanName.isEmpty()) {
            notifyUser("请输入实例名称")
            return
        }
        pendingModpack = null
        modpackPromptGeneration += 1
        modpackPrompt.value = null
        modpackImport.value = ModpackImportState(fileName = pending.fileName, stage = "准备安装整合包…")
        viewModelScope.launch {
            try {
                when (pending) {
                    is PendingModpack.Download -> performDownloadedModpackInstall(pending, cleanName)
                    is PendingModpack.Archive -> performArchiveModpackInstall(
                        pending = pending,
                        chosenName = cleanName,
                        targetInstanceId = targetInstanceId,
                        gameVersion = gameVersion,
                        loader = loader?.trim().orEmpty(),
                        loaderVersion = loaderVersion?.trim().orEmpty(),
                    )
                }
            } catch (cancelled: CancellationException) {
                modpackImport.value = null
                throw cancelled
            } catch (error: Exception) {
                modpackImport.value = null
                notifyUser("导入整合包失败：${modpackErrorMessage(error)}")
            }
        }
    }

    fun loadModpackLoaderVersions(gameVersion: String, loader: String) {
        val prompt = modpackPrompt.value ?: return
        if (!prompt.isGeneric) return
        val key = "$gameVersion|$loader"
        if (loader == "Vanilla" || gameVersion.isBlank()) {
            modpackPrompt.update {
                it?.copy(
                    loaderVersions = emptyList(),
                    loadingLoaderVersions = false,
                    loaderVersionsError = null,
                    loaderVersionsKey = key,
                )
            }
            return
        }
        modpackPrompt.update {
            if (it?.id == prompt.id) {
                it.copy(
                    loaderVersions = emptyList(),
                    loadingLoaderVersions = true,
                    loaderVersionsError = null,
                    loaderVersionsKey = key,
                )
            } else {
                it
            }
        }
        viewModelScope.launch {
            try {
                val versions = api.getLoaderVersions(loader, gameVersion)
                modpackPrompt.update { current ->
                    if (current?.id == prompt.id && current.loaderVersionsKey == key) {
                        current.copy(
                            loaderVersions = versions,
                            loadingLoaderVersions = false,
                            loaderVersionsError = null,
                        )
                    } else {
                        current
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                modpackPrompt.update { current ->
                    if (current?.id == prompt.id && current.loaderVersionsKey == key) {
                        current.copy(
                            loadingLoaderVersions = false,
                            loaderVersionsError = error.message ?: "加载器版本加载失败",
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    private suspend fun performArchiveModpackInstall(
        pending: PendingModpack.Archive,
        chosenName: String,
        targetInstanceId: String?,
        gameVersion: String?,
        loader: String,
        loaderVersion: String,
    ) {
        var instance: GameInstance? = null
        try {
            if (pending.parsed.format == PackFormat.GENERIC) {
                if (!targetInstanceId.isNullOrBlank()) {
                    val target = instances.value.firstOrNull { it.id == targetInstanceId }
                        ?: throw IOException("目标实例不存在")
                    val root = InstancePaths.ensureGameDirectory(app, target, isVersionIsolated(target))
                    installModpackContent(pending.parsed.content, root)
                    notifyUser("已安装整合包内容到：${target.name}")
                    return
                }
                if (loader != "Vanilla" && loaderVersion.isBlank()) throw IOException("请选择加载器版本")
                instance = addInstance(
                    version = MinecraftVersion(id = gameVersion.orEmpty(), type = "release", releaseTime = "", url = ""),
                    loader = loader,
                    loaderVersion = loaderVersion,
                    preferredName = chosenName,
                    exactName = true,
                )
                val root = InstancePaths.ensureGameDirectory(app, instance, isVersionIsolated(instance))
                installModpackContent(pending.parsed.content, root)
                enqueueInstall(instance, announce = false)
                notifyUser("已导入整合包：${instance.name}，正在下载游戏核心")
                return
            }
            val plan = pending.parsed.content.plan
            instance = addInstance(
                version = MinecraftVersion(id = plan.gameVersion, type = "release", releaseTime = "", url = ""),
                loader = packAppLoader(plan.loader.id),
                loaderVersion = plan.loaderVersion,
                preferredName = chosenName,
                exactName = true,
            )
            val root = InstancePaths.ensureGameDirectory(app, instance, isVersionIsolated(instance))
            installModpackContent(pending.parsed.content, root)
            enqueueInstall(instance, announce = false)
            notifyUser("已导入整合包：${instance.name}，正在下载游戏核心")
        } catch (error: CancellationException) {
            instance?.let { discardInstance(it) }
            throw error
        } catch (error: Exception) {
            instance?.let { discardInstance(it) }
            throw error
        } finally {
            pending.packageFile.delete()
            pending.workDir.deleteRecursively()
            modpackImport.value = null
        }
    }

    private suspend fun performDownloadedModpackInstall(pending: PendingModpack.Download, chosenName: String) {
        val version = pending.version
        val fileInfo = pending.file
        var instance: GameInstance? = null
        var packageFile: File? = null
        var workDir: File? = null
        try {
            modpackImport.value = ModpackImportState(
                fileName = pending.fileName,
                stage = "下载整合包…",
                progress = 0f,
            )
            downloads.update { it.copy(downloadingVersionId = version.id, downloadProgress = 0f) }
            val tempDir = File(app.cacheDir, "resource-downloads").also { it.mkdirs() }
            val archiveFile = File(tempDir, "modpack-${version.source.id}-${version.id}.part")
            packageFile = archiveFile
            archiveFile.delete()
            var lastPercent = -1
            api.downloadFile(fileInfo.url, archiveFile) { downloaded, total ->
                val percent = if (total != null && total > 0) {
                    ((downloaded * 100) / total).toInt()
                } else {
                    -1
                }
                if (percent != lastPercent) {
                    lastPercent = percent
                    val progress = if (total != null && total > 0) {
                        (downloaded.toFloat() / total).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    downloads.update { it.copy(downloadProgress = progress) }
                    modpackImport.value = modpackImport.value?.copy(
                        stage = if (progress != null) "下载整合包… ${(progress * 100).toInt()}%" else "下载整合包…",
                        progress = progress,
                    )
                }
            }
            downloads.update { it.copy(downloadingVersionId = null, downloadProgress = null) }
            modpackImport.value = modpackImport.value?.copy(
                stage = "读取整合包…",
                progress = null,
                current = 0,
                total = 0,
            )
            val unpacked = File(app.cacheDir, "modpack-work-${UUID.randomUUID()}")
            workDir = unpacked
            val parsed = withContext(Dispatchers.IO) {
                PackArchive.unpack(archiveFile, unpacked)
                modpackReader.read(unpacked, nameHint(pending.displayName))
            }
            if (parsed.format == PackFormat.GENERIC) throw IOException("下载的文件不是受支持的整合包格式")
            validateStructuredPack(parsed.content)
            val plan = parsed.content.plan
            instance = addInstance(
                version = MinecraftVersion(id = plan.gameVersion, type = "release", releaseTime = "", url = ""),
                loader = packAppLoader(plan.loader.id),
                loaderVersion = plan.loaderVersion,
                preferredName = chosenName,
                exactName = true,
            )
            val root = InstancePaths.ensureGameDirectory(app, instance, isVersionIsolated(instance))
            installModpackContent(parsed.content, root)
            enqueueInstall(instance, announce = false)
            notifyUser("已导入整合包：${instance.name}，正在下载游戏核心")
        } catch (error: CancellationException) {
            instance?.let { discardInstance(it) }
            throw error
        } catch (error: Exception) {
            instance?.let { discardInstance(it) }
            throw error
        } finally {
            packageFile?.delete()
            workDir?.deleteRecursively()
            downloads.update { state ->
                if (state.downloadingVersionId == version.id) {
                    state.copy(downloadingVersionId = null, downloadProgress = null)
                } else {
                    state
                }
            }
            modpackImport.value = null
        }
    }

    private suspend fun installModpackContent(content: PackContent, root: File) {
        ModpackContentInstaller().install(content, root) { stage, current, total ->
            modpackImport.value = modpackImport.value?.copy(
                stage = stage,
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

    private fun nameHint(fileName: String): String =
        fileName.substringBeforeLast('.').substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001f<>:\"/\\\\|?*]"), "")
            .trim()
            .take(80)
            .ifBlank { "整合包" }

    private fun modpackErrorMessage(error: Exception): String {
        val message = error.message.orEmpty()
        return if (message.isBlank() || message.any { it in '\u0400'..'\u04FF' }) {
            "无法读取整合包内容，请检查文件后重试"
        } else {
            message
        }
    }

    private fun displayName(uri: Uri): String {
        val queried = runCatching {
            app.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        return queried?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "整合包"
    }

    fun launchInstance(instance: GameInstance) {
        val player = account.value
        if (player == null) {
            notifyUser("请先在首页添加账号，再启动游戏")
            return
        }
        if (instance.loader !in setOf("Vanilla", "Fabric", "Forge", "NeoForge")) {
            notifyUser("${instance.loader} 实例的启动尚未接入，目前支持原版、Fabric、Forge 与 NeoForge")
            return
        }
        if (instance.loader != "Vanilla" && instance.loaderVersion.isBlank()) {
            notifyUser("${instance.loader} 实例缺少加载器版本")
            return
        }
        if (!instance.gameInstalled) {
            notifyUser("游戏核心尚未下载完成，请先点开实例，在实例设置中下载游戏核心")
            return
        }

        when (player.kind) {
            AccountKind.OFFLINE -> openGame(instance, OfflineAuth.session(player.name))
            AccountKind.MICROSOFT -> viewModelScope.launch {
                try {
                    val session = microsoftSession(player)
                    openGame(instance, session)
                    if (player.autoSkin && player.skinFile == null) {
                        startMicrosoftSkinSync(
                            player,
                            accessToken = session.accessToken,
                            replaceExisting = false,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    notifyUser(error.message?.takeIf { it.isNotBlank() } ?: "微软登录已失效，请在账号管理中重新登录")
                }
            }
        }
    }

    private fun openGame(instance: GameInstance, session: GameSession) {
        val coreDirectory = InstancePaths.ensureCoreDirectory(app, instance)
        val gameDirectory = InstancePaths.ensureGameDirectory(
            app,
            instance,
            isVersionIsolated(instance),
        )
        val intent = Intent(app, GameActivity::class.java).apply {
            putExtra(GameActivity.EXTRA_INSTANCE_DIR, coreDirectory.absolutePath)
            putExtra(GameActivity.EXTRA_GAME_DIR, gameDirectory.absolutePath)
            putExtra(GameActivity.EXTRA_VERSION_ID, instance.minecraftVersion)
            putExtra(GameActivity.EXTRA_INSTANCE_NAME, instance.name)
            putExtra(GameActivity.EXTRA_NICK, session.nick)
            putExtra(GameActivity.EXTRA_UUID, session.uuid)
            putExtra(GameActivity.EXTRA_ACCESS_TOKEN, session.accessToken)
            putExtra(GameActivity.EXTRA_XUID, session.xuid)
            putExtra(GameActivity.EXTRA_LOADER, instance.loader)
            putExtra(GameActivity.EXTRA_LOADER_VERSION, instance.loaderVersion)
            putExtra(GameActivity.EXTRA_DOWNLOAD_SOURCE, settings.value.downloadSource)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launch = runCatching { app.startActivity(intent) }
        launch.onFailure { notifyUser("无法打开游戏界面：${it.message ?: "未知错误"}") }
        if (launch.isSuccess) {
            val next = instances.value.map {
                if (it.id == instance.id) it.copy(launchCount = it.launchCount + 1) else it
            }
            if (next != instances.value) {
                instances.value = next
                store.saveInstances(next)
            }
        }
    }

    fun installGameCore(instance: GameInstance) {
        enqueueInstall(instance, announce = true)
    }

    private fun enqueueInstall(instance: GameInstance, announce: Boolean) {
        if (instance.gameInstalled) {
            if (announce) notifyUser("${instance.name} 的游戏核心已经下载完成")
            return
        }
        if (instance.loader !in setOf("Vanilla", "Fabric", "Forge", "NeoForge")) {
            if (announce) notifyUser("${instance.loader} 加载器文件安装暂未接入")
            return
        }
        if (install.value?.instanceId == instance.id || installQueue.any { it.id == instance.id }) {
            if (announce) notifyUser("${instance.name} 已在下载队列中")
            return
        }
        installQueue.addLast(instance)
        if (installJob?.isActive == true) {
            if (announce) notifyUser("已将 ${instance.name} 加入下载队列")
            return
        }
        installJob = viewModelScope.launch {
            try {
                while (true) {
                    val queued = installQueue.removeFirstOrNull() ?: break
                    val instance = instances.value.firstOrNull { it.id == queued.id } ?: continue
                    if (instance.gameInstalled) continue
                    install.value = GameInstallState(
                        instanceId = instance.id,
                        instanceName = instance.name,
                        stage = "准备中",
                    )
                    try {
                        val result = MinecraftCoreInstaller(app, api).install(instance) { progress ->
                            install.update { state ->
                                if (state?.instanceId == instance.id) {
                                    state.copy(
                                        stage = progress.stage,
                                        current = progress.current,
                                        total = progress.total,
                                    )
                                } else {
                                    state
                                }
                            }
                        }
                        if (instances.value.any { it.id == instance.id }) {
                            markInstanceInstalled(instance.id)
                            val loaderNote = when (instance.loader) {
                                "Fabric" -> "；Fabric 加载器配置已就绪"
                                "Forge", "NeoForge" -> "；${instance.loader} 加载器将在首次启动时安装"
                                else -> ""
                            }
                            notifyUser("游戏核心已下载：Minecraft ${result.versionId}$loaderNote")
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        notifyUser(error.message ?: "下载游戏核心失败")
                    }
                }
            } finally {
                install.value = null
                installJob = null
            }
        }
    }

    private fun markInstanceInstalled(id: String) {
        val next = instances.value.map { instance ->
            if (instance.id == id) instance.copy(gameInstalled = true) else instance
        }
        instances.value = next
        store.saveInstances(next)
    }

    /* ---------- downloads ---------- */

    fun loadMinecraftVersions(force: Boolean = false) {
        val current = downloads.value
        if (current.loadingVersions) return
        if (current.versionsLoaded && !force) return
        downloads.value = current.copy(loadingVersions = true, versionsError = null)
        viewModelScope.launch {
            try {
                val versions = api.getMinecraftVersions()
                downloads.value = downloads.value.copy(
                    versions = versions,
                    loadingVersions = false,
                    versionsLoaded = true,
                    versionsError = null,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                downloads.value = downloads.value.copy(
                    loadingVersions = false,
                    versionsError = error.message ?: "加载 Minecraft 版本失败",
                )
            }
        }
    }

    fun ensureLoaderDefaults() {
        val state = downloads.value
        if (state.loaderGameVersion.isNotBlank()) {
            if (state.loaderVersions.isEmpty() && !state.loadingLoaders && state.loaderError == null) {
                loadLoaderVersions()
            }
            return
        }
        if (!state.versionsLoaded) return
        val defaultVersion = state.versions.firstOrNull { it.latest && it.type == "release" }?.id
            ?: state.versions.firstOrNull { it.type == "release" }?.id
            ?: return
        downloads.value = state.copy(loaderGameVersion = defaultVersion)
        loadLoaderVersions()
    }

    fun selectLoaderType(loader: String) {
        if (loader !in listOf("Fabric", "Forge", "NeoForge")) return
        if (downloads.value.loaderType == loader) return
        downloads.value = downloads.value.copy(
            loaderType = loader,
            loaderVersions = emptyList(),
            loaderError = null,
        )
        loadLoaderVersions()
    }

    fun selectLoaderGameVersion(gameVersion: String) {
        if (gameVersion.isBlank()) return
        downloads.value = downloads.value.copy(
            loaderGameVersion = gameVersion,
            loaderVersions = emptyList(),
            loaderError = null,
        )
        loadLoaderVersions()
    }

    fun loadLoaderVersions() {
        val state = downloads.value
        val loader = state.loaderType
        val gameVersion = state.loaderGameVersion
        if (gameVersion.isBlank()) return
        val generation = ++loaderGeneration
        downloads.value = state.copy(
            loadingLoaders = true,
            loaderVersions = emptyList(),
            loaderError = null,
        )
        viewModelScope.launch {
            try {
                val versions = api.getLoaderVersions(loader, gameVersion)
                if (generation != loaderGeneration) return@launch
                downloads.value = downloads.value.copy(
                    loadingLoaders = false,
                    loaderVersions = versions,
                    loaderError = null,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != loaderGeneration) return@launch
                downloads.value = downloads.value.copy(
                    loadingLoaders = false,
                    loaderVersions = emptyList(),
                    loaderError = error.message ?: "加载器版本加载失败",
                )
            }
        }
    }

    fun selectCatalogSource(source: ProjectSource, projectType: String, query: String) {
        if (projectType != "mod" || downloads.value.catalogSource == source) return
        downloads.update {
            it.copy(
                catalogSource = source,
                searchCategories = if (source == ProjectSource.MODRINTH) it.searchCategories else emptyList(),
            )
        }
        if (source == ProjectSource.MODRINTH) loadModrinthCategories(projectType)
        searchModrinth(projectType, query)
    }

    fun searchModrinth(
        projectType: String,
        query: String,
        filters: ModrinthSearchFilters? = null,
    ) {
        val generation = ++modrinthSearchGeneration
        val requestedFilters = filters ?: downloads.value.searchFilters
        val sourceFilters = if (
            downloads.value.searchedType.isNotEmpty() &&
            downloads.value.searchedType != projectType
        ) {
            requestedFilters.copy(category = "")
        } else {
            requestedFilters
        }
        val selectedFilters = normalizeModrinthFilters(
            projectType,
            sourceFilters,
        )
        val source = if (projectType == "mod") downloads.value.catalogSource else ProjectSource.MODRINTH
        val current = downloads.value
        downloads.value = current.copy(
            searching = true,
            searchError = null,
            searchedType = projectType,
            searchedQuery = query,
            searchFilters = selectedFilters,
            searchResults = emptyList(),
            catalogSource = if (projectType == "mod") source else current.catalogSource,
        )
        viewModelScope.launch {
            try {
                val results = if (source == ProjectSource.CURSEFORGE) {
                    searchCurseForgeMods(query, selectedFilters)
                } else {
                    api.searchModrinth(projectType, query, selectedFilters)
                }
                if (generation != modrinthSearchGeneration) return@launch
                downloads.value = downloads.value.copy(
                    searching = false,
                    searchResults = results,
                    searchError = null,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != modrinthSearchGeneration) return@launch
                downloads.value = downloads.value.copy(
                    searching = false,
                    searchError = if (source == ProjectSource.CURSEFORGE) {
                        "CurseForge 搜索失败，请检查网络后重试"
                    } else {
                        error.message ?: "Modrinth 搜索失败"
                    },
                )
            }
        }
    }

    private suspend fun searchCurseForgeMods(
        query: String,
        filters: ModrinthSearchFilters,
    ): List<ModrinthProject> {
        val loader = LoaderKind.entries.firstOrNull { it.id == filters.loader } ?: LoaderKind.VANILLA
        return try {
            curseForge.search(
                query = query.trim(),
                kind = ContentKind.MOD,
                gameVersion = filters.gameVersion.trim().takeIf { it.isNotEmpty() },
                loader = loader,
            ).map { it.toModrinthProject() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw IOException("CurseForge 搜索失败，请检查网络后重试", error)
        }
    }

    private fun CatalogItem.toModrinthProject(): ModrinthProject = ModrinthProject(
        id = projectId,
        slug = slug,
        title = title,
        description = description,
        projectType = "mod",
        author = author,
        downloads = downloads,
        iconUrl = iconUrl,
        source = ProjectSource.CURSEFORGE,
    )

    private fun CatalogVersion.toModrinthVersion(): ModrinthVersion {
        val primary = primaryFile()
        return ModrinthVersion(
            id = id,
            projectId = projectId,
            name = name.ifBlank { versionNumber },
            versionNumber = versionNumber.ifBlank { name },
            versionType = versionType.ifBlank { "release" },
            gameVersions = gameVersions,
            loaders = loaders,
            datePublished = datePublished,
            downloads = downloads,
            file = primary?.let { file ->
                ModrinthFile(
                    filename = file.filename,
                    url = file.url,
                    size = file.size,
                    sha1 = file.hashes["sha1"],
                )
            },
            source = ProjectSource.CURSEFORGE,
        )
    }

    private fun plainDescription(html: String): String = runCatching {
        Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().trim().take(4000)
    }.getOrDefault("")

    fun loadModrinthCategories(projectType: String) {
        if (projectType == "mod" && downloads.value.catalogSource == ProjectSource.CURSEFORGE) return
        val generation = ++modrinthCategoriesGeneration
        downloads.update { it.copy(searchCategories = emptyList()) }
        viewModelScope.launch {
            try {
                val categories = api.getModrinthCategories(projectType)
                if (generation != modrinthCategoriesGeneration) return@launch
                downloads.update { it.copy(searchCategories = categories) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Filters remain usable without the optional category tag list.
            }
        }
    }

    private fun normalizeModrinthFilters(
        projectType: String,
        filters: ModrinthSearchFilters,
    ): ModrinthSearchFilters {
        val allowedLoaders = when (projectType) {
            "mod", "modpack" -> setOf("fabric", "forge", "neoforge", "quilt")
            "shader" -> setOf("iris", "optifine")
            else -> emptySet()
        }
        val allowedSorts = setOf("relevance", "downloads", "updated", "newest", "follows")
        return filters.copy(
            gameVersion = filters.gameVersion.trim(),
            loader = filters.loader.trim().takeIf { it in allowedLoaders } ?: "",
            category = filters.category.trim(),
            sort = filters.sort.takeIf { it in allowedSorts } ?: "relevance",
        )
    }

    fun openModrinthProject(project: ModrinthProject) {
        val generation = ++modrinthDetailGeneration
        downloads.update {
            it.copy(
                detailProject = project,
                detailVersions = emptyList(),
                detailDescription = "",
                detailLoading = true,
                detailError = null,
            )
        }
        viewModelScope.launch {
            try {
                val versions = if (project.source == ProjectSource.CURSEFORGE) {
                    try {
                        curseForge.versions(project.id, "", LoaderKind.VANILLA)
                            .map { it.toModrinthVersion() }
                            .sortedByDescending { it.datePublished }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        throw IOException("CurseForge 版本列表加载失败，请检查网络后重试", error)
                    }
                } else {
                    api.getModrinthVersions(project.id)
                }
                if (generation != modrinthDetailGeneration) return@launch
                downloads.update {
                    it.copy(
                        detailVersions = versions,
                        detailLoading = false,
                        detailError = null,
                    )
                }
                if (project.source == ProjectSource.CURSEFORGE) {
                    val description = try {
                        curseForge.project(project.id).body
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        ""
                    }
                    if (generation != modrinthDetailGeneration) return@launch
                    if (description.isNotBlank()) {
                        downloads.update { it.copy(detailDescription = plainDescription(description)) }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != modrinthDetailGeneration) return@launch
                downloads.update {
                    it.copy(
                        detailLoading = false,
                        detailError = if (project.source == ProjectSource.CURSEFORGE) {
                            "CurseForge 版本列表加载失败，请检查网络后重试"
                        } else {
                            error.message ?: "加载版本列表失败"
                        },
                    )
                }
            }
        }
    }

    fun retryModrinthProject() {
        downloads.value.detailProject?.let(::openModrinthProject)
    }

    fun closeModrinthProject() {
        modrinthDetailGeneration++
        downloads.update {
            it.copy(
                detailProject = null,
                detailVersions = emptyList(),
                detailDescription = "",
                detailLoading = false,
                detailError = null,
            )
        }
    }

    fun downloadModrinthVersion(
        project: ModrinthProject,
        version: ModrinthVersion,
        targetInstance: GameInstance?,
    ) {
        val fileInfo = version.file
        if (fileInfo == null) {
            notifyUser("该版本没有可下载的文件")
            return
        }
        if (downloads.value.downloadingVersionId != null) {
            notifyUser("已有资源正在下载，请稍后再试")
            return
        }
        if (targetInstance != null &&
            !ModrinthInstallRules.canInstallVersion(project.projectType, targetInstance, version)
        ) {
            notifyUser("该版本不能安装到所选实例")
            return
        }
        val filename = sanitizeFilename(fileInfo.filename)
        downloads.update {
            it.copy(downloadingVersionId = version.id, downloadProgress = 0f)
        }
        viewModelScope.launch {
            var temp: File? = null
            try {
                val tempDir = File(app.cacheDir, "resource-downloads").also { it.mkdirs() }
                val tempFile = File(tempDir, "version-${version.source.id}-${version.id}-$filename.part")
                temp = tempFile
                val urls = if (version.source == ProjectSource.CURSEFORGE) {
                    curseForgeDownloadUrls(project.id, version, fileInfo)
                } else {
                    listOf(fileInfo.url)
                }
                if (urls.isEmpty()) throw IOException("该文件没有可用的下载地址")
                var lastError: Exception? = null
                var done = false
                for (url in urls) {
                    tempFile.delete()
                    var lastPercent = -1
                    try {
                        api.downloadFile(url, tempFile) { downloaded, total ->
                            val percent = if (total != null && total > 0) {
                                ((downloaded * 100) / total).toInt()
                            } else {
                                -1
                            }
                            if (percent != lastPercent) {
                                lastPercent = percent
                                downloads.update {
                                    it.copy(
                                        downloadProgress = if (total != null && total > 0) {
                                            (downloaded.toFloat() / total).coerceIn(0f, 1f)
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                        if (version.source == ProjectSource.CURSEFORGE &&
                            !fileInfo.sha1.isNullOrBlank() &&
                            !sha1Of(tempFile).equals(fileInfo.sha1, ignoreCase = true)
                        ) {
                            throw IOException("文件校验失败")
                        }
                        done = true
                        break
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        lastError = error
                    }
                }
                if (!done) throw lastError ?: IOException("下载失败，请稍后重试")
                if (targetInstance == null) {
                    publishDownload(tempFile, filename)
                } else {
                    val installDir = InstancePaths.installDirectory(
                        app,
                        targetInstance,
                        project.projectType,
                        isVersionIsolated(targetInstance),
                    ) ?: throw IllegalStateException("该资源类型不支持安装到实例")
                    installDir.mkdirs()
                    tempFile.copyTo(File(installDir, filename), overwrite = true)
                }
                if (targetInstance == null) {
                    notifyUser("已下载到系统下载目录：HCL/$filename")
                } else {
                    notifyUser("已安装到 ${targetInstance.name}：$filename")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                notifyUser(error.message ?: "无法创建下载任务")
            } finally {
                temp?.delete()
                downloads.update {
                    if (it.downloadingVersionId == version.id) {
                        it.copy(downloadingVersionId = null, downloadProgress = null)
                    } else {
                        it
                    }
                }
            }
        }
    }

    /**
     * CurseForge hides direct links when an author blocks third-party downloads.
     * The file is then reached by id through the proxy's download-url answer and
     * the public ForgeCDN path, which is only trusted when a sha1 proves the bytes.
     */
    private suspend fun curseForgeDownloadUrls(
        projectId: String,
        version: ModrinthVersion,
        file: ModrinthFile,
    ): List<String> {
        val urls = LinkedHashMap<String, String>()
        if (file.url.isNotBlank()) urls[file.url] = file.url
        if (!file.sha1.isNullOrBlank()) {
            val fileId = version.id.toLongOrNull() ?: 0L
            ForgeCdn.urls(fileId, file.filename).forEach { urls[it] = it }
        }
        if (file.url.isBlank()) {
            val direct = try {
                curseForge.downloadUrl(projectId, version.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (!direct.isNullOrBlank() && direct != "null") urls[direct] = direct
        }
        urls.values.toList().forEach { url ->
            val mirrored = mirrorUrl(url)
            if (mirrored != url) urls[mirrored] = mirrored
        }
        return urls.values.toList()
    }

    private fun mirrorUrl(url: String): String =
        if (url.startsWith("$MILLIDA_API/launcher/dl")) {
            url
        } else {
            "$MILLIDA_API/launcher/dl?url=" + URLEncoder.encode(url, "UTF-8")
        }

    fun downloadModpackVersion(project: ModrinthProject, version: ModrinthVersion) {
        val fileInfo = version.file
        if (fileInfo == null) {
            notifyUser("该版本没有可下载的整合包文件")
            return
        }
        if (modpackImport.value != null || modpackPrompt.value != null || pendingModpack != null) {
            notifyUser("已有整合包正在处理，请稍候")
            return
        }
        if (downloads.value.downloadingVersionId != null) {
            notifyUser("已有资源正在下载，请稍后再试")
            return
        }
        val displayName = fileInfo.filename.ifBlank {
            "${project.title}-${version.versionNumber}.mrpack"
        }.removeSuffix(".part")
        pendingModpack = PendingModpack.Download(displayName, displayName, project, version, fileInfo)
        modpackPromptGeneration += 1
        modpackPrompt.value = ModpackPromptState(
            id = modpackPromptGeneration,
            title = "下载整合包",
            fileName = displayName,
            defaultName = project.title.trim().take(80).ifBlank { nameHint(displayName) },
            formatLabel = "Modrinth 整合包",
            isGeneric = false,
        )
    }

    private fun publishDownload(temp: File, filename: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = app.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeTypeFor(filename))
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/HCL")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            var uri: android.net.Uri? = null
            try {
                uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("无法在系统下载目录创建文件")
                resolver.openOutputStream(uri)?.use { output ->
                    temp.inputStream().use { input -> input.copyTo(output) }
                } ?: throw IOException("无法写入系统下载目录")
                val completed = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, completed, null, null)
                return
            } catch (error: Exception) {
                uri?.let { runCatching { resolver.delete(it, null, null) } }
                throw error
            }
        }
        if (Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) {
            throw IllegalStateException("外部存储不可用，无法保存下载文件")
        }
        val base = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(app.filesDir, "downloads")
        val directory = File(base, "HCL").also { it.mkdirs() }
        temp.copyTo(File(directory, filename), overwrite = true)
    }

    private fun mimeTypeFor(filename: String): String {
        return when (filename.substringAfterLast('.', "").lowercase()) {
            "jar" -> "application/java-archive"
            "zip", "mrpack" -> "application/zip"
            else -> "application/octet-stream"
        }
    }

    private fun sanitizeFilename(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.replace(Regex("[^A-Za-z0-9._()\\- ]"), "_").trim().trim('.')
        val fallback = if (cleaned.isNotEmpty()) cleaned else "download.bin"
        if (fallback.length <= 120) return fallback
        val dot = fallback.lastIndexOf('.')
        return if (dot > 0 && fallback.length - dot <= 12) {
            fallback.substring(0, 120 - (fallback.length - dot)) + fallback.substring(dot)
        } else {
            fallback.take(120)
        }
    }

    /* ---------- updates ---------- */

    fun checkForUpdate(manual: Boolean) {
        if (update.value.checking) return
        val serverUrl = settings.value.serverUrl.takeIf { it.isNotBlank() } ?: return
        val generation = serverGeneration
        update.value = update.value.copy(checking = true, error = null)
        viewModelScope.launch {
            try {
                val latest = api.getAndroidRelease(serverUrl)
                if (generation != serverGeneration) return@launch
                val available = latest != null && latest.versionCode > BuildConfig.VERSION_CODE
                update.value = update.value.copy(
                    checking = false,
                    latest = if (available) latest else null,
                    available = available,
                    dialogVisible = available,
                    error = null,
                )
                if (!available && manual) notifyUser("当前已是最新版本")
                if (
                    available &&
                    settings.value.autoDownloadUpdates &&
                    update.value.downloadedFile == null &&
                    !update.value.downloading
                ) {
                    downloadUpdate()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != serverGeneration) return@launch
                val message = error.message ?: "检查更新失败"
                update.value = update.value.copy(checking = false, error = message)
                if (manual) notifyUser(message)
            }
        }
    }

    fun onOpenUpdateIntent() {
        viewModelScope.launch {
            settings.filter { it.loaded && it.serverUrl.isNotBlank() }.first()
            checkForUpdate(manual = false)
        }
    }

    fun dismissUpdateDialog() {
        update.value = update.value.copy(dialogVisible = false)
    }

    fun dismissUpdateSuccess() {
        updateSuccessVisible.value = false
    }

    fun showUpdateDialog() {
        if (update.value.latest != null) {
            update.value = update.value.copy(dialogVisible = true)
        }
    }

    fun downloadUpdate() {
        val release = update.value.latest ?: return
        if (release.versionCode <= BuildConfig.VERSION_CODE) return
        if (update.value.downloading) return
        val baseUrl = settings.value.serverUrl
        val fallbackUrl = api.resolveUrl(baseUrl, release.apkUrl)
        val githubUrl = release.githubApkUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { api.resolveUrl(baseUrl, it) }
        val updateUrls = listOfNotNull(githubUrl, fallbackUrl).distinct()
        if (updateUrls.isEmpty()) {
            update.value = update.value.copy(error = "更新地址无效")
            return
        }
        val generation = serverGeneration
        update.value = update.value.copy(
            downloading = true,
            progress = 0f,
            error = null,
            downloadedFile = null,
        )
        viewModelScope.launch {
            val directory = File(app.filesDir, "updates").also { it.mkdirs() }
            val file = File(directory, "hcl-${release.versionCode}.apk")
            val expectedHash = release.sha256
            if (file.isFile && (expectedHash == null || sha256Of(file).equals(expectedHash, true))) {
                if (generation == serverGeneration) {
                    update.value = update.value.copy(
                        downloading = false,
                        progress = 1f,
                        downloadedFile = file.absolutePath,
                    )
                }
                return@launch
            }
            try {
                updateUrls.forEachIndexed { index, url ->
                    if (generation != serverGeneration) {
                        file.delete()
                        return@launch
                    }
                    file.delete()
                    update.value = update.value.copy(progress = 0f, error = null)
                    var lastPercent = -1
                    try {
                        api.downloadApk(url, file) { downloaded, total ->
                            val percent = if (total != null && total > 0) {
                                ((downloaded * 100) / total).toInt()
                            } else {
                                -1
                            }
                            if (percent != lastPercent) {
                                lastPercent = percent
                                val fraction = if (total != null && total > 0) {
                                    (downloaded.toFloat() / total).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                viewModelScope.launch {
                                    if (generation == serverGeneration && update.value.downloading) {
                                        update.value = update.value.copy(progress = fraction)
                                    }
                                }
                            }
                        }
                    } catch (error: CancellationException) {
                        file.delete()
                        throw error
                    } catch (error: Exception) {
                        file.delete()
                        if (index == updateUrls.lastIndex) throw error
                        // GitHub timed out or failed: continue with the update server.
                        return@forEachIndexed
                    }
                    if (generation != serverGeneration) {
                        file.delete()
                        return@launch
                    }
                    if (expectedHash != null) {
                        val actual = sha256Of(file)
                        if (!actual.equals(expectedHash, ignoreCase = true)) {
                            file.delete()
                            if (index == updateUrls.lastIndex) {
                                throw IllegalStateException("安装包校验失败，请稍后重试")
                            }
                            // A broken primary download falls back to the next source too.
                            return@forEachIndexed
                        }
                    }
                    update.value = update.value.copy(
                        downloading = false,
                        progress = 1f,
                        downloadedFile = file.absolutePath,
                        error = null,
                    )
                    return@launch
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation == serverGeneration) {
                    update.value = update.value.copy(
                        downloading = false,
                        progress = 0f,
                        error = error.message ?: "下载更新失败",
                    )
                }
            }
        }
    }

    fun installDownloadedUpdate() {
        val path = update.value.downloadedFile ?: return
        val file = File(path)
        if (!file.isFile) {
            update.value = update.value.copy(error = "安装包不存在，请重新下载")
            return
        }
        when (ApkInstaller.install(app, file)) {
            InstallOutcome.STARTED -> Unit
            InstallOutcome.NEED_PERMISSION -> notifyUser("请允许 HCL 安装未知应用，返回后再次点击安装")
            InstallOutcome.FAILED -> update.value = update.value.copy(error = "无法启动安装程序")
        }
    }

    fun notifyUser(message: String) {
        events.tryEmit(message)
    }
}
