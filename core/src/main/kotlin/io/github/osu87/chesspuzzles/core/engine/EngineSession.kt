package io.github.osu87.chesspuzzles.core.engine

import io.github.osu87.chesspuzzles.core.chess.Position
import java.util.TreeMap

/**
 * The engine settings the app controls. Only options the engine lists in its `uci` answer are
 * sent, and spin values are clamped to the engine's min and max.
 *
 * @property hashMb Transposition table size in MiB (`Hash`).
 * @property multiPv How many lines to analyse (`MultiPV`).
 * @property showWdl Ask for win/draw/loss chances (`UCI_ShowWDL`), shown as [AnalysisLine.wdl].
 */
data class EngineOptions(
    val threads: Int = 1,
    val hashMb: Int = 16,
    val multiPv: Int = 1,
    val showWdl: Boolean = false,
) {
    internal fun values(): Map<String, String> = linkedMapOf(
        "Threads" to threads.toString(),
        "Hash" to hashMb.toString(),
        "MultiPV" to multiPv.toString(),
        "UCI_ShowWDL" to showWdl.toString(),
    )
}

/**
 * A position to analyse.
 *
 * @property newGame Send `ucinewgame` first, which clears the engine's hash: use it for a position
 *   unrelated to the previous one (a new puzzle), not when stepping through moves.
 */
data class AnalysisRequest(
    val position: Position,
    val limit: SearchLimit = SearchLimit.Infinite,
    val newGame: Boolean = false,
)

/** Something the screen may want to show or react to. */
sealed interface EngineEvent {

    /** The handshake is done; requests now go to the engine. [engineName] is from `id name`. */
    data class Ready(val engineName: String?) : EngineEvent

    /** New analysis of the current request's position, after each scored `info` line. */
    data class Update(val analysis: Analysis) : EngineEvent

    /**
     * The search of the current request is over, with its `bestmove` in [Analysis.bestMove].
     * [stopped] is true when it ended because of [EngineSession.stop] (always the case for
     * [SearchLimit.Infinite]). A search that was replaced by a newer request gets no Finished.
     */
    data class Finished(val analysis: Analysis, val stopped: Boolean) : EngineEvent

    /**
     * The engine's output ended: the process has exited. [expected] is true after
     * [EngineSession.shutDown]; otherwise it crashed or was killed, and [interrupted] is the request
     * it was working on or about to work on (null if none). To restart, start a new process and
     * call [EngineSession.start], then [EngineSession.analyse] again.
     */
    data class Exited(val expected: Boolean, val interrupted: AnalysisRequest?) : EngineEvent
}

/**
 * What a call to [EngineSession] asks the caller to do: write each of [commands] to the engine's
 * stdin (in order, each followed by `\n`), and show [events].
 */
data class EngineOutput(val commands: List<String>, val events: List<EngineEvent>) {
    companion object {
        val NONE = EngineOutput(emptyList(), emptyList())
    }
}

/**
 * The UCI protocol with a running engine, without any I/O ("sans-IO"): the caller owns the
 * process and its threads, feeds in every line the engine prints ([onLine]), the end of its output
 * ([onEndOfStream]) and every wish of the app ([start], [setOptions], [analyse], [stop],
 * [shutDown]). Each call returns the lines to send and the events to show.
 *
 * It guarantees:
 * - the handshake `uci` → `uciok` → options → `isready` → `readyok` before any search;
 * - one search at a time: a new request during a search sends `stop`, waits for that search's
 *   `bestmove`, and only then sends the new `position` and `go`, so `info` lines of an old search
 *   are never reported for a new position. Requests that arrive while waiting (during the
 *   handshake or a stop) collapse to the latest;
 * - option changes during a search stop it and restart it with the new options;
 * - only FENs of a [Position] are sent, so Stockfish never sees a bad FEN or illegal move.
 *
 * Not thread-safe: call it from one thread, or under one lock (for example the stdout reader
 * thread and the UI both call it inside `synchronized(session)`), and write the returned commands
 * before releasing the lock so they reach the engine in order.
 *
 * Example (the Android side, with `send` writing a line to the process's stdin):
 * ```
 * val session = EngineSession(EngineOptions(threads = 2, hashMb = 64, multiPv = 3))
 * fun handle(out: EngineOutput) { out.commands.forEach(::send); out.events.forEach(::show) }
 *
 * handle(session.start())                        // after starting the process
 * handle(session.analyse(AnalysisRequest(position, newGame = true)))
 * // reader thread:   for each stdout line: handle(session.onLine(line))
 * //                  at end of stream:     handle(session.onEndOfStream())
 * handle(session.analyse(AnalysisRequest(position.play(move))))   // player steps a move
 * handle(session.stop())                         // analysis screen paused
 * handle(session.shutDown())                     // screen closed; then wait for the process to end
 * ```
 */
