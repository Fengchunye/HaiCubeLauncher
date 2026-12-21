package top.haicube.hcl.desktop.data

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class DesktopInstanceContentKind(
    val label: String,
    val folder: String,
    val canImport: Boolean,
    val canToggle: Boolean,
    val acceptedExtensions: List<String>,
    /** Folders copied from Explorer (unzipped packs or world saves) can be pasted directly. */
    val canPasteDirectory: Boolean = false,
) {
    MOD("模组", "mods", canImport = true, canToggle = true, acceptedExtensions = listOf("jar", "zip")),
    SHADER(
        "光影",
        "shaderpacks",
        canImport = true,
        canToggle = true,
        acceptedExtensions = listOf("zip"),
        canPasteDirectory = true,
    ),
    RESOURCEPACK(
        "资源包",
        "resourcepacks",
        canImport = true,
        canToggle = true,
        acceptedExtensions = listOf("zip"),
        canPasteDirectory = true,
    ),
    SAVE(
        "存档",
        "saves",
        canImport = false,
        canToggle = false,
        acceptedExtensions = emptyList(),
        canPasteDirectory = true,
    ),
}

data class DesktopInstanceContentItem(
    val name: String,
    val enabled: Boolean,
    val isDirectory: Boolean,
    val size: Long,
    val modifiedAt: Long,
    /** Locally cached icon file (extracted from a mod jar, pack.png or save icon.png), or null. */
    val iconFile: File? = null,
) {
    val displayName: String
        get() = if (!enabled && name.endsWith(DesktopInstanceContentManager.DISABLED_SUFFIX)) {
            name.removeSuffix(DesktopInstanceContentManager.DISABLED_SUFFIX)
        } else {
            name
        }
}

data class DesktopInstanceContentPasteResult(
    val added: List<String> = emptyList(),
    val replaced: List<String> = emptyList(),
    val skipped: List<String> = emptyList(),
    val unsupported: List<String> = emptyList(),
    val failed: List<String> = emptyList(),
)

object DesktopInstanceContentManager {
    const val DISABLED_SUFFIX = ".disabled"

