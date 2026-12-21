package top.haicube.hcl.desktop.game

import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.millida.launcher.core.GameLayout
import net.millida.launcher.core.account.GameSession
import net.millida.launcher.core.http.DownloadSource
import net.millida.launcher.core.http.Downloader
import net.millida.launcher.core.http.TransferProgress
import net.millida.launcher.core.install.GameInstaller
import net.millida.launcher.core.install.InstallStage
import net.millida.launcher.core.game.VideoSettings
import net.millida.launcher.core.launch.LaunchRequest
import net.millida.launcher.core.launch.LaunchSpecBuilder
import net.millida.launcher.core.loader.ForgeFamilyInstaller
import net.millida.launcher.core.loader.ForgeInstallStep
import net.millida.launcher.core.loader.ForgeLaunch
import net.millida.launcher.core.loader.ForgeVersions
import net.millida.launcher.core.loader.LoaderMirror
import net.millida.launcher.core.loader.MetaLoaderInstaller
import net.millida.launcher.core.loader.NeoForgeVersions
import net.millida.launcher.core.mojang.HostProfile
import net.millida.launcher.core.mojang.ResolvedVersion
import net.millida.launcher.core.mojang.VersionResolver
import net.millida.launcher.core.runtime.JavaRequirement
import top.haicube.hcl.desktop.data.DesktopInstance
import top.haicube.hcl.desktop.data.DesktopSettings
import top.haicube.hcl.desktop.data.DesktopStore
import top.haicube.hcl.desktop.data.GameWindowMode
import top.haicube.hcl.desktop.data.IP_PREFERENCE_IPV4
import top.haicube.hcl.desktop.data.IP_PREFERENCE_IPV6
import top.haicube.hcl.desktop.data.MEMORY_MAX_MB
import top.haicube.hcl.desktop.data.MEMORY_MIN_MB
import top.haicube.hcl.desktop.data.MEMORY_MODE_MANUAL
import top.haicube.hcl.desktop.data.effectiveJavaPath
import top.haicube.hcl.desktop.data.effectiveWindowMode
import top.haicube.hcl.desktop.DesktopBuildInfo

data class GameLaunchResult(
    val process: Process,
    val logFile: File,
    val versionId: String,
)

/**
 * Installs (or repairs) the Windows game files and starts Minecraft with a
 * normal Java process. Installation, loaders and launch arguments come from
 * HCL's shared core; this class owns only the Windows process and native DLLs.
 */
