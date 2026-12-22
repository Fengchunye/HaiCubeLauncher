package top.haicube.hcl.desktop.game

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks the Minecraft processes started by this launcher session.
 *
 * Several instances may run at the same time while the home screen stays
 * visible. The tracker drives the home screen's stop-all button and remembers
 * which exits were requested so a stopped game is not reported as a crash.
 */
internal class RunningGameTracker {
    private data class ActiveGame(val name: String, val process: Process)

    private val games = ConcurrentHashMap<Long, ActiveGame>()
    private val requestedStops = ConcurrentHashMap.newKeySet<Long>()
    private val _count = MutableStateFlow(0)

    val count: StateFlow<Int> = _count.asStateFlow()

    /** Starts tracking a process returned by [GameLauncher.launch]. */
    fun register(process: Process, name: String) {
        games[process.pid()] = ActiveGame(name, process)
        publish()
    }

    /**
     * Stops tracking an exited process. Returns true when this exit was
     * requested through [stopAll].
     */
    fun markExited(process: Process): Boolean {
        val pid = process.pid()
        val requested = requestedStops.remove(pid)
        games.remove(pid)
        publish()
        return requested
    }

    /**
     * Forcibly terminates every tracked game process and its child processes.
     * Returns the number of game processes that were still tracked.
     */
    fun stopAll(): Int {
        val active = games.toList()
        for ((pid, game) in active) {
            requestedStops.add(pid)
            terminateTree(game.process)
        }
        return active.size
    }

    private fun publish() {
        _count.value = games.size
    }

    private fun terminateTree(process: Process) {
        val descendants = runCatching {
            process.toHandle().descendants().toList()
        }.getOrDefault(emptyList())
        // Kill children first so a helper process cannot keep the game alive.
        descendants.asReversed().forEach { handle ->
            runCatching { handle.destroyForcibly() }
        }
        runCatching { process.destroyForcibly() }
    }
}
