package top.haicube.hcl.desktop.data

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Portable launcher configuration lives in `.hcl` beside the visible EXE.
 * Account records, DPAPI tokens, skin/cape caches and runtime caches remain in
 * the user-profile root. Imported versions keep their existing Minecraft
 * installation; HCL-created instances install into the configured installation
 * root and use per-instance data folders there.
 */
class DesktopStore(
    rootOverride: File? = null,
    configOverride: File? = null,
) {
    /** User-profile root for accounts, credentials, skins, runtimes and caches. */
    val root: File = rootOverride ?: defaultRoot()
    /** Portable configuration directory: `<launcher dir>/.hcl`. */
    val configDir: File = configOverride ?: LauncherPaths.configDirectory()
    private val userData = File(root, "desktop")
    val instanceRoot: File = File(root, "instances")
    val skinsDir: File = File(userData, "skins")
    val capesDir: File = File(userData, "capes")
    val javaDir: File = File(userData, "java")
    val cacheDir: File = File(userData, "cache")
    val logsDir: File = File(userData, "logs")
    val vaultDir: File = File(userData, "secrets")
    private val settingsFile = File(configDir, "settings.json")
    private val accountsFile = File(userData, "accounts.json")
    private val instancesFile = File(configDir, "instances.json")
    private val windowFile = File(configDir, "window.json")
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    init {
        listOf(root, userData, configDir, instanceRoot, skinsDir, capesDir, javaDir, cacheDir, logsDir, vaultDir)
            .forEach { it.mkdirs() }
        migrateLegacyConfig()
    }

    /**
     * Moves the 2.5.1 and older configuration out of
     * `%APPDATA%/HCL/desktop` into the launcher-side `.hcl` directory.
     * Account records and secrets are deliberately left in the user profile.
     */
    private fun migrateLegacyConfig() {
        listOf("settings.json", "instances.json", "window.json").forEach { name ->
            val source = File(userData, name)
            val target = File(configDir, name)
            if (!source.isFile || target.exists()) return@forEach
            runCatching {
                try {
                    Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } catch (_: Exception) {
                    Files.copy(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    Files.deleteIfExists(source.toPath())
                }
            }
        }
    }

    /** True once settings exist, including a freshly migrated legacy file. */
    fun hasSettings(): Boolean = settingsFile.isFile

    fun loadSettings(): DesktopSettings = read(settingsFile, DesktopSettings()) { text ->
        json.decodeFromString(DesktopSettings.serializer(), text)
    }

    fun saveSettings(settings: DesktopSettings) {
        write(settingsFile, json.encodeToString(DesktopSettings.serializer(), settings))
    }

    fun loadAccounts(): List<DesktopAccount> = read(accountsFile, emptyList()) { text ->
        json.decodeFromString(ListSerializer(DesktopAccount.serializer()), text)
    }

    fun saveAccounts(accounts: List<DesktopAccount>) {
        write(accountsFile, json.encodeToString(ListSerializer(DesktopAccount.serializer()), accounts))
    }

    fun loadInstances(): List<DesktopInstance> = read(instancesFile, emptyList()) { text ->
        json.decodeFromString(ListSerializer(DesktopInstance.serializer()), text)
    }

    fun saveInstances(instances: List<DesktopInstance>) {
        write(instancesFile, json.encodeToString(ListSerializer(DesktopInstance.serializer()), instances))
    }

    fun loadWindowPosition(): DesktopWindowPosition? {
        if (!windowFile.isFile) return null
        return runCatching {
            json.decodeFromString(DesktopWindowPosition.serializer(), windowFile.readText(StandardCharsets.UTF_8))
        }.getOrNull()?.takeIf { it.x.isFinite() && it.y.isFinite() }
    }

    fun saveWindowPosition(x: Float, y: Float) {
        if (!x.isFinite() || !y.isFinite()) return
        write(windowFile, json.encodeToString(DesktopWindowPosition.serializer(), DesktopWindowPosition(x, y)))
    }

    /** Version-file root: the existing .minecraft for imported versions, otherwise the instance's own folder. */
    fun instanceDir(instance: DesktopInstance): File =
        instance.gameDir.takeIf { it.isNotBlank() }?.let(::File) ?: File(instanceRoot, instance.id)

    /**
     * Isolated game directory. Imported versions run in the original
     * `versions/<version>` folder; HCL-created instances use their own folder
     * under the configured installation root's `versions/` directory.
     */
    fun isolatedDataDir(instance: DesktopInstance): File {
        val root = instance.gameDir.takeIf { it.isNotBlank() }
        if (root != null) {
            val folder = instance.dataFolder.takeIf { it.isNotBlank() }
                ?: instance.launchVersionId.takeIf { it.isNotBlank() }
            if (folder != null) return File(File(root, "versions"), folder)
        }
        return File(instanceRoot, instance.id)
    }

    /** The fixed `.minecraft` beside the visible launcher EXE. */
    fun installationRoot(): File = LauncherPaths.minecraftDirectory()

    /**
     * Game-data directory used when version isolation is off. Unisolated
     * versions share saves, mods, configs and options in the EXE-side `.minecraft`.
     */
    fun sharedGameDir(): File = installationRoot()

    /** Effective game-data directory for [instance], respecting its isolation override. */
    fun gameDataDir(instance: DesktopInstance, settings: DesktopSettings): File =
        if (instance.effectiveIsolation(settings)) isolatedDataDir(instance) else sharedGameDir()

    fun ensureGameDataDir(instance: DesktopInstance, settings: DesktopSettings): File {
        val directory = gameDataDir(instance, settings)
        directory.mkdirs()
        listOf("mods", "resourcepacks", "shaderpacks", "saves", "config").forEach { name ->
            File(directory, name).mkdirs()
        }
        return directory
    }

    fun skinFile(accountId: String): File =
        File(skinsDir, sha256(accountId).take(16) + ".png")

    fun removeSkin(accountId: String) {
        runCatching { skinFile(accountId).delete() }
    }

    /** Cached official cape texture, keyed by account and Mojang cape UUID. */
    fun capeFile(accountId: String, capeId: String): File =
        File(File(capesDir, sha256(accountId).take(16)), sha256(capeId).take(32) + ".png")

    fun removeCapes(accountId: String) {
        runCatching { File(capesDir, sha256(accountId).take(16)).deleteRecursively() }
    }

    private fun defaultRoot(): File {
        val override = System.getenv("HCL_DESKTOP_HOME")?.trim().orEmpty()
        if (override.isNotEmpty()) return File(override)
        val appData = System.getenv("APPDATA")?.trim().orEmpty()
        if (appData.isNotEmpty()) return File(appData, "HCL")
        return File(System.getProperty("user.home"), ".hcl")
    }

    private fun <T> read(file: File, fallback: T, decode: (String) -> T): T {
        if (!file.isFile) return fallback
        return try {
            decode(file.readText(StandardCharsets.UTF_8))
        } catch (_: Exception) {
            val broken = File(file.parentFile, file.name + ".broken")
            runCatching {
                Files.move(file.toPath(), broken.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            fallback
        }
    }

    private fun write(file: File, text: String) {
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, file.name + ".part")
        temporary.writeText(text, StandardCharsets.UTF_8)
        try {
            Files.move(
                temporary.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Exception) {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
}
