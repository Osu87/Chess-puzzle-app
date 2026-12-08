package io.github.osu87.chesspuzzles.data.engine

import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.engine.AnalysisRequest
import io.github.osu87.chesspuzzles.core.engine.EngineEvent
import io.github.osu87.chesspuzzles.core.engine.EngineOptions
import io.github.osu87.chesspuzzles.core.engine.EngineOutput
import io.github.osu87.chesspuzzles.core.engine.EngineSession
import io.github.osu87.chesspuzzles.core.engine.SearchLimit
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Android side of the engine: owns one engine process at a time and talks UCI to it through
 * :core's sans-IO [EngineSession], which decides every line to send.
 *
 * **Threads.** Each process gets one reader thread, which starts the process (so the caller never
 * waits for it), then feeds every line the engine prints to the session until the output ends.
 * Every call into the session, and the writing of the commands it returns, happens under one lock,
 * so commands reach the engine in the order the session gave them. The public methods return at
 * once and may be called from the main thread: they only write a few short lines to a pipe.
 *
 * **Searches.** Every search is bounded by [limit], so an engine left running stops by itself. A
 * new position stops the running search and waits for its `bestmove` before sending the new
 * `position` (the session does this). Positions come only from [Position] (a valid FEN), and one
 * with no legal move is never sent: Stockfish 19 exits on a bad position.
 *
 * **Ending.** [close] sends `quit`, closes the engine's input, waits up to [quitTimeoutMillis] for
 * the process to exit and then kills it, on a background thread. If the process dies on its own the
 * state becomes [EngineState.Failed]; [start] starts a new one and asks again for the last position.
 *
 * Nothing here needs Android: the JVM tests run it against a fake [EngineProcess].
 *
 * @param processFactory Starts the engine program ([StockfishProcessFactory] in the app).
 * @param options Threads, hash and lines; see [DEFAULT_OPTIONS].
 * @param limit How long each search runs.
 * @param startThread Runs a background task on a new thread (tests may name or track them).
 */
