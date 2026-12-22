package top.haicube.hcl.desktop.data

import java.io.File

/**
 * Resolves where the visible launcher executable lives. The single-file build
 * passes this explicitly because the Java application runs from its private
 * extracted engine directory rather than beside the outer executable.
 */
object LauncherPaths {
    private const val EXE_DIRECTORY_ENV = "HCL_DESKTOP_EXE_DIR"

    fun executableDirectory(): File? {
        val override = System.getenv(EXE_DIRECTORY_ENV)?.trim().orEmpty()
        if (override.isNotEmpty()) {
            File(override).takeIf { it.isDirectory }?.let { return it }
        }

        // A jpackage app image exposes <install>/app/resources through this
        // Compose property. Walking back twice yields the launcher directory.
        val resources = System.getProperty("compose.application.resources.dir")?.trim().orEmpty()
        if (resources.isNotEmpty()) {
            File(resources).parentFile?.parentFile
                ?.takeIf { it.isDirectory }
                ?.let { return it }
        }

        val appPath = System.getProperty("jpackage.app-path")?.trim().orEmpty()
        if (appPath.isNotEmpty()) {
            File(appPath).parentFile?.takeIf { it.isDirectory }?.let { return it }
        }
        return null
    }

    private fun baseDirectory(): File {
        val base = executableDirectory()
            ?: File(System.getProperty("user.dir")?.trim().orEmpty().ifEmpty { "." })
        return base
    }

    /**
     * Portable launcher configuration beside the visible EXE. Settings,
     * instance records and window position belong to this launcher folder;
     * account and credential data stay in the user profile.
     */
    fun configDirectory(): File = File(baseDirectory(), ".hcl")

    /**
     * Portably installed game data. It is intentionally fixed beside the
     * visible launcher EXE, just like a standalone PCL installation.
     */
    fun minecraftDirectory(): File {
        return File(baseDirectory(), ".minecraft")
    }
}
