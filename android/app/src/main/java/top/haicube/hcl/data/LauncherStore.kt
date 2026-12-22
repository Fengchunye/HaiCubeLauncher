package top.haicube.hcl.data

import android.content.Context
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class AccountStoreState(
    val accounts: List<GameAccount>,
    val activeAccountId: String?,
)

class LauncherStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Loads the persisted account list and active account id, migrating the legacy single
     * `account_name` / `account_uuid` pair on first run and clamping an invalid active id to
     * the first account. Never creates Microsoft accounts: those can only come from a real
     * login flow once it exists.
     */
    fun loadAccountState(): AccountStoreState {
        val raw = prefs.getString(KEY_ACCOUNTS, null)
        if (raw != null) {
            val parsed = parseAccounts(raw)
            if (parsed != null) {
                val storedActive = prefs.getString(KEY_ACTIVE_ACCOUNT_ID, null)
                val active = storedActive?.takeIf { id -> parsed.any { it.id == id } }
                    ?: parsed.firstOrNull()?.id
                val canonical = encodeAccounts(parsed).toString()
                val editor = prefs.edit()
                var dirty = false
                if (canonical != raw) {
                    editor.putString(KEY_ACCOUNTS, canonical)
                    dirty = true
                }
                if (storedActive != active) {
                    if (active == null) editor.remove(KEY_ACTIVE_ACCOUNT_ID)
                    else editor.putString(KEY_ACTIVE_ACCOUNT_ID, active)
                    dirty = true
                }
                if (prefs.contains(KEY_ACCOUNT_NAME) || prefs.contains(KEY_ACCOUNT_UUID)) {
                    editor.remove(KEY_ACCOUNT_NAME).remove(KEY_ACCOUNT_UUID)
                    dirty = true
                }
                if (dirty) editor.apply()
                return AccountStoreState(parsed, active)
            }
            // Corrupted account JSON: recover from the legacy single account when it is still
            // present. Otherwise report an empty list without overwriting the stored JSON.
            if (prefs.getString(KEY_ACCOUNT_NAME, "").orEmpty().isNotBlank()) {
                return migrateLegacyAccount()
            }
            return AccountStoreState(emptyList(), null)
        }
        return migrateLegacyAccount()
    }

    fun saveAccountState(accounts: List<GameAccount>, activeAccountId: String?) {
        val resolvedActive = activeAccountId?.takeIf { id -> accounts.any { it.id == id } }
            ?: accounts.firstOrNull()?.id
        prefs.edit()
            .putString(KEY_ACCOUNTS, encodeAccounts(accounts).toString())
            .apply {
                if (resolvedActive == null) remove(KEY_ACTIVE_ACCOUNT_ID)
                else putString(KEY_ACTIVE_ACCOUNT_ID, resolvedActive)
            }
            .remove(KEY_ACCOUNT_NAME)
            .remove(KEY_ACCOUNT_UUID)
            .apply()
    }

    private fun migrateLegacyAccount(): AccountStoreState {
        val legacyName = prefs.getString(KEY_ACCOUNT_NAME, "").orEmpty()
        val name = normalizeOfflineName(legacyName)
        val snapshot = if (legacyName.isNotBlank() && name.isNotEmpty()) {
            val account = GameAccount(
                id = accountIdFor(AccountKind.OFFLINE, name),
                name = name,
                uuid = offlineUuid(name),
                kind = AccountKind.OFFLINE,
            )
            AccountStoreState(listOf(account), account.id)
        } else {
            AccountStoreState(emptyList(), null)
        }
        prefs.edit()
            .putString(KEY_ACCOUNTS, encodeAccounts(snapshot.accounts).toString())
            .apply {
                if (snapshot.activeAccountId == null) remove(KEY_ACTIVE_ACCOUNT_ID)
                else putString(KEY_ACTIVE_ACCOUNT_ID, snapshot.activeAccountId)
            }
            .remove(KEY_ACCOUNT_NAME)
            .remove(KEY_ACCOUNT_UUID)
            .apply()
        return snapshot
    }

    private fun parseAccounts(raw: String): List<GameAccount>? {
        return runCatching {
            val array = JSONArray(raw)
            val result = ArrayList<GameAccount>(array.length())
            val seenIds = HashSet<String>()
            val seenNames = HashSet<String>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val storedName = item.optString("name").trim()
                if (storedName.isEmpty()) continue
                val kind = AccountKind.fromStorage(item.optString("kind")) ?: continue
                val name: String
                val uuid: String
                when (kind) {
                    AccountKind.OFFLINE -> {
                        name = normalizeOfflineName(storedName)
                        if (name.isEmpty()) continue
                        // Offline UUIDs are always derived from the player name so launch
                        // (which derives the same UUID from the nickname) stays consistent.
                        uuid = offlineUuid(name)
                    }
                    AccountKind.MICROSOFT -> {
                        name = storedName
                        uuid = item.optString("uuid").trim()
                        if (uuid.isEmpty()) continue
                    }
                }
                if (!seenNames.add("${kind.storageValue}:${name.lowercase()}")) continue
                var id = item.optString("id").trim()
                if (id.isEmpty()) id = accountIdFor(kind, name)
                if (!seenIds.add(id)) continue
                // Skin fields were added after the initial multi-account JSON format. Missing
                // fields default to "no custom skin" + Steve, so old records load unchanged.
                val skinFile = item.optString("skinFile")
                    .trim()
                    .takeIf { AccountSkins.isSafeSkinFileName(it) }
                val skinVariant = SkinVariant.fromStorage(item.optString("skinVariant"))
                    ?: SkinVariant.STEVE
                // Existing Microsoft records predate the automatic profile skin:
                // an empty avatar may be filled in, while an imported one is the
                // user's choice and must not be overwritten.
                val autoSkin = if (item.has("autoSkin")) {
                    item.optBoolean("autoSkin", false)
                } else {
                    kind == AccountKind.MICROSOFT && skinFile == null
                }
                result.add(
                    GameAccount(
                        id = id,
                        name = name,
                        uuid = uuid,
                        kind = kind,
                        xuid = item.optString("xuid").trim(),
                        skinFile = skinFile,
                        skinVariant = skinVariant,
                        autoSkin = autoSkin,
                    ),
                )
            }
            result
        }.getOrNull()
    }

    fun loadInstances(): List<GameInstance> {
        val raw = prefs.getString(KEY_INSTANCES, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val result = ArrayList<GameInstance>(array.length())
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                val name = item.optString("name")
                val version = item.optString("minecraftVersion")
                if (id.isBlank() || name.isBlank() || version.isBlank()) continue
                result.add(
                    GameInstance(
                        id = id,
                        name = name,
                        minecraftVersion = version,
                        versionType = item.optString("versionType", "release").ifBlank { "release" },
                        loader = item.optString("loader", "Vanilla").ifBlank { "Vanilla" },
                            loaderVersion = item.optString("loaderVersion", ""),
                            createdAt = item.optLong("createdAt", System.currentTimeMillis()),
                            launchCount = item.optInt("launchCount", 0),
                            gameInstalled = item.optBoolean("gameInstalled", false),
                        isolated = if (item.has("isolated") && !item.isNull("isolated")) {
                            item.optBoolean("isolated")
                        } else {
                            null
                        },
                        favorite = item.optBoolean("favorite", false),
                    ),
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    fun saveInstances(instances: List<GameInstance>) {
        val array = JSONArray()
        instances.forEach { instance ->
            val entry = JSONObject()
                    .put("id", instance.id)
                    .put("name", instance.name)
                    .put("minecraftVersion", instance.minecraftVersion)
                    .put("versionType", instance.versionType)
                    .put("loader", instance.loader)
                        .put("loaderVersion", instance.loaderVersion)
                        .put("createdAt", instance.createdAt)
                        .put("launchCount", instance.launchCount)
                        .put("gameInstalled", instance.gameInstalled)
                        .put("favorite", instance.favorite)
            if (instance.isolated != null) entry.put("isolated", instance.isolated)
            array.put(entry)
        }
        prefs.edit().putString(KEY_INSTANCES, array.toString()).apply()
    }

    fun loadSelectedInstanceId(): String? {
        return prefs.getString(KEY_SELECTED_INSTANCE, null)?.takeIf { it.isNotBlank() }
    }

    fun saveSelectedInstanceId(id: String?) {
        prefs.edit().apply {
            if (id == null) remove(KEY_SELECTED_INSTANCE) else putString(KEY_SELECTED_INSTANCE, id)
        }.apply()
    }

    companion object {
        private const val PREFS_NAME = "hcl_launcher"
        private const val KEY_ACCOUNTS = "accounts"
        private const val KEY_ACTIVE_ACCOUNT_ID = "active_account_id"
        private const val KEY_ACCOUNT_NAME = "account_name"
        private const val KEY_ACCOUNT_UUID = "account_uuid"
        private const val KEY_INSTANCES = "instances"
        private const val KEY_SELECTED_INSTANCE = "selected_instance"

        private val ILLEGAL_NAME_CHARS = Regex("[\\u0000-\\u001f\\u007f<>/\\\\:]")

        fun normalizeOfflineName(raw: String): String {
            return raw.replace(ILLEGAL_NAME_CHARS, "").trim().take(16)
        }

        fun isValidOfflineName(raw: String): Boolean {
            val normalized = normalizeOfflineName(raw)
            return normalized.isNotEmpty() && normalized.length <= 16
        }

        fun offlineUuid(name: String): String {
            return UUID.nameUUIDFromBytes("OfflinePlayer:$name".toByteArray(Charsets.UTF_8)).toString()
        }

        fun accountIdFor(kind: AccountKind, name: String): String {
            return UUID.nameUUIDFromBytes(
                "HclAccount:${kind.storageValue}:$name".toByteArray(Charsets.UTF_8),
            ).toString()
        }

        private fun encodeAccounts(accounts: List<GameAccount>): JSONArray {
            val array = JSONArray()
            accounts.forEach { account ->
                array.put(
                    JSONObject()
                        .put("id", account.id)
                        .put("name", account.name)
                        .put("uuid", account.uuid)
                        .put("kind", account.kind.storageValue)
                        .put("xuid", account.xuid)
                        .put("autoSkin", account.autoSkin)
                        .apply {
                            account.skinFile
                                ?.takeIf { AccountSkins.isSafeSkinFileName(it) }
                                ?.let { put("skinFile", it) }
                            put("skinVariant", account.skinVariant.storageValue)
                        },
                )
            }
            return array
        }
    }
}
