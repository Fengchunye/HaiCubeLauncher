package top.haicube.hcl.desktop.update

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import net.millida.launcher.core.http.Downloader
import net.millida.launcher.core.http.HttpError
import okhttp3.Protocol
import okhttp3.Request
import top.haicube.hcl.desktop.data.DesktopStore
import top.haicube.hcl.desktop.data.DesktopWindowsRelease

/**
 * Update lookup and the in-place Windows updater. The application never runs
 * an installer for updates: a portable ZIP is downloaded, verified, unpacked
 * beside the current installation and swapped in by the helper script after
 * this process exits.
 */
class WindowsUpdater(private val store: DesktopStore) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun fetchLatest(serverUrl: String): DesktopWindowsRelease? {
        val url = "${serverUrl.trimEnd('/')}/api/app/windows"
        val body = try {
            Downloader().text(url)
        } catch (error: HttpError) {
            if (error.code == 404) return null
            throw error
        }
        val release = json.decodeFromString(DesktopWindowsRelease.serializer(), body)
        if (!release.available || release.versionCode <= 0) return null
        return release
    }

    suspend fun downloadPortable(
        release: DesktopWindowsRelease,
        serverUrl: String,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val hash = release.portableSha256?.trim().orEmpty()
        if (hash.isEmpty()) throw IOException("更新服务器未提供免安装更新包")
        val directory = File(store.cacheDir, "updates").also { it.mkdirs() }
        val target = File(directory, "HaiCubeLauncher-${release.versionCode}-portable.zip")
        val expectedSize = release.portableSize
        if (target.isFile && matchesHash(target, hash) &&
            (expectedSize == null || expectedSize <= 0 || target.length() == expectedSize)
        ) {
            return@withContext target
        }
        val urls = listOfNotNull(release.portableUrl, release.githubPortableUrl)
            .mapNotNull { resolveUrl(serverUrl, it) }
            .distinct()
        if (urls.isEmpty()) throw IOException("更新地址无效")
        val temporary = File(directory, target.name + ".part")
        if (temporary.isFile &&
            (expectedSize == null || expectedSize <= 0 || temporary.length() == expectedSize) &&
            matchesHash(temporary, hash)
        ) {
            promoteDownload(temporary, target)
            onProgress(1f)
            return@withContext target
        }
        val client = Downloader.shared().newBuilder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .build()
        var lastError: Throwable? = null
        for (url in urls) {
            var attempts = 0
            while (attempts < MAX_DOWNLOAD_ATTEMPTS) {
                attempts++
                val offsetBefore = if (temporary.isFile) temporary.length() else 0L
                try {
                    var offset = offsetBefore
                    if (expectedSize != null && expectedSize > 0 && offset > expectedSize) {
                        temporary.delete()
                        offset = 0L
                    }
                    val request = Request.Builder().url(url).apply {
                        if (offset > 0) header("Range", "bytes=$offset-")
                    }.build()
                    client.newCall(request).execute().use { response ->
                        if (response.code == 416) {
                            temporary.delete()
                            throw IOException("更新服务器不支持断点续传")
                        }
                        if (!response.isSuccessful) throw IOException("更新服务器返回 HTTP ${response.code}")
                        val body = response.body
                        val append = response.code == 206 && offset > 0
                        if (append) {
                            val rangeStart = response.header("Content-Range")
                                .orEmpty()
                                .removePrefix("bytes ")
                                .substringBefore('-')
                                .trim()
                                .toLongOrNull()
                            if (rangeStart != offset) throw IOException("更新服务器返回了错误的断点范围")
                        }
                        val total = expectedSize?.takeIf { it > 0 } ?: body.contentLength().takeIf { it > 0 }
                        var written = if (append) offset else 0L
                        var lastReported = -1f
                        if (total != null && written > 0) {
                            val fraction = (written.toFloat() / total).coerceIn(0f, 1f)
                            lastReported = fraction
                            onProgress(fraction)
                        }
                        body.byteStream().use { input ->
                            FileOutputStream(temporary, append).use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    output.write(buffer, 0, read)
                                    written += read
                                    if (total != null) {
                                        val fraction = (written.toFloat() / total).coerceIn(0f, 1f)
                                        if (fraction - lastReported >= 0.005f || fraction >= 1f) {
                                            lastReported = fraction
                                            onProgress(fraction)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (expectedSize != null && expectedSize > 0 && temporary.length() != expectedSize) {
                        throw IOException("更新包尚未下载完成")
                    }
                    if (!matchesHash(temporary, hash)) {
                        temporary.delete()
                        throw IOException("更新包校验失败")
                    }
                    promoteDownload(temporary, target)
                    onProgress(1f)
                    lastError = null
                    break
                } catch (cancelled: CancellationException) {
                    temporary.delete()
                    throw cancelled
                } catch (error: Exception) {
                    lastError = error
                    val temporarySize = if (temporary.isFile) temporary.length() else 0L
                    if (expectedSize != null && expectedSize > 0 && temporarySize >= expectedSize) {
                        temporary.delete()
                    }
                    if (temporarySize > offsetBefore) {
                        attempts = 0
                    } else {
                        val message = error.message.orEmpty()
                        if (message.startsWith("更新服务器返回 HTTP 4") &&
                            !message.contains("HTTP 408") &&
                            !message.contains("HTTP 429")
                        ) {
                            break
                        }
                        if (attempts < MAX_DOWNLOAD_ATTEMPTS) {
                            delay((attempts * 750L).coerceAtMost(4000L))
                        }
                    }
                }
            }
            if (target.isFile) break
        }
        if (lastError != null || !target.isFile) {
            throw IOException("下载更新失败：${lastError?.message ?: "网络连接失败"}", lastError)
        }
        target
    }

    private fun promoteDownload(temporary: File, target: File) {
        if (target.exists()) target.delete()
        if (!temporary.renameTo(target)) {
            temporary.copyTo(target, overwrite = true)
            temporary.delete()
        }
    }

    /**
     * Unpacks the verified portable ZIP into a staging directory next to the
     * current installation. Staging on the same volume keeps the later swap
     * fast and allows a clean rollback if anything fails.
     */
    suspend fun preparePortable(archive: File, targetRoot: File): File = withContext(Dispatchers.IO) {
        val staging = File(targetRoot, UPDATE_STAGING_DIR)
        try {
            if (!archive.isFile) throw IOException("更新包不存在")
            if (!targetRoot.isDirectory) throw IOException("无法找到 HaiCubeLauncher 安装目录")
            staging.deleteRecursively()
            if (!staging.mkdirs()) throw IOException("无法创建更新暂存目录")
            val payload = File(staging, "payload")
            if (!payload.mkdirs()) throw IOException("无法创建更新解压目录")
            ZipInputStream(archive.inputStream().buffered()).use { zip ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.replace('\\', '/')
                    if (name.isEmpty()) {
                        zip.closeEntry()
                        continue
                    }
                    if (name.startsWith("/") || name.split('/').any { it == ".." }) {
                        throw IOException("更新包包含非法路径")
                    }
                    val output = File(payload, name)
                    if (!output.canonicalPath.startsWith(payload.canonicalPath + File.separator)) {
                        throw IOException("更新包包含非法路径")
                    }
                    if (entry.isDirectory || name.endsWith("/")) {
                        output.mkdirs()
                    } else {
                        output.parentFile?.mkdirs()
                        output.outputStream().use { stream ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = zip.read(buffer)
                                if (read <= 0) break
                                stream.write(buffer, 0, read)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
            return@withContext payload.walkTopDown()
                .maxDepth(3)
                .firstOrNull { file ->
                    file.isFile &&
                        file.name.equals("HaiCubeLauncher.exe", ignoreCase = true) &&
                        isInstallRoot(file.parentFile)
                }
                ?.parentFile
                ?.canonicalFile
                ?: throw IOException("更新包结构不正确")
        } catch (cancelled: CancellationException) {
            runCatching { staging.deleteRecursively() }
            throw cancelled
        } catch (error: Throwable) {
            runCatching { staging.deleteRecursively() }
            throw error
        }
    }

    /**
     * Finds the application directory being updated. Packaged builds contain
     * app/, runtime/ and HaiCubeLauncher.exe in one directory.
     */
    fun resolveInstallDirectory(): File? {
        val override = System.getenv("HCL_DESKTOP_UPDATE_TARGET")?.trim().orEmpty()
        if (override.isNotEmpty()) {
            val directory = File(override)
            if (isInstallRoot(directory)) return directory.canonicalFile
        }
        val resources = System.getProperty("compose.application.resources.dir")?.let(::File)
        if (resources != null) {
            val appDirectory = resources.parentFile
            val root = appDirectory?.parentFile
            if (appDirectory?.name.equals("app", ignoreCase = true) && root != null && isInstallRoot(root)) {
                return root.canonicalFile
            }
        }
        val runtimeRoot = runCatching { File(System.getProperty("java.home")).parentFile }.getOrNull()
        if (runtimeRoot != null && isInstallRoot(runtimeRoot)) return runtimeRoot.canonicalFile
        runCatching {
            val location = File(WindowsUpdater::class.java.protectionDomain.codeSource.location.toURI())
            var current: File? = location.parentFile
            while (current != null) {
                if (isInstallRoot(current)) return current.canonicalFile
                current = current.parentFile
            }
        }
        return null
    }

    fun discardPreparedPackage() {
        val root = resolveInstallDirectory() ?: return
        runCatching { File(root, UPDATE_STAGING_DIR).deleteRecursively() }
    }

    /**
     * Starts the helper that waits for this process to exit, swaps app/,
     * runtime/ and the launcher executable, and then starts the new version.
     */
    fun launchInPlaceUpdate(targetRoot: File, stageRoot: File) {
        if (!targetRoot.isDirectory) throw IOException("无法找到 HaiCubeLauncher 安装目录")
        if (!isInstallRoot(stageRoot)) throw IOException("更新包不完整")
        val stagingRoot = File(targetRoot, UPDATE_STAGING_DIR).canonicalFile
        if (!stageRoot.canonicalFile.startsWith(stagingRoot.path + File.separator)) {
            throw IOException("更新暂存目录无效")
        }
        val script = File(stagingRoot, "apply-update.ps1")
        val scriptBytes = WindowsUpdater::class.java.classLoader
            .getResourceAsStream("updater/apply-update.ps1")
            ?.use { it.readBytes() }
            ?: throw IOException("缺少更新助手脚本")
        runCatching {
            script.parentFile?.mkdirs()
            script.writeBytes(scriptBytes)
        }.getOrElse { error ->
            throw IOException("无法准备更新助手：${error.message ?: "未知错误"}", error)
        }
        val logFile = File(store.logsDir, "update.log")
        logFile.parentFile?.mkdirs()
        val systemRoot = System.getenv("SystemRoot")?.trim().orEmpty().ifEmpty { "C:\\Windows" }
        val bundledPowerShell = File(systemRoot, "System32\\WindowsPowerShell\\v1.0\\powershell.exe")
        val powershell = if (bundledPowerShell.isFile) bundledPowerShell.absolutePath else "powershell.exe"
        val command = listOf(
            powershell,
            "-NoProfile",
            "-NonInteractive",
            "-WindowStyle",
            "Hidden",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            script.absolutePath,
            "-TargetRoot",
            targetRoot.absolutePath,
            "-StageRoot",
            stageRoot.absolutePath,
            "-WaitProcessId",
            ProcessHandle.current().pid().toString(),
            "-LogFile",
            logFile.absolutePath,
        )
        try {
            ProcessBuilder(command)
                .directory(targetRoot)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
                .start()
        } catch (error: IOException) {
            throw IOException("无法启动更新助手：${error.message ?: "未知错误"}", error)
        }
    }

    private fun isInstallRoot(directory: File?): Boolean {
        if (directory == null || !directory.isDirectory) return false
        return File(directory, "HaiCubeLauncher.exe").isFile &&
            File(directory, "app").isDirectory &&
            File(directory, "runtime").isDirectory
    }

    private fun resolveUrl(serverUrl: String, raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        return when {
            value.startsWith("https://") || value.startsWith("http://") -> value
            value.startsWith("/") -> serverUrl.trimEnd('/') + value
            else -> null
        }
    }

    private fun matchesHash(file: File, expected: String?): Boolean {
        if (expected.isNullOrBlank()) return file.isFile
        if (!file.isFile) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
            .equals(expected.trim(), ignoreCase = true)
    }

    companion object {
        private const val UPDATE_STAGING_DIR = ".hcl-update"
        private const val MAX_DOWNLOAD_ATTEMPTS = 24
    }
}
