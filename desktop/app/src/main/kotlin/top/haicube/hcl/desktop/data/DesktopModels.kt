package top.haicube.hcl.desktop.data

import kotlinx.serialization.Serializable

@Serializable
enum class DesktopAccountKind(val label: String) {
    OFFLINE("离线账号"),
    MICROSOFT("微软账号"),
}

@Serializable
enum class SkinVariant(val label: String) {
    STEVE("史蒂夫"),
    ALEX("艾利克斯"),
}

@Serializable
enum class GameWindowMode(val label: String) {
    DEFAULT("保持游戏设置"),
    WINDOWED("窗口化"),
    MAXIMIZED("最大化"),
    FULLSCREEN("全屏"),
}

@Serializable
data class DesktopAccount(
    val id: String,
    val nick: String,
    val uuid: String,
    val kind: DesktopAccountKind,
    val xuid: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    val autoSkin: Boolean = false,
    val skinVariant: SkinVariant = SkinVariant.STEVE,
)

@Serializable
data class DesktopInstance(
    val id: String,
    val name: String,
    val minecraftVersion: String,
    val versionType: String = "release",
    val loader: String = "Vanilla",
    val loaderVersion: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val launchCount: Int = 0,
    val gameInstalled: Boolean = false,
    /** Installation root (usually `.minecraft`) for an imported or HCL-created instance. */
    val gameDir: String = "",
    /** Existing version profile id in [gameDir], when the instance launches a profile already on disk. */
    val launchVersionId: String = "",
    /**
     * Folder under `versions/` used as isolated game data for instances created
     * by HCL. Imported versions leave this empty and use their original profile folder.
     */
    val dataFolder: String = "",
    /** Per-version override; null inherits [DesktopSettings.versionIsolationDefault]. */
    val isolated: Boolean? = null,
    /** Per-version game-window override; null inherits [DesktopSettings.gameWindowMode]. */
    val windowMode: GameWindowMode? = null,
    /** Per-version Java override; blank inherits [DesktopSettings.javaPath]. */
    val javaPath: String = "",
    /** Favorite instances are shown first on the home page. */
    val favorite: Boolean = false,
)

@Serializable
data class DesktopWindowPosition(
    val x: Float,
    val y: Float,
)

@Serializable
data class DesktopSettings(
    val darkTheme: Boolean = false,
    val accentId: String = "sea",
    /** Play a short fade/slide when switching pages or grouped tabs. */
    val animationsEnabled: Boolean = true,
    val memoryMode: String = MEMORY_MODE_AUTO,
    val memoryMb: Int = 4096,
    val downloadSource: String = "official",
    val javaPath: String = "",
    val activeAccountId: String = "",
    val selectedInstanceId: String = "",
    val updateCheckInterval: String = UPDATE_CHECK_DEFAULT,
    val lastUpdateCheckAt: Long = 0L,
    /** Automatically download and prepare an available portable update. */
    val autoDownloadUpdates: Boolean = false,
    /** Last launcher version code that completed startup; used for update-success prompt. */
    val lastLaunchedVersionCode: Int = 0,
    /** Servers the player added to the status page. */
    val customServers: List<DesktopCustomServer> = emptyList(),
    /** Default for versions that do not override the isolation setting. */
    val versionIsolationDefault: Boolean = true,
    /** Default launch state for versions that do not override the window mode. */
    val gameWindowMode: GameWindowMode = GameWindowMode.DEFAULT,
    /** Optional custom brand shown in the F3 debug screen; blank uses the default. */
    val launchCustomInfo: String = "",
    /** JVM network preference for modded game sessions. */
    val ipPreference: String = IP_PREFERENCE_SYSTEM,
    /** Windows process priority applied to a newly launched game process. */
    val processPriority: String = PROCESS_PRIORITY_NORMAL,
    /** Version folders removed from the list that automatic discovery should skip. */
    val ignoredAutoImportVersions: List<String> = emptyList(),
    /** What the launcher does after a game process starts. */
    val launcherVisibility: String = LAUNCHER_VISIBILITY_KEEP,
    /** What the home-page trash button does when deleting an instance. */
    val instanceDeleteMode: String = INSTANCE_DELETE_LIST_ONLY,
)

@Serializable
data class DesktopCustomServer(
    val id: String,
    val address: String,
    val name: String = "",
    val note: String = "",
) {
    val displayName: String get() = name.ifBlank { address }
}

fun DesktopInstance.effectiveIsolation(settings: DesktopSettings): Boolean =
    isolated ?: settings.versionIsolationDefault

fun DesktopInstance.effectiveWindowMode(settings: DesktopSettings): GameWindowMode =
    windowMode ?: settings.gameWindowMode

/** Instance override first, then the global game-Java selection; blank means auto. */
fun DesktopInstance.effectiveJavaPath(settings: DesktopSettings): String =
    javaPath.trim().ifBlank { settings.javaPath.trim() }

const val MEMORY_MODE_AUTO = "auto"
const val MEMORY_MODE_MANUAL = "manual"
const val MEMORY_MIN_MB = 1024
const val MEMORY_MAX_MB = 16384

const val IP_PREFERENCE_SYSTEM = "system"
const val IP_PREFERENCE_IPV4 = "ipv4"
const val IP_PREFERENCE_IPV6 = "ipv6"

const val PROCESS_PRIORITY_BELOW_NORMAL = "below_normal"
const val PROCESS_PRIORITY_NORMAL = "normal"
const val PROCESS_PRIORITY_ABOVE_NORMAL = "above_normal"
const val PROCESS_PRIORITY_HIGH = "high"

const val LAUNCHER_VISIBILITY_KEEP = "keep"
const val LAUNCHER_VISIBILITY_MINIMIZE = "minimize"
const val LAUNCHER_VISIBILITY_EXIT = "exit"

const val INSTANCE_DELETE_LIST_ONLY = "list_only"
const val INSTANCE_DELETE_FOLDER = "delete_folder"

const val UPDATE_CHECK_LAUNCH = "launch"
const val UPDATE_CHECK_DAILY = "daily"
const val UPDATE_CHECK_WEEKLY = "weekly"
const val UPDATE_CHECK_MONTHLY = "monthly"
const val UPDATE_CHECK_DEFAULT = UPDATE_CHECK_DAILY

val UPDATE_CHECK_INTERVALS = listOf(
    UPDATE_CHECK_LAUNCH,
    UPDATE_CHECK_DAILY,
    UPDATE_CHECK_WEEKLY,
    UPDATE_CHECK_MONTHLY,
)

@Serializable
data class DesktopWindowsRelease(
    val available: Boolean = true,
    val versionCode: Int = 0,
    val versionName: String = "",
    val title: String = "",
    val exeUrl: String = "",
    val sha256: String? = null,
    val size: Long? = null,
    val publishedAt: String? = null,
    val minVersionCode: Int? = null,
    val notes: List<String> = emptyList(),
    val githubExeUrl: String? = null,
    val portableUrl: String? = null,
    val portableSha256: String? = null,
    val portableSize: Long? = null,
    val githubPortableUrl: String? = null,
)
