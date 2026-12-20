package top.haicube.hcl.desktop.game

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import top.haicube.hcl.desktop.data.LauncherPaths

data class MinecraftProfile(
    val versionId: String,
    val minecraftVersion: String,
    val versionType: String,
    val loader: String,
    val loaderVersion: String,
) {
    val loaderLabel: String
        get() = if (loaderVersion.isBlank()) loader else "$loader $loaderVersion"
}

data class MinecraftInstallation(
    val gameDir: File,
    val profiles: List<MinecraftProfile>,
)

/**
 * Finds launcher-created `.minecraft` installations and reads the profile JSON
 * files under `versions/`. The selected folder may be the game directory, the
 * folder containing `.minecraft`, or the `versions` folder itself. Only existing
 * version folders are returned; HCL uses their original game files directly.
 */
object MinecraftInstallationScanner {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun defaultMinecraftDir(): File? {
        return LauncherPaths.minecraftDirectory().takeIf { it.isDirectory }
    }

    fun detectDefault(): MinecraftInstallation? {
        val directory = defaultMinecraftDir() ?: return null
        return detect(directory)
    }

    /**
     * Accepts either a `.minecraft` folder or a folder containing `.minecraft`
     * directly below it.
     */
    fun detect(selection: File): MinecraftInstallation? {
        if (!selection.isDirectory) return null
        val gameDir = resolveGameDir(selection) ?: return null
        val canonical = runCatching { gameDir.canonicalFile }.getOrDefault(gameDir.absoluteFile)
        val profiles = scanProfiles(canonical)
        if (profiles.isEmpty()) return null
        return MinecraftInstallation(canonical, profiles)
    }

    private fun resolveGameDir(selection: File): File? {
        sequenceOf(selection, File(selection, ".minecraft"))
            .firstOrNull { File(it, "versions").isDirectory }
            ?.let { return it }
        // A versions folder itself can be chosen as the instance folder path.
        if (
            selection.name.equals("versions", ignoreCase = true) &&
            selection.listFiles().orEmpty().any { child ->
                child.isDirectory && File(child, "${child.name}.json").isFile
            }
        ) {
            return selection.parentFile
        }
        return null
    }

    private data class RawProfile(
        val folderId: String,
        val inheritsFrom: String?,
        val versionType: String,
        val libraries: List<String>,
        val mainClass: String,
    )

    private fun scanProfiles(gameDir: File): List<MinecraftProfile> {
        val versionsDir = File(gameDir, "versions")
        val raw = versionsDir.listFiles()
            .orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { directory -> readRawProfile(directory) }
            .associateBy { it.folderId }
        if (raw.isEmpty()) return emptyList()

        fun baseVersion(id: String): String {
            var current = id
            val seen = HashSet<String>()
            while (seen.add(current)) {
                val parent = raw[current]?.inheritsFrom ?: return current
                current = parent
            }
            return current
        }

        return raw.values
            .map { profile ->
                val base = baseVersion(profile.folderId)
                val (loader, loaderVersion) = detectLoader(profile, base)
                val type = raw[base]?.versionType ?: profile.versionType
                MinecraftProfile(
                    versionId = profile.folderId,
                    minecraftVersion = base,
                    versionType = type,
                    loader = loader,
                    loaderVersion = loaderVersion,
                )
            }
            .sortedBy { it.versionId.lowercase() }
    }

    private fun readRawProfile(directory: File): RawProfile? {
        val file = File(directory, "${directory.name}.json")
        if (!file.isFile) return null
        val root = runCatching {
            json.parseToJsonElement(file.readText()) as? JsonObject
        }.getOrNull() ?: return null
        val libraries = (root["libraries"] as? JsonArray)
            .orEmpty()
            .mapNotNull { element ->
                ((element as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull
            }
        return RawProfile(
            folderId = directory.name,
            inheritsFrom = root.string("inheritsFrom"),
            versionType = root.string("type") ?: "release",
            libraries = libraries,
            mainClass = root.string("mainClass").orEmpty(),
        )
    }

    private fun detectLoader(profile: RawProfile, baseVersion: String): Pair<String, String> {
        val libraries = profile.libraries
        val id = profile.folderId
        val mainClass = profile.mainClass

        val neoLibrary = libraries.firstOrNull {
            it.startsWith("net.neoforged:neoforge:") ||
                it.startsWith("net.neoforged:fmlloader:") ||
                it.startsWith("net.neoforged.fancymodloader:")
        }
        if (neoLibrary != null || id.contains("neoforge", ignoreCase = true)) {
            return "NeoForge" to (
                libraryVersion(neoLibrary, baseVersion)
                    ?: id.substringAfterLast("neoforge-").takeIf { it.isNotBlank() && it != id }
                ).orEmpty()
        }

        val forgeLibrary = libraries.firstOrNull {
            it.startsWith("net.minecraftforge:forge:") ||
                it.startsWith("net.minecraftforge:fmlloader:")
        }
        if (forgeLibrary != null || id.contains("forge", ignoreCase = true)) {
            return "Forge" to (
                libraryVersion(forgeLibrary, baseVersion)
                    ?: id.substringAfterLast("-forge-").takeIf { it.isNotBlank() && it != id }
                ).orEmpty()
        }

        val fabricLibrary = libraries.firstOrNull { it.startsWith("net.fabricmc:fabric-loader:") }
        if (
            fabricLibrary != null ||
            id.startsWith("fabric-loader-", ignoreCase = true) ||
            mainClass.contains("fabric", ignoreCase = true)
        ) {
            val fromId = id.removePrefix("fabric-loader-").removeSuffix("-$baseVersion")
            return "Fabric" to (libraryVersion(fabricLibrary, baseVersion) ?: fromId).orEmpty()
        }

        return if (profile.inheritsFrom == null) "Vanilla" to "" else "自定义" to ""
    }

    private fun libraryVersion(library: String?, baseVersion: String): String? {
        val version = library?.split(':')?.getOrNull(2)?.takeIf { it.isNotBlank() } ?: return null
        return if (
            baseVersion.isNotBlank() &&
            version.startsWith("$baseVersion-")
        ) {
            version.removePrefix("$baseVersion-")
        } else {
            version
        }
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content
}
