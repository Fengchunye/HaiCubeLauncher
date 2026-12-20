package top.haicube.hcl.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference
import java.io.File
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import top.haicube.hcl.desktop.data.DesktopStore

/** Keeps the launcher's PID file alive while this process owns the single-instance lock. */
class SingleInstanceGuard internal constructor(
    private val channel: FileChannel,
    private val lock: FileLock,
    private val pidFile: File,
) : AutoCloseable {
    override fun close() {
        runCatching {
            if (pidFile.isFile && pidFile.readText(StandardCharsets.UTF_8).trim() == currentProcessId()) {
                pidFile.delete()
            }
        }
        runCatching { lock.release() }
        runCatching { channel.close() }
    }
}

object DesktopSingleInstance {
    private const val LOCK_RELATIVE_PATH = "desktop/single-instance.lock"
    private const val PID_RELATIVE_PATH = "desktop/single-instance.pid"
    private const val WINDOW_TITLE = "HaiCubeLauncher"
    private const val ACTIVATION_TIMEOUT_MS = 8_000L

    private interface ForegroundApi : Library {
        fun AllowSetForegroundWindow(processId: Int): Boolean
        fun SwitchToThisWindow(window: Pointer, altTab: Boolean)
    }

    private val foregroundApi: ForegroundApi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Native.load("user32", ForegroundApi::class.java)
    }

    /**
     * Returns a guard for the first instance, or null when another HCL process
     * already owns this user's launcher lock.
     */
    fun tryAcquire(store: DesktopStore): SingleInstanceGuard? {
        val lockFile = File(store.root, LOCK_RELATIVE_PATH)
        val pidFile = File(store.root, PID_RELATIVE_PATH)
        lockFile.parentFile?.mkdirs()
        val channel = FileChannel.open(
            lockFile.toPath(),
            StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,
        )
        val lock = try {
            channel.tryLock()
        } catch (_: OverlappingFileLockException) {
            null
        } catch (error: Exception) {
            runCatching { channel.close() }
            throw error
        }
        if (lock == null) {
            runCatching { channel.close() }
            return null
        }
        try {
            Files.writeString(
                pidFile.toPath(),
                currentProcessId(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE,
            )
        } catch (error: Exception) {
            runCatching { lock.release() }
            runCatching { channel.close() }
            throw error
        }
        return SingleInstanceGuard(channel, lock, pidFile)
    }

    /**
     * Waits briefly for the first instance's main window and restores it,
     * raises it above other windows and asks Windows to activate it.
     */
    fun activateExisting(store: DesktopStore, timeoutMillis: Long = ACTIVATION_TIMEOUT_MS): Boolean {
        val deadline = System.nanoTime() + timeoutMillis * 1_000_000L
        while (true) {
            val ownerPid = readOwnerPid(store)
            val window = ownerPid?.let(::findMainWindow)
            if (window != null) {
                runCatching { foregroundApi.AllowSetForegroundWindow(ownerPid) }
                User32.INSTANCE.ShowWindow(window.hwnd, WinUser.SW_RESTORE)
                User32.INSTANCE.BringWindowToTop(window.hwnd)
                val raised = User32.INSTANCE.SetForegroundWindow(window.hwnd)
                if (!raised) {
                    runCatching { foregroundApi.SwitchToThisWindow(window.hwnd.pointer, true) }
                }
                return true
            }
            if (System.nanoTime() >= deadline) return false
            Thread.sleep(100L)
        }
    }

    private data class WindowCandidate(
        val hwnd: WinDef.HWND,
        val title: String,
    )

    private fun readOwnerPid(store: DesktopStore): Int? {
        val pidFile = File(store.root, PID_RELATIVE_PATH)
        return runCatching { pidFile.readText(StandardCharsets.UTF_8).trim().toInt() }
            .getOrNull()
            ?.takeIf { pid ->
                pid > 0 && runCatching {
                    ProcessHandle.of(pid.toLong()).map { it.isAlive }.orElse(false)
                }.getOrDefault(false)
            }
    }

    private fun findMainWindow(processId: Int): WindowCandidate? {
        val candidates = ArrayList<WindowCandidate>()
        runCatching {
            User32.INSTANCE.EnumWindows({ hwnd, _ ->
                if (User32.INSTANCE.IsWindowVisible(hwnd)) {
                    val owner = IntByReference()
                    User32.INSTANCE.GetWindowThreadProcessId(hwnd, owner)
                    if (owner.value == processId) {
                        val title = windowText(hwnd)
                        if (title.isNotBlank()) candidates += WindowCandidate(hwnd, title)
                    }
                }
                true
            }, null)
        }
        return candidates.firstOrNull { it.title == WINDOW_TITLE } ?: candidates.firstOrNull()
    }

    private fun windowText(hwnd: WinDef.HWND): String {
        val buffer = CharArray(128)
        val length = User32.INSTANCE.GetWindowText(hwnd, buffer, buffer.size)
        return if (length > 0) String(buffer, 0, length) else ""
    }

}

private fun currentProcessId(): String = ProcessHandle.current().pid().toString()