class GameLauncher(
    private val store: DesktopStore,
    private val javaManager: JavaRuntimeManager,
) {
    suspend fun launch(
        instance: DesktopInstance,
        session: GameSession,
        settings: DesktopSettings,
        onProgress: (stage: String, fraction: Float?) -> Unit,
    ): GameLaunchResult = withContext(Dispatchers.IO) {
        val hasExistingProfile = instance.launchVersionId.isNotBlank()
        if (!hasExistingProfile) {
            if (instance.loader !in setOf("Vanilla", "Fabric", "Forge", "NeoForge")) {
                throw IOException("暂不支持加载器：${instance.loader}")
            }
            if (instance.loader != "Vanilla" && instance.loaderVersion.isBlank()) {
                throw IOException("${instance.loader} 实例缺少加载器版本")
            }
        }
        val instanceDir = store.instanceDir(instance)
        if (instance.gameDir.isNotBlank() && !instanceDir.isDirectory) {
            throw IOException("实例文件夹不存在：${instanceDir.absolutePath}")
        }
        val gameDataDir = store.ensureGameDataDir(instance, settings)
        val layout = GameLayout(instanceDir).also { it.ensure() }
        cleanupStaleNatives(layout)
        val downloader = Downloader(source = DownloadSource.fromId(settings.downloadSource))
        val resolver = VersionResolver(layout, downloader, HostProfile.WINDOWS_X64)
            val gameInstaller = GameInstaller(layout, downloader, resolver)
            var selectedJava: JavaRuntime? = null
            val selectedJavaPath = instance.effectiveJavaPath(settings)

            suspend fun javaFor(requirement: JavaRequirement): JavaRuntime {
                val current = selectedJava
                if (current != null && requirement.accepts(current.major)) return current
                val found = javaManager.ensure(requirement, selectedJavaPath) { status ->
                    onProgress(status, null)
                }
            selectedJava = found
            return found
        }

        var actualVersionId = if (hasExistingProfile) instance.launchVersionId else instance.minecraftVersion
        if (!hasExistingProfile) when (instance.loader) {
            "Vanilla" -> Unit
            "Fabric" -> {
                onProgress("安装 Fabric 加载器配置…", null)
                actualVersionId = MetaLoaderInstaller.fabric(layout, downloader)
                    .install(instance.minecraftVersion, instance.loaderVersion)
            }
            "Forge", "NeoForge" -> {
                onProgress("读取基础版本…", null)
                val base = resolver.resolve(instance.minecraftVersion)
                val runtime = javaFor(JavaRequirement.of(base.javaMajor, base.mainClass))
                val cached = cachedLoaderProfile(
                    instanceDir,
                    instance.loader,
                    instance.minecraftVersion,
                    instance.loaderVersion,
                )
                var useCached = false
                if (cached != null) {
                    onProgress("检查已安装的 ${instance.loader} 加载器…", null)
                    val cachedVersion = runCatching { resolver.resolve(cached) }.getOrNull()
                    if (cachedVersion != null && cachedVersion.libraries.filter { it.produced }.all { library ->
                            layout.library(library.path).let { it.isFile && it.length() > 0 }
                        }
                    ) {
                        actualVersionId = cached
                        useCached = true
                    }
                }
                if (!useCached) {
                    onProgress("安装 ${instance.loader} 加载器…", null)
                    val mirror = LoaderMirror(downloader)
                    val source = if (instance.loader == "Forge") ForgeVersions(mirror) else NeoForgeVersions(mirror)
                    val runner = DesktopForgeProcessorRunner(runtime, layout)
                    val installer = ForgeFamilyInstaller(
                        layout = layout,
                        downloader = downloader,
                        source = source,
                        mirror = mirror,
                        processors = runner,
                        game = gameInstaller,
                        legacyForge = { true },
                    )
                    actualVersionId = installer.install(instance.minecraftVersion, instance.loaderVersion) { step ->
                        reportForgeStep(step, onProgress)
                    }
                    writeLoaderProfile(
                        instanceDir,
                        instance.loader,
                        instance.minecraftVersion,
                        instance.loaderVersion,
                        actualVersionId,
                    )
                }
            }
        }

        onProgress("解析游戏版本…", null)
        val resolved = resolver.resolve(actualVersionId)
        val runtime = javaFor(JavaRequirement.of(resolved.javaMajor, resolved.mainClass))

        onProgress("检查 Minecraft 文件…", null)
        gameInstaller.install(actualVersionId) { stage -> reportInstallStage(stage, onProgress) }

        onProgress("准备本地库…", null)
        val nativesDir = extractNatives(layout, resolved, onProgress)
        onProgress("生成启动参数…", null)
        val launchRequest = LaunchRequest(
            version = resolved,
            launchVersionName = settings.launchCustomInfo.trim().ifBlank {
                "HaiCubeLauncher ${DesktopBuildInfo.VERSION}"
            },
            session = session,
            gameDir = gameDataDir,
            memoryMb = if (settings.memoryMode == MEMORY_MODE_MANUAL) {
                settings.memoryMb.coerceIn(MEMORY_MIN_MB, MEMORY_MAX_MB)
            } else {
                AutoMemory.recommendedMb()
            },
            windowWidth = 1280,
            windowHeight = 720,
            launcherName = "HaiCubeLauncher",
            launcherVersion = DesktopBuildInfo.VERSION,
            nativesDirectory = nativesDir,
        )
        val spec = if (instance.loader == "Forge" || instance.loader == "NeoForge") {
            ForgeLaunch.build(layout, launchRequest)
        } else {
            LaunchSpecBuilder(layout).build(launchRequest)
        }
        val jvmArgs = ArrayList(spec.jvmArgs)
        if (jvmArgs.none { it == "-cp" || it == "-classpath" || it.startsWith("-Djava.class.path=") }) {
            jvmArgs += "-cp"
            jvmArgs += spec.classpathString()
        }
        if (jvmArgs.none { it.startsWith("-Djava.library.path=") }) {
            jvmArgs += "-Djava.library.path=${nativesDir.absolutePath}"
        }
        when (settings.ipPreference) {
            IP_PREFERENCE_IPV4 -> {
                if (jvmArgs.none { it.startsWith("-Djava.net.preferIPv4Stack=") }) {
                    jvmArgs += "-Djava.net.preferIPv4Stack=true"
                }
            }
            IP_PREFERENCE_IPV6 -> {
                if (jvmArgs.none { it.startsWith("-Djava.net.preferIPv6Addresses=") }) {
                    jvmArgs += "-Djava.net.preferIPv6Addresses=true"
                }
                if (jvmArgs.none { it.startsWith("-Djava.net.preferIPv4Stack=") }) {
                    jvmArgs += "-Djava.net.preferIPv4Stack=false"
                }
            }
        }
        val command = ArrayList<String>()
        command += runtime.launchExecutable.absolutePath
        command += jvmArgs
        command += spec.mainClass
        command += spec.gameArgs
        val log = File(layout.logs, "hcl-game-${instance.id}.log")
        log.parentFile?.mkdirs()
        val windowMode = instance.effectiveWindowMode(settings)
        when (windowMode) {
            GameWindowMode.FULLSCREEN ->
                VideoSettings.setOptions(gameDataDir, mapOf("fullscreen" to "true"))
            GameWindowMode.WINDOWED, GameWindowMode.MAXIMIZED ->
                VideoSettings.setOptions(gameDataDir, mapOf("fullscreen" to "false"))
            GameWindowMode.DEFAULT -> Unit
        }
        onProgress("启动 Minecraft…", null)
        val process = try {
            ProcessBuilder(command)
                .directory(gameDataDir)
                .redirectErrorStream(true)
                .redirectOutput(log)
                .start()
        } catch (error: IOException) {
            nativesDir.deleteRecursively()
            throw IOException("无法启动 Minecraft：${error.message}。日志：${log.absolutePath}", error)
        }
        process.onExit().whenComplete { _, _ ->
            runCatching { nativesDir.deleteRecursively() }
        }
        if (windowMode == GameWindowMode.MAXIMIZED) {
            GameWindowMaximizer.maximizeWhenReady(process)
        }
        GameProcessPriority.apply(process, settings.processPriority)
        GameLaunchResult(process, log, actualVersionId)
    }

    private fun extractNatives(
        layout: GameLayout,
        version: ResolvedVersion,
        onProgress: (String, Float?) -> Unit,
    ): File {
        val target = File(layout.runtimes, "natives-${UUID.randomUUID()}")
        if (!target.mkdirs()) throw IOException("无法创建本地库目录")
        try {
            val natives = version.libraries.filter { it.native }
            natives.forEachIndexed { index, library ->
                val jar = layout.library(library.path)
                if (!jar.isFile) throw IOException("缺少本地库文件：${library.name}")
                ZipFile(jar).use { zip ->
                    for (entry in zip.entries()) {
                        if (entry.isDirectory || !entry.name.endsWith(".dll", ignoreCase = true)) continue
                        val output = File(target, entry.name.substringAfterLast('/'))
                        zip.getInputStream(entry).use { input ->
                            output.outputStream().use { stream -> input.copyTo(stream) }
                        }
                    }
                }
                onProgress("准备本地库…", (index + 1f) / natives.size.coerceAtLeast(1))
            }
            return target
        } catch (error: Exception) {
            target.deleteRecursively()
            throw error
        }
    }

    /** Remove native folders left behind when the launcher exited while a game was still running. */
    private fun cleanupStaleNatives(layout: GameLayout) {
        val cutoff = System.currentTimeMillis() - STALE_NATIVES_MILLIS
        layout.runtimes.listFiles().orEmpty().forEach { entry ->
            if (entry.isDirectory && entry.name.startsWith(NATIVES_DIRECTORY_PREFIX) && entry.lastModified() < cutoff) {
                runCatching { entry.deleteRecursively() }
            }
        }
    }

    private fun reportInstallStage(
        stage: InstallStage,
        report: (String, Float?) -> Unit,
    ) {
        when (stage) {
            is InstallStage.Meta -> report("读取版本信息…", null)
            is InstallStage.Client -> reportTransfer("下载客户端…", stage.progress, report)
            is InstallStage.Libraries -> reportTransfer("下载依赖库…", stage.progress, report)
            is InstallStage.Assets -> reportTransfer("下载资源文件…", stage.progress, report)
            InstallStage.Done -> report("游戏文件已就绪", 1f)
        }
    }

    private fun reportTransfer(
        label: String,
        progress: TransferProgress,
        report: (String, Float?) -> Unit,
    ) {
        val fraction = if (progress.totalBytes > 0) {
            (progress.doneBytes.toFloat() / progress.totalBytes).coerceIn(0f, 1f)
        } else {
            null
        }
        report(label, fraction)
    }

    private fun reportForgeStep(
        step: ForgeInstallStep,
        report: (String, Float?) -> Unit,
    ) {
        when (step) {
            ForgeInstallStep.Installer -> report("下载加载器安装程序…", null)
            is ForgeInstallStep.Libraries -> report(
                "下载加载器依赖…",
                if (step.total > 0) step.done.toFloat() / step.total else null,
            )
            ForgeInstallStep.Client -> report("准备加载器补丁…", null)
            is ForgeInstallStep.Processors -> report(
                "运行加载器安装步骤…",
                if (step.total > 0) step.done.toFloat() / step.total else null,
            )
        }
    }

    private fun cachedLoaderProfile(
        instanceDir: File,
        loader: String,
        minecraftVersion: String,
        loaderVersion: String,
    ): String? {
        val lines = runCatching { File(instanceDir, LOADER_PROFILE_FILE).readLines() }.getOrNull() ?: return null
        if (lines.size != 5 || lines[0] != LOADER_PROFILE_HEADER) return null
        if (lines[1] != loader || lines[2] != minecraftVersion || lines[3] != loaderVersion) return null
        return lines[4].takeIf { it.isNotBlank() }
    }

    private fun writeLoaderProfile(
        instanceDir: File,
        loader: String,
        minecraftVersion: String,
        loaderVersion: String,
        profileId: String,
    ) {
        val target = File(instanceDir, LOADER_PROFILE_FILE)
        target.writeText(
            listOf(LOADER_PROFILE_HEADER, loader, minecraftVersion, loaderVersion, profileId)
                .joinToString("\n"),
        )
    }

    private companion object {
        const val LOADER_PROFILE_FILE = ".hcl-loader-profile.txt"
        const val LOADER_PROFILE_HEADER = "hcl-loader-profile-v1"
        const val NATIVES_DIRECTORY_PREFIX = "natives-"
        const val STALE_NATIVES_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}
