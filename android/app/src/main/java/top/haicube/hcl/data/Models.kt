package top.haicube.hcl.data

data class AndroidRelease(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String?,
    val size: Long?,
    val title: String,
    val notes: List<String>,
    val publishedAt: Long?,
    val minVersionCode: Int?,
    val githubApkUrl: String? = null,
)

enum class AccountKind(
    val storageValue: String,
    val label: String,
) {
    OFFLINE("offline", "离线账号"),
    MICROSOFT("microsoft", "微软账号"),
    ;

    companion object {
        /**
         * Reads a stored kind. A missing kind is treated as offline (legacy data); unknown
         * values return null so malformed or future-format entries are skipped on load.
         */
        fun fromStorage(raw: String?): AccountKind? {
            val value = raw?.trim().orEmpty()
            if (value.isEmpty()) return OFFLINE
            return entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) }
        }
    }
}

data class GameAccount(
    val id: String,
    val name: String,
    val uuid: String,
    val kind: AccountKind = AccountKind.OFFLINE,
    /** Xbox user id for a Microsoft account; empty for offline accounts. */
    val xuid: String = "",
    /**
     * File name inside the app's private `account-skins` directory (never a raw content URI),
     * or null when the account uses its default Steve/Alex face.
     */
    val skinFile: String? = null,
    val skinVariant: SkinVariant = SkinVariant.STEVE,
    /**
     * A Microsoft account follows Microsoft's current Minecraft skin until the
     * user deliberately picks a local skin or a default face.
     */
    val autoSkin: Boolean = false,
) {
    val typeLabel: String get() = kind.label
    val initial: String get() = name.trim().take(1).uppercase().ifEmpty { "?" }
    val hasCustomSkin: Boolean get() = !skinFile.isNullOrBlank()
}

enum class SkinVariant(
    val storageValue: String,
    val label: String,
) {
    STEVE("steve", "史蒂夫"),
    ALEX("alex", "艾利克斯"),
    ;

    companion object {
        /**
         * A missing value predates skin support and therefore means Steve. Unknown values
         * return null; callers keep the account and fall back to [STEVE].
         */
        fun fromStorage(raw: String?): SkinVariant? {
            val value = raw?.trim().orEmpty()
            if (value.isEmpty()) return STEVE
            return entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) }
        }
    }
}

data class GameInstance(
    val id: String,
    val name: String,
    val minecraftVersion: String,
    val versionType: String = "release",
    val loader: String = "Vanilla",
    val loaderVersion: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val launchCount: Int = 0,
    val gameInstalled: Boolean = false,
    /** Per-instance override; null inherits AppSettings.versionIsolationDefault. */
    val isolated: Boolean? = null,
    /** Favorite instances are shown first on the home page. */
    val favorite: Boolean = false,
)

data class MinecraftVersion(
    val id: String,
    val type: String,
    val releaseTime: String,
    val url: String,
    val latest: Boolean = false,
)

enum class ProjectSource(val id: String, val label: String) {
    MODRINTH("modrinth", "Modrinth"),
    CURSEFORGE("curseforge", "CurseForge"),
}

data class ModrinthProject(
    val id: String,
    val slug: String,
    val title: String,
    val description: String,
    val projectType: String,
    val author: String,
    val downloads: Long,
    val iconUrl: String?,
    val source: ProjectSource = ProjectSource.MODRINTH,
)

data class ModrinthFile(
    val filename: String,
    val url: String,
    val size: Long,
    val sha1: String? = null,
)

data class ModrinthVersion(
    val id: String,
    val projectId: String,
    val name: String,
    val versionNumber: String,
    val versionType: String,
    val gameVersions: List<String>,
    val loaders: List<String>,
    val datePublished: String,
    val downloads: Long,
    val file: ModrinthFile?,
    val source: ProjectSource = ProjectSource.MODRINTH,
)

data class ModrinthSearchFilters(
    val gameVersion: String = "",
    val loader: String = "",
    val category: String = "",
    val sort: String = "relevance",
)

data class LoaderVersion(
    val loader: String,
    val gameVersion: String,
    val version: String,
    val stable: Boolean = true,
)

data class ServerAddress(
    val label: String,
    val address: String,
    val primary: Boolean = false,
    val probe: Boolean = true,
)

data class ServerPlayers(
    val online: Int = 0,
    val max: Int = 0,
    val list: List<String> = emptyList(),
)

data class ServerVersion(
    val name: String = "",
    val protocol: Int? = null,
)

data class ServerInfo(
    val id: String,
    val name: String,
    val type: String = "",
    val description: String = "",
    val versionHint: String = "",
    val tags: List<String> = emptyList(),
    val addresses: List<ServerAddress> = emptyList(),
    val mapUrl: String? = null,
    val online: Boolean = false,
    val players: ServerPlayers = ServerPlayers(),
    val version: ServerVersion = ServerVersion(),
    val motd: String = "",
    val icon: String? = null,
    val latencyMs: Int? = null,
    val provider: String? = null,
    val probedAddress: String? = null,
    val error: String? = null,
)

data class StatusSnapshot(
    val updatedAt: Long,
    val serverCount: Int,
    val onlineCount: Int,
    val totalPlayers: Int,
    val servers: List<ServerInfo>,
)