class StockfishEngine(
    private val processFactory: EngineProcessFactory,
    options: EngineOptions = DEFAULT_OPTIONS,
    private val limit: SearchLimit = DEFAULT_LIMIT,
    private val quitTimeoutMillis: Long = QUIT_TIMEOUT_MILLIS,
    private val startThread: (name: String, task: () -> Unit) -> Unit = ::daemonThread,
) : AnalysisEngine {

    private val options: EngineOptions = options.copy(
        threads = options.threads.coerceIn(1, MAX_THREADS),
        hashMb = options.hashMb.coerceIn(1, MAX_HASH_MB),
    )

    private val lock = Any()

    private val _state = MutableStateFlow<EngineState>(EngineState.Off)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    // Everything below is guarded by [lock].

    /** Counts processes started and closed: a reader thread whose number is old is ignored. */
    private var generation = 0
    private var session = EngineSession(this.options)
    private var process: EngineProcess? = null

    /** The last position asked for (null after [stop]); analysed again after a restart. */
    private var wanted: AnalysisRequest? = null

    override fun start() {
        val number = synchronized(lock) {
            when (_state.value) {
                EngineState.Starting, is EngineState.Running -> return
                EngineState.Off, is EngineState.Failed -> Unit
            }
            _state.value = EngineState.Starting
            ++generation
        }
        startThread("stockfish-$number") { run(number) }
    }

    override fun analyse(position: Position, newGame: Boolean) {
        synchronized(lock) {
            if (position.legalMoves.isEmpty()) {
                // Checkmate or stalemate: nothing to search, and the screen shows the result.
                wanted = null
                handle(session.stop())
                (_state.value as? EngineState.Running)?.let { _state.value = EngineState.Running(null, searching = false) }
                return
            }
            val request = AnalysisRequest(position, limit, newGame)
            wanted = request
            if (process != null) handle(session.analyse(request))
            if (_state.value is EngineState.Running) _state.value = EngineState.Running(null, searching = true)
        }
    }

    override fun stop() {
        synchronized(lock) {
            wanted = null
            handle(session.stop())
        }
    }

    override fun close() {
        val closing = synchronized(lock) {
            generation++
            wanted = null
            _state.value = EngineState.Off
            val running = process ?: return
            process = null
            handle(session.shutDown(), running)
            running
        }
        startThread("stockfish-quit") { finish(closing) }
    }

    /** The reader thread of process number [number]: starts it, then reads until its output ends. */
    private fun run(number: Int) {
        val started = try {
            processFactory.start()
        } catch (e: Exception) {
            synchronized(lock) {
                if (number == generation) _state.value = EngineState.Failed(EngineState.FailReason.CANNOT_START)
            }
            return
        }
        synchronized(lock) {
            if (number != generation) {
                // Closed while it was starting.
                started.destroy()
                return
            }
            process = started
            session = EngineSession(options)
            handle(session.start())
            wanted?.let { handle(session.analyse(it)) }
        }
        try {
            while (true) {
                val line = started.readLine() ?: break
                synchronized(lock) {
                    // Keep draining a closed engine's output so that it never blocks on a full pipe.
                    if (number == generation) handle(session.onLine(line))
                }
            }
        } catch (_: IOException) {
            // The pipe broke: the process is gone, as at the end of its output.
        }
        val unexpected = synchronized(lock) {
            if (number != generation) return@synchronized false
            process = null
            handle(session.onEndOfStream(), started)
            true
        }
        if (unexpected) finish(started)
    }

    /** Waits a little for [ended] to exit by itself, then kills it. */
    private fun finish(ended: EngineProcess) {
        ended.closeInput()
        if (!ended.waitFor(quitTimeoutMillis)) {
            ended.destroy()
            ended.waitFor(quitTimeoutMillis)
        }
    }

    /** Sends [output]'s commands to [target] and shows its events. Call under [lock]. */
    private fun handle(output: EngineOutput, target: EngineProcess? = process) {
        if (target != null) {
            for (command in output.commands) {
                try {
                    target.writeLine(command)
                } catch (_: IOException) {
                    // The process has died; its reader sees the end of its output and reports it.
                    break
                }
            }
        }
        for (event in output.events) show(event)
    }

    private fun show(event: EngineEvent) {
        val wantedFen = wanted?.position?.fen
        when (event) {
            is EngineEvent.Ready -> if (_state.value !is EngineState.Running) {
                _state.value = EngineState.Running(null, searching = session.state == EngineSession.State.SEARCHING)
            }
            // Only results for the position last asked for: never an old one's.
            is EngineEvent.Update -> if (event.analysis.position.fen == wantedFen) {
                _state.value = EngineState.Running(event.analysis, searching = true)
            }
            is EngineEvent.Finished -> if (event.analysis.position.fen == wantedFen) {
                _state.value = EngineState.Running(event.analysis, searching = false)
            } else if (_state.value is EngineState.Running) {
                _state.value = (_state.value as EngineState.Running).copy(searching = false)
            }
            is EngineEvent.Exited -> if (!event.expected) {
                _state.value = EngineState.Failed(EngineState.FailReason.STOPPED_UNEXPECTEDLY)
            }
        }
    }

    companion object {
        /** **Decided**: two threads, 64 MB of hash, the best line only. */
        val DEFAULT_OPTIONS = EngineOptions(threads = 2, hashMb = 64, multiPv = 1)

        /** **Decided**: each search stops at depth 22, about 4 seconds on the emulator. */
        val DEFAULT_LIMIT: SearchLimit = SearchLimit.Depth(22)

        /** Never more, whatever the options say: the phone has other things to do. */
        const val MAX_THREADS = 4
        const val MAX_HASH_MB = 128

        const val QUIT_TIMEOUT_MILLIS = 1_000L
    }
}

private fun daemonThread(name: String, task: () -> Unit) {
    Thread(task, name).apply { isDaemon = true }.start()
}