    private const val ICON_CACHE_FOLDER = "instance-content-icons"
    private const val ICON_TARGET_SIZE = 128
    private const val MAX_ICON_SIDE_PX = 4096
    private const val MAX_ICON_BYTES = 2 * 1024 * 1024
    private const val MAX_METADATA_BYTES = 1024 * 1024
    private const val MAX_MOD_IDS = 8
    private const val PREFERRED_ICON_SIZE = 128
    private val ARCHIVE_EXTENSIONS = setOf("jar", "zip")
    private val FORGE_TOML_ENTRIES = listOf("META-INF/mods.toml", "META-INF/neoforge.mods.toml")
    private val COMMON_MOD_ICON_ENTRIES = listOf("pack.png", "icon.png", "logo.png")
    private val MOD_ID_PATTERN = Regex("[A-Za-z0-9_.-]{1,64}")
    private val TOML_MOD_ID = Regex("""(?m)^\s*modId\s*=\s*["']([^"']+)["']""")
    private val TOML_LOGO_FILE = Regex("""(?m)^\s*logoFile\s*=\s*["']([^"']*)["']""")
    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
    }

    fun list(
        instanceDir: File,
        kind: DesktopInstanceContentKind,
        cacheDir: File,
    ): List<DesktopInstanceContentItem> {
        val directory = directory(instanceDir, kind)
        return directory.listFiles().orEmpty().asSequence()
            .filterNot { it.name.startsWith(".") }
            .filter { file ->
                when (kind) {
                    DesktopInstanceContentKind.MOD -> file.isFile
                    DesktopInstanceContentKind.SAVE -> file.isDirectory
                    DesktopInstanceContentKind.SHADER,
                    DesktopInstanceContentKind.RESOURCEPACK -> true
                }
            }
            .map { file ->
                val logicalName = file.name.removeSuffix(DISABLED_SUFFIX)
                DesktopInstanceContentItem(
                    name = file.name,
                    enabled = !file.name.endsWith(DISABLED_SUFFIX),
                    isDirectory = file.isDirectory,
                    size = if (file.isFile) file.length() else -1L,
                    modifiedAt = file.lastModified(),
                    iconFile = iconFor(file, kind, logicalName, cacheDir),
                )
            }
            .sortedBy { it.name.lowercase() }
            .toList()
    }

    /**
     * Resolves a cached icon for a content entry. Extraction reads archives and decodes images,
     * so [list] must be called from an IO dispatcher (see LauncherController.listInstanceContent).
     * Every failure degrades to null so the UI keeps its category fallback icon.
     */
    private fun iconFor(
        file: File,
        kind: DesktopInstanceContentKind,
        logicalName: String,
        cacheDir: File,
    ): File? = when (kind) {
        DesktopInstanceContentKind.MOD -> modIcon(file, logicalName, cacheDir)
        DesktopInstanceContentKind.SHADER,
        DesktopInstanceContentKind.RESOURCEPACK -> packIcon(file, logicalName, cacheDir)
        DesktopInstanceContentKind.SAVE -> worldIcon(file, logicalName, cacheDir)
    }

    private fun modIcon(file: File, logicalName: String, cacheDir: File): File? {
        if (!file.isFile) return null
        val extension = logicalName.substringAfterLast('.', "").lowercase()
        if (extension !in ARCHIVE_EXTENSIONS) return null
        val key = archiveIconKey(file, logicalName)
        return cachedIcon(cacheDir, key) {
            ZipFile(file).use { zip ->
                modIconCandidates(zip).asSequence()
                    .mapNotNull(::normalizeEntryPath)
                    .mapNotNull { path -> readZipEntry(zip, path, MAX_ICON_BYTES) }
                    .mapNotNull(::transcodeIcon)
                    .firstOrNull()
            }
        }
    }

    private fun packIcon(file: File, logicalName: String, cacheDir: File): File? {
        if (file.isDirectory) {
            return directoryIcon(file, logicalName, "pack.png", cacheDir)
        }
        if (!file.isFile) return null
        val extension = logicalName.substringAfterLast('.', "").lowercase()
        if (extension !in ARCHIVE_EXTENSIONS) return null
        val key = archiveIconKey(file, logicalName)
        return cachedIcon(cacheDir, key) {
            ZipFile(file).use { zip ->
                transcodeIcon(readZipEntry(zip, "pack.png", MAX_ICON_BYTES))
            }
        }
    }

    /** Worlds store the icon the game generates as `icon.png` in the save directory. */
    private fun worldIcon(file: File, logicalName: String, cacheDir: File): File? {
        if (!file.isDirectory) return null
        return directoryIcon(file, logicalName, "icon.png", cacheDir)
    }

    private fun directoryIcon(
        entry: File,
        logicalName: String,
        iconName: String,
        cacheDir: File,
    ): File? {
        val source = File(entry, iconName)
        if (!source.isFile || source.length() > MAX_ICON_BYTES) return null
        val key = iconCacheKey(
            entry.parentFile?.absolutePath,
            logicalName,
            source.name,
            source.length(),
            source.lastModified(),
        )
        return cachedIcon(cacheDir, key) {
            transcodeIcon(readFileBytes(source, MAX_ICON_BYTES))
        }
    }

    private fun archiveIconKey(file: File, logicalName: String): String = iconCacheKey(
        file.parentFile?.absolutePath,
        logicalName,
        file.length(),
        file.lastModified(),
    )

    private fun iconCacheKey(vararg parts: Any?): String {
        val seed = parts.joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }

    /**
     * Returns the cached PNG for [key], extracting it via [extractPng] on a miss.
     * The cache key follows the source attributes and logical name, so toggling `.disabled`
     * reuses the cached icon and replacing the source file invalidates it.
     */
    private fun cachedIcon(cacheDir: File, key: String, extractPng: () -> ByteArray?): File? {
        return runCatching {
            val directory = File(cacheDir, ICON_CACHE_FOLDER).apply { mkdirs() }
            val target = File(directory, "$key.png")
            if (target.isFile && target.length() > 0L) return@runCatching target
            val png = extractPng() ?: return@runCatching null
            writeIcon(png, target, directory)
        }.getOrNull()
    }

    private fun writeIcon(png: ByteArray, target: File, cacheDirectory: File): File? {
        if (target.isFile && target.length() > 0L) return target
        val temp = File(cacheDirectory, "${target.nameWithoutExtension}-${UUID.randomUUID()}.tmp")
        try {
            val written = runCatching {
                FileOutputStream(temp).use { output -> output.write(png) }
            }.isSuccess
            if (!written) return null
            if (target.isFile && target.length() > 0L) return target
            target.delete()
            if (!temp.renameTo(target)) {
                return if (target.isFile && target.length() > 0L) target else null
            }
            return target
        } finally {
            temp.delete()
        }
    }

    /**
     * Collects icon entry candidates in priority order from the common mod metadata formats:
     * Fabric (`fabric.mod.json`), Quilt (`quilt.mod.json`), Forge/NeoForge (`mods.toml`) and
     * legacy Forge (`mcmod.info`), followed by conventional icon paths.
     */
    private fun modIconCandidates(zip: ZipFile): List<String> {
        val candidates = mutableListOf<String>()
        val modIds = mutableListOf<String>()

        readZipText(zip, "fabric.mod.json")?.let { text ->
            val root = parseJsonObject(text) ?: return@let
            root.stringValue("id")?.let(modIds::add)
            iconFromJsonValue(root["icon"])?.let(candidates::add)
        }

        readZipText(zip, "quilt.mod.json")?.let { text ->
            val root = parseJsonObject(text) ?: return@let
            val loader = root["quilt_loader"] as? JsonObject
            loader?.stringValue("id")?.let(modIds::add)
            iconFromJsonValue(loader?.get("icon"))?.let(candidates::add)
            iconFromJsonValue((loader?.get("metadata") as? JsonObject)?.get("icon"))
                ?.let(candidates::add)
            iconFromJsonValue(root["icon"])?.let(candidates::add)
        }

        for (tomlName in FORGE_TOML_ENTRIES) {
            readZipText(zip, tomlName)?.let { text ->
                TOML_MOD_ID.findAll(text)
                    .map { it.groupValues[1] }
                    .firstOrNull { it.isNotBlank() }
                    ?.let(modIds::add)
                TOML_LOGO_FILE.findAll(text)
                    .map { it.groupValues[1] }
                    .firstOrNull { it.isNotBlank() }
                    ?.let(candidates::add)
            }
        }

        readZipText(zip, "mcmod.info")?.let { text ->
            val root = runCatching { json.parseToJsonElement(text) }.getOrNull()
            val entries: List<JsonObject> =
                (root as? JsonArray)?.mapNotNull { it as? JsonObject }
                    ?: ((root as? JsonObject)?.get("modList") as? JsonArray)
                        ?.mapNotNull { it as? JsonObject }
                    ?: emptyList()
            entries.forEach { entry ->
                entry.stringValue("modid")?.let(modIds::add)
                entry.stringValue("logoFile")?.let(candidates::add)
            }
        }

        candidates += COMMON_MOD_ICON_ENTRIES
        modIds.distinct().take(MAX_MOD_IDS).forEach { id ->
            if (MOD_ID_PATTERN.matches(id)) {
                candidates += "assets/$id/icon.png"
                candidates += "assets/$id/logo.png"
            }
        }
        return candidates.distinct()
    }

    private fun parseJsonObject(text: String): JsonObject? =
        runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()

    private fun JsonObject.stringValue(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun iconFromJsonValue(value: JsonElement?): String? {
        return when (value) {
            is JsonPrimitive -> value.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            is JsonObject -> {
                val entries = value.mapNotNull { (key, element) ->
                    val path = (element as? JsonPrimitive)?.contentOrNull?.trim()
                    if (path.isNullOrEmpty()) null else key to path
                }
                if (entries.isEmpty()) {
                    null
                } else {
                    val sized = entries.mapNotNull { (key, path) ->
                        val size = key.toIntOrNull()
                            ?: key.substringBefore('x').toIntOrNull()
                            ?: return@mapNotNull null
                        size to path
                    }
                    (sized.filter { it.first in 1..PREFERRED_ICON_SIZE }.maxByOrNull { it.first }
                        ?: sized.minByOrNull { it.first }
                        ?: entries.first()).second
                }
            }
            else -> null
        }
    }

    private fun normalizeEntryPath(raw: String): String? {
        var path = raw.trim().replace('\\', '/')
        while (path.startsWith("./")) path = path.substring(2)
        path = path.trimStart('/')
        if (path.isEmpty() || path.contains('\u0000')) return null
        val segments = path.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        return path
    }

    private fun readZipEntry(zip: ZipFile, name: String, maxBytes: Int): ByteArray? {
        return runCatching {
            val entry = zip.getEntry(name) ?: return@runCatching null
            if (entry.isDirectory || entry.size > maxBytes) return@runCatching null
            zip.getInputStream(entry).use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) return@use null
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
        }.getOrNull()
    }

    private fun readZipText(zip: ZipFile, name: String): String? {
        val bytes = readZipEntry(zip, name, MAX_METADATA_BYTES) ?: return null
        return runCatching {
            String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        }.getOrNull()
    }

    private fun readFileBytes(file: File, maxBytes: Int): ByteArray? {
        return runCatching {
            FileInputStream(file).use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) return@use null
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
        }.getOrNull()
    }

    /** Validates the bytes as an image, downsamples it and re-encodes it as a small PNG. */
    private fun transcodeIcon(bytes: ByteArray?): ByteArray? {
        if (bytes == null || bytes.isEmpty()) return null
        return runCatching {
            MemoryCacheImageInputStream(ByteArrayInputStream(bytes)).use { input ->
                val readers = ImageIO.getImageReaders(input)
                if (!readers.hasNext()) return@runCatching null
                val reader = readers.next()
                val image: BufferedImage? = try {
                    reader.input = input
                    val width = reader.getWidth(0)
                    val height = reader.getHeight(0)
                    if (width <= 0 || height <= 0) return@runCatching null
                    if (width > MAX_ICON_SIDE_PX || height > MAX_ICON_SIDE_PX) {
                        return@runCatching null
                    }
                    var subsampling = 1
                    while (maxOf(width, height) / (subsampling * 2) >= ICON_TARGET_SIZE) {
                        subsampling *= 2
                    }
                    val param = reader.defaultReadParam
                    param.setSourceSubsampling(subsampling, subsampling, 0, 0)
                    reader.read(0, param)
                } finally {
                    reader.dispose()
                }
                if (image == null) return@runCatching null
                val longest = maxOf(image.width, image.height)
                if (longest <= 0) return@runCatching null
                val ratio = ICON_TARGET_SIZE.toDouble() / longest
                val targetWidth = if (longest <= ICON_TARGET_SIZE) {
                    image.width
                } else {
                    maxOf(1, (image.width * ratio).roundToInt())
                }
                val targetHeight = if (longest <= ICON_TARGET_SIZE) {
                    image.height
                } else {
                    maxOf(1, (image.height * ratio).roundToInt())
                }
                val scaled = BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB)
                scaled.createGraphics().apply {
                    setRenderingHint(
                        RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR,
                    )
                    setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
                    setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                    drawImage(image, 0, 0, targetWidth, targetHeight, null)
                    dispose()
                }
                ByteArrayOutputStream().use { output ->
                    if (!ImageIO.write(scaled, "png", output)) null else output.toByteArray()
                }
            }
        }.getOrNull()
    }

    fun setEnabled(
        instanceDir: File,
        kind: DesktopInstanceContentKind,
        name: String,
        enabled: Boolean,
    ) {
        if (!kind.canToggle) throw IOException("${kind.label}不支持启用或禁用")
        val directory = directory(instanceDir, kind)
        val source = child(directory, name) ?: throw IOException("文件名无效")
        if (!source.exists()) throw IOException("文件不存在：$name")
        val wasEnabled = !name.endsWith(DISABLED_SUFFIX)
        if (wasEnabled == enabled) return
        val targetName = if (enabled) name.removeSuffix(DISABLED_SUFFIX) else name + DISABLED_SUFFIX
        if (targetName.isBlank()) throw IOException("文件名无效")
        val target = child(directory, targetName) ?: throw IOException("文件名无效")
        if (target.exists()) throw IOException("同名文件已存在：$targetName")
        if (!source.renameTo(target)) throw IOException("无法重命名：$name")
    }

    fun delete(instanceDir: File, kind: DesktopInstanceContentKind, name: String) {
        val directory = directory(instanceDir, kind)
        val target = child(directory, name) ?: throw IOException("文件名无效")
        if (!target.exists()) throw IOException("文件不存在：$name")
        val deleted = if (target.isDirectory) target.deleteRecursively() else target.delete()
        if (!deleted) throw IOException("无法删除：$name")
    }

    fun import(
        instanceDir: File,
        kind: DesktopInstanceContentKind,
        sourceFile: File,
    ): String {
        if (!kind.canImport) throw IOException("${kind.label}不支持从文件导入")
        if (!sourceFile.isFile) throw IOException("所选文件不存在")
        val name = sanitizeName(sourceFile.name)
        val extension = name.substringAfterLast('.', "").lowercase()
        if (extension !in kind.acceptedExtensions) {
            throw IOException(
                "请选择 ${kind.acceptedExtensions.joinToString(" / ") { ".$it" }} 文件",
            )
        }
        val directory = directory(instanceDir, kind)
        val destination = child(directory, name) ?: throw IOException("文件名无效")
        val temp = File(directory, ".hcl-import-${UUID.randomUUID()}.part")
        try {
            sourceFile.inputStream().use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            if (destination.exists() && !destination.delete()) {
                throw IOException("无法替换已有文件：$name")
            }
            if (!temp.renameTo(destination)) throw IOException("无法保存文件：$name")
        } finally {
            temp.delete()
        }
        return name
    }

    /**
     * Pastes files or folders copied in Windows Explorer into the category folder.
     * Same-name files keep the existing "add" behavior and are replaced. Existing
     * folders are skipped so pasting a save never overwrites a world by accident.
     */
    fun paste(
        instanceDir: File,
        kind: DesktopInstanceContentKind,
        sourceFiles: List<File>,
    ): DesktopInstanceContentPasteResult {
        val added = mutableListOf<String>()
        val replaced = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val unsupported = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val directory = directory(instanceDir, kind)
        for (source in sourceFiles) {
            val label = source.name.ifBlank { source.path }
            try {
                if (source.isFile) {
                    if (!kind.canImport || !hasAcceptedExtension(kind, source.name)) {
                        unsupported += label
                        continue
                    }
                    val name = sanitizeName(source.name)
                    val target = child(directory, name)
                    val existed = target?.exists() == true
                    import(instanceDir, kind, source)
                    if (existed) replaced += name else added += name
                } else if (source.isDirectory) {
                    if (!kind.canPasteDirectory) {
                        unsupported += label
                        continue
                    }
                    val name = sanitizeName(source.name)
                    val target = child(directory, name) ?: throw IOException("文件名无效")
                    if (target.exists()) {
                        skipped += label
                        continue
                    }
                    val canonicalSource = source.canonicalFile
                    val canonicalTarget = target.canonicalFile
                    if (canonicalTarget.toPath().startsWith(canonicalSource.toPath())) {
                        unsupported += label
                        continue
                    }
                    val temp = File(directory, ".hcl-paste-${UUID.randomUUID()}.part")
                    try {
                        if (!source.copyRecursively(temp, overwrite = false)) {
                            throw IOException("无法复制文件夹：$label")
                        }
                        if (!temp.renameTo(target)) throw IOException("无法保存文件夹：$name")
                    } finally {
                        if (temp.exists()) temp.deleteRecursively()
                    }
                    added += name
                } else {
                    unsupported += label
                }
            } catch (_: Exception) {
                failed += label
            }
        }
        return DesktopInstanceContentPasteResult(added, replaced, skipped, unsupported, failed)
    }

    private fun hasAcceptedExtension(
        kind: DesktopInstanceContentKind,
        name: String,
    ): Boolean = name.substringAfterLast('.', "").lowercase() in kind.acceptedExtensions

    fun directory(instanceDir: File, kind: DesktopInstanceContentKind): File =
        File(instanceDir, kind.folder).apply { mkdirs() }

    private fun child(directory: File, name: String): File? {
        if (name.isBlank() || name.contains('/') || name.contains('\\') || name == "." || name == "..") {
            return null
        }
        val file = File(directory, name)
        return if (file.parentFile?.canonicalFile == directory.canonicalFile) file else null
    }

    private fun sanitizeName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.replace(Regex("[^A-Za-z0-9. _()\\-\\u4e00-\\u9fff]"), "_")
            .trim()
            .trim('.')
        val name = cleaned.ifBlank { "file" }
        if (name.length <= 150) return name
        val extension = name.substringAfterLast('.', "")
        return if (extension.isNotEmpty() && extension.length <= 10) {
            name.take(150 - extension.length - 1) + "." + extension
        } else {
            name.take(150)
        }
    }
}