class EngineSession(options: EngineOptions = EngineOptions()) {

    /** Where the conversation is. */
    enum class State {
        /** [start] not called yet. */
        NOT_STARTED,

        /** Waiting for `uciok` or `readyok`. */
        STARTING,

        /** Ready, no search running. */
        IDLE,

        /** A `go` was sent and its `bestmove` has not come. */
        SEARCHING,

        /** `stop` was sent; waiting for the `bestmove` that ends the search. */
        STOPPING,

        /** `quit` was sent; waiting for the end of output. */
        SHUTTING_DOWN,

        /** The output has ended. [start] may be called again for a new process. */
        EXITED,
    }

    var state: State = State.NOT_STARTED
        private set

    /** The settings wanted; the engine gets them when it is not searching. */
    var options: EngineOptions = options
        private set

    /** The engine's `id name`, once the handshake has reached `uciok`. */
    var engineName: String? = null
        private set

    /** The options the engine listed in its `uci` answer, by name. */
    val engineOptions: Map<String, UciMessage.Option> get() = declared

    private val declared = LinkedHashMap<String, UciMessage.Option>()
    private val sent = HashMap<String, String>()
    private var uciOk = false
    private var current: Search? = null
    private var pending: AnalysisRequest? = null

    /**
     * Begins the handshake with a newly started engine process.
     *
     * @throws IllegalStateException unless the state is [State.NOT_STARTED] or [State.EXITED].
     */
    fun start(): EngineOutput {
        check(state == State.NOT_STARTED || state == State.EXITED) { "Already started: $state" }
        state = State.STARTING
        engineName = null
        declared.clear()
        sent.clear()
        uciOk = false
        current = null
        return EngineOutput(listOf(UciCommands.UCI), emptyList())
    }

    /** Changes the settings. A running search is stopped and restarted with them. */
    fun setOptions(newOptions: EngineOptions): EngineOutput {
        options = newOptions
        return when (state) {
            State.IDLE -> EngineOutput(optionCommands(), emptyList())
            State.STARTING -> if (uciOk) EngineOutput(optionCommands(), emptyList()) else EngineOutput.NONE
            State.SEARCHING -> {
                if (wantedOptionValues().all { (name, value) -> sent[name] == value }) {
                    EngineOutput.NONE
                } else {
                    pending = current?.request
                    state = State.STOPPING
                    EngineOutput(listOf(UciCommands.STOP), emptyList())
                }
            }
            // Sent when the stop has finished.
            else -> EngineOutput.NONE
        }
    }

    /** Analyses [request]'s position, replacing whatever was being analysed. */
    fun analyse(request: AnalysisRequest): EngineOutput = when (state) {
        State.IDLE -> EngineOutput(launch(request), emptyList())
        State.SEARCHING -> {
            pending = request
            state = State.STOPPING
            EngineOutput(listOf(UciCommands.STOP), emptyList())
        }
        State.NOT_STARTED, State.STARTING, State.STOPPING, State.EXITED -> {
            pending = request
            EngineOutput.NONE
        }
        State.SHUTTING_DOWN -> EngineOutput.NONE
    }

    /**
     * Stops the analysis. The search's last analysis arrives as [EngineEvent.Finished] with
     * `stopped = true`. Does nothing when no search is running; drops a request still waiting.
     */
    fun stop(): EngineOutput {
        pending = null
        if (state != State.SEARCHING) return EngineOutput.NONE
        state = State.STOPPING
        return EngineOutput(listOf(UciCommands.STOP), emptyList())
    }

    /** Asks the engine to exit (`quit`). The caller then waits for the end of its output. */
    fun shutDown(): EngineOutput {
        pending = null
        if (state == State.NOT_STARTED || state == State.EXITED || state == State.SHUTTING_DOWN) {
            return EngineOutput.NONE
        }
        state = State.SHUTTING_DOWN
        return EngineOutput(listOf(UciCommands.QUIT), emptyList())
    }

    /** One line the engine printed (without the line break). Lines that mean nothing here are ignored. */
    fun onLine(line: String): EngineOutput {
        val message = UciMessage.parse(line) ?: return EngineOutput.NONE
        return when (state) {
            State.STARTING -> onHandshake(message)
            State.SEARCHING, State.STOPPING -> onSearch(message)
            else -> EngineOutput.NONE
        }
    }

