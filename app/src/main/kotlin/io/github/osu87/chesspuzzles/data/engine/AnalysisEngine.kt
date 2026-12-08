package io.github.osu87.chesspuzzles.data.engine

import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.engine.Analysis
import kotlinx.coroutines.flow.StateFlow

/**
 * The analysis engine as the analysis screen sees it: [StockfishEngine] in the app, a fake in
 * tests. Every method returns at once (the work happens on the engine's own thread) and may be
 * called from the main thread.
 */
interface AnalysisEngine {

    /** Whether the engine runs, and what it has found about the position last asked for. */
    val state: StateFlow<EngineState>

    /**
     * Starts the engine process, unless it is already running or starting. After [EngineState.Failed]
     * this is the retry: the position last asked for is analysed again.
     */
    fun start()

    /**
     * Analyses [position] instead of whatever was being analysed (also before [start]: it is then
     * analysed once the engine is ready). A position with no legal move (checkmate or stalemate) is
     * not sent: there is nothing to search.
     *
     * @param newGame The position is unrelated to the one before (clears the engine's hash).
     */
    fun analyse(position: Position, newGame: Boolean = false)

    /** Stops the search, keeping the engine running. */
    fun stop()

    /**
     * Quits the engine and makes sure its process ends: `quit`, a short wait, then kill. The state
     * becomes [EngineState.Off]; [start] starts a new process.
     */
    fun close()
}

/** What the engine is doing. */
sealed interface EngineState {

    /** Not running: not started yet, or closed. */
    data object Off : EngineState

    /** The process is starting or doing the UCI handshake. */
    data object Starting : EngineState

    /**
     * Ready. [analysis] is about the position last asked for: null until the first result, and
     * cleared when another position is asked for. [searching] is false once the search has ended
     * (it is bounded) or was stopped.
     */
    data class Running(val analysis: Analysis?, val searching: Boolean) : EngineState

    /** The engine could not start, or its process ended unexpectedly. [AnalysisEngine.start] retries. */
    data class Failed(val reason: FailReason) : EngineState

    enum class FailReason {
        /** The program could not be started. */
        CANNOT_START,

        /** The process exited or was killed while it should have been running. */
        STOPPED_UNEXPECTEDLY,
    }
}