    /** The engine's output has ended, which means its process has exited. */
    fun onEndOfStream(): EngineOutput {
        if (state == State.NOT_STARTED || state == State.EXITED) return EngineOutput.NONE
        val expected = state == State.SHUTTING_DOWN
        val interrupted = if (expected) null else pending ?: current?.request
        state = State.EXITED
        current = null
        pending = null
        return EngineOutput(emptyList(), listOf(EngineEvent.Exited(expected, interrupted)))
    }

    private fun onHandshake(message: UciMessage): EngineOutput {
        when (message) {
            is UciMessage.Id -> if (message.key == "name" && !uciOk) engineName = message.value
            is UciMessage.Option -> if (!uciOk) declared[message.name] = message
            UciMessage.UciOk -> if (!uciOk) {
                uciOk = true
                return EngineOutput(optionCommands() + UciCommands.IS_READY, emptyList())
            }
            UciMessage.ReadyOk -> if (uciOk) {
                val ready = EngineEvent.Ready(engineName)
                val request = pending
                pending = null
                if (request == null) {
                    state = State.IDLE
                    return EngineOutput(emptyList(), listOf(ready))
                }
                return EngineOutput(launch(request), listOf(ready))
            }
            else -> {}
        }
        return EngineOutput.NONE
    }

    private fun onSearch(message: UciMessage): EngineOutput {
        val search = checkNotNull(current)
        when (message) {
            is UciMessage.Info -> {
                // While stopping, the search is being thrown away or finished: nothing new to show.
                if (state == State.STOPPING) return EngineOutput.NONE
                if (!search.add(message)) return EngineOutput.NONE
                return EngineOutput(emptyList(), listOf(EngineEvent.Update(search.analysis())))
            }
            is UciMessage.BestMove -> {
                val position = search.request.position
                val best = message.move?.takeIf { position.isLegal(it) }
                val events = ArrayList<EngineEvent>(1)
                val wasStopping = state == State.STOPPING
                val next = pending
                pending = null
                current = null
                if (next == null) {
                    events += EngineEvent.Finished(search.analysis().copy(bestMove = best), stopped = wasStopping)
                    state = State.IDLE
                    return EngineOutput(optionCommands(), events)
                }
                return EngineOutput(launch(next), events)
            }
            else -> return EngineOutput.NONE
        }
    }

    /** The commands that start [request]; the engine must not be searching. */
    private fun launch(request: AnalysisRequest): List<String> {
        val commands = optionCommands().toMutableList()
        if (request.newGame) commands += UciCommands.UCI_NEW_GAME
        commands += UciCommands.position(request.position)
        commands += UciCommands.go(request.limit)
        current = Search(request)
        state = State.SEARCHING
        return commands
    }

    /** The option values to send for the wanted [options], limited to what the engine has. */
    private fun wantedOptionValues(): Map<String, String> {
        val wanted = LinkedHashMap<String, String>()
        for ((name, value) in options.values()) {
            val option = declared[name] ?: continue
            wanted[name] = when (option.type) {
                UciMessage.OptionType.SPIN -> {
                    var number = value.toLong()
                    option.min?.let { number = maxOf(number, it) }
                    option.max?.let { number = minOf(number, it) }
                    number.toString()
                }
                else -> value
            }
        }
        return wanted
    }

    /** `setoption` for each wanted value the engine does not have yet, and remembers them as sent. */
    private fun optionCommands(): List<String> {
        val commands = ArrayList<String>()
        for ((name, value) in wantedOptionValues()) {
            if (sent[name] == value) continue
            commands += UciCommands.setOption(name, value)
            sent[name] = value
        }
        return commands
    }

    /** The lines reported so far for one `go`. */
    private class Search(val request: AnalysisRequest) {
        private val lines = TreeMap<Int, AnalysisLine>()
        private var selDepth: Int? = null
        private var nodes: Long? = null
        private var nps: Long? = null
        private var timeMs: Long? = null

        /** Records [info]; false when it has no score and so changes nothing on screen. */
        fun add(info: UciMessage.Info): Boolean {
            val line = AnalysisLine.of(info, request.position) ?: return false
            lines[line.rank] = line
            info.selDepth?.let { selDepth = it }
            info.nodes?.let { nodes = it }
            info.nps?.let { nps = it }
            info.timeMs?.let { timeMs = it }
            return true
        }

        fun analysis(): Analysis = Analysis(request.position, lines.values.toList(), selDepth, nodes, nps, timeMs)
    }
}
