package io.github.osu87.chesspuzzles.ui.analysis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.osu87.chesspuzzles.core.chess.Color
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.engine.Evaluation
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.puzzle.SolutionLine
import io.github.osu87.chesspuzzles.data.engine.AnalysisEngine
import io.github.osu87.chesspuzzles.data.engine.EngineState
import io.github.osu87.chesspuzzles.ui.board.BoardHighlights
import io.github.osu87.chesspuzzles.ui.board.BoardMove
import io.github.osu87.chesspuzzles.ui.board.BoardPosition
import io.github.osu87.chesspuzzles.ui.board.PieceColor
import io.github.osu87.chesspuzzles.ui.board.Square
import io.github.osu87.chesspuzzles.ui.puzzle.toBoard
import io.github.osu87.chesspuzzles.ui.puzzle.toCore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Whether the analysis board has its puzzle. */
enum class AnalysisStatus { LOADING, FAILED, READY }

/**
 * One move in the move list.
 *
 * @property label The move in SAN, with its number before a White move (`12. Nf3`) or before a
 *   Black move that starts the list (`12... Nc6`).
 * @property cursor Where tapping it goes.
 */
data class MoveLabel(val label: String, val cursor: AnalysisCursor, val isCurrent: Boolean)

/** What the engine part of the screen shows. */
sealed interface EngineView {
    /** The engine is starting, or has not said anything about this position yet. */
    data object Thinking : EngineView

    /** The engine is off (the screen is in the background). */
    data object Off : EngineView

    /** The engine could not start or stopped: offer a retry. */
    data class Failed(val reason: EngineState.FailReason) : EngineView

    /**
     * The engine's view of the position on the board.
     *
     * @property evaluation From White's point of view.
     * @property bestLine The best line in numbered SAN (`23. Qh5+ Kg8 24. Qh7#`).
     * @property searching False once the search has reached its limit.
     */
    data class Result(val evaluation: Evaluation, val depth: Int, val bestLine: String, val searching: Boolean) : EngineView

    /** The game is over on the board ([Evaluation.Checkmate] or [Evaluation.Stalemate]): nothing to search. */
    data class GameOver(val result: Evaluation) : EngineView
}

/**
 * Everything the analysis screen draws.
 *
 * @property lineMoves The puzzle's moves, from the opponent's first one.
 * @property sideMoves The player's own moves, empty when there is no side line.
 * @property movableSide The side to move on the board (either side may be moved), or null when the
 *   game is over there.
 */
data class AnalysisUiState(
    val status: AnalysisStatus,
    val boardKey: String?,
    val position: BoardPosition,
    val bottomSide: PieceColor,
    val movableSide: PieceColor?,
    val highlights: BoardHighlights,
    val lineMoves: List<MoveLabel>,
    val sideMoves: List<MoveLabel>,
    val canGoBack: Boolean,
    val canGoForward: Boolean,
    val engine: EngineView,
) {
    val hasSideLine: Boolean get() = sideMoves.isNotEmpty()

    companion object {
        val Loading = AnalysisUiState(
            status = AnalysisStatus.LOADING,
            boardKey = null,
            position = BoardPosition.Empty,
            bottomSide = PieceColor.White,
            movableSide = null,
            highlights = BoardHighlights.None,
            lineMoves = emptyList(),
            sideMoves = emptyList(),
            canGoBack = false,
            canGoForward = false,
            engine = EngineView.Thinking,
        )
    }
}

/**
 * Runs the analysis screen of one finished puzzle: the board steps through the puzzle's line
 * ([AnalysisMoves]), the player may play their own moves from any position, and the [engine]
 * analyses whatever position is shown. Nothing here touches the rating or the recorded attempt.
 *
 * The engine runs only while the screen is on screen: [onScreenStarted] starts it and
 * [onScreenStopped] quits it (so going Home leaves no engine process behind), and it is closed for
 * good when the view model is cleared.
 *
 * @param loadPuzzle The puzzle to analyse; null if it cannot be found.
 * @param engine A new engine for this screen; this view model closes it.
 * @param loadDispatcher Where [loadPuzzle] runs: off the main thread.
 */
class AnalysisViewModel(
    private val loadPuzzle: suspend () -> Puzzle?,
    private val engine: AnalysisEngine,
    loadDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(AnalysisUiState.Loading)
    val state: StateFlow<AnalysisUiState> = _state.asStateFlow()

    private var puzzleId: String? = null
    private var moves: AnalysisMoves? = null
    private var flipped = false
    private var failed = false

    /** Counts moves the board made that were not taken, so the board is handed a fresh position. */
    private var refusals = 0

    /** Whether the engine has had a position yet: the first one starts a new game. */
    private var asked = false

    init {
        viewModelScope.launch {
            val line = try {
                val puzzle = withContext(loadDispatcher) { loadPuzzle() }
                puzzle?.let { puzzleId = it.id; SolutionLine.of(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (line == null) {
                failed = true
            } else {
                // Start where the player started: after the opponent's first move.
                moves = AnalysisMoves(line)
                ask()
            }
            publish()
        }
        viewModelScope.launch { engine.state.collect { publish() } }
    }

    /** The screen is visible: run the engine. */
    fun onScreenStarted() {
        engine.start()
        ask()
    }

    /** The screen is hidden (another screen, or the app in the background): quit the engine. */
    fun onScreenStopped() {
        engine.close()
    }

    /** Starts the engine again after it failed. */
    fun retry() {
        engine.start()
        ask()
    }

    fun back() = step { it.back() }
    fun forward() = step { it.forward() }
    fun first() = step { it.first() }
    fun last() = step { it.last() }
    fun goTo(cursor: AnalysisCursor) = step { it.goTo(cursor) }
    fun backToLine() = step { it.backToLine() }

    fun flip() {
        flipped = !flipped
        publish()
    }

    /** The squares the piece on [from] may go to. */
    fun legalDestinations(from: Square): Set<Square> {
        val position = moves?.position ?: return emptySet()
        return position.legalDestinations(from.toCore()).mapTo(HashSet()) { it.toBoard() }
    }

    fun isPromotion(from: Square, to: Square): Boolean =
        moves?.position?.isPromotion(from.toCore(), to.toCore()) ?: false

    /** The player moved a piece on the board. */
    fun onMove(move: BoardMove) {
        val current = moves ?: return
        val next = current.play(move.toCore())
        if (next == current) {
            // Not legal after all: give the board its position back.
            refusals++
            publish()
            return
        }
        moves = next
        ask()
        publish()
    }

    private fun step(change: (AnalysisMoves) -> AnalysisMoves) {
        val current = moves ?: return
        val next = change(current)
        if (next == current) return
        moves = next
        ask()
        publish()
    }

    /** Asks the engine about the position on the board. */
    private fun ask() {
        val position = moves?.position ?: return
        if (position.legalMoves.isEmpty()) {
            // Checkmate or stalemate: the screen shows the result, and there is nothing to search.
            engine.stop()
            return
        }
        engine.analyse(position, newGame = !asked)
        asked = true
    }

    override fun onCleared() {
        engine.close()
    }

    private fun publish() {
        val current = moves
        if (current == null) {
            _state.value = AnalysisUiState.Loading.copy(status = if (failed) AnalysisStatus.FAILED else AnalysisStatus.LOADING)
            return
        }
        val position = current.position
        val solver = current.line.solverColor.toBoard()
        _state.value = AnalysisUiState(
            status = AnalysisStatus.READY,
            boardKey = "$puzzleId#$refusals",
            position = position.toBoard(),
            bottomSide = if (flipped) solver.opposite else solver,
            movableSide = if (position.legalMoves.isEmpty()) null else position.sideToMove.toBoard(),
            highlights = BoardHighlights(
                lastMove = current.lastMove?.toBoard(),
                check = position.checkedKingSquare?.toBoard(),
            ),
            lineMoves = labels(
                current.line.positions[0],
                current.line.sans,
            ) { i -> AnalysisCursor.mainLine(i + 1) }.markCurrent(current.cursor),
            sideMoves = current.sideLine?.let { side ->
                labels(current.line.positions[side.branch], side.moves.map { it.san }) { i ->
                    AnalysisCursor.sideLine(i)
                }.markCurrent(current.cursor)
            } ?: emptyList(),
            canGoBack = current.canGoBack,
            canGoForward = current.canGoForward,
            engine = engineView(position, engine.state.value),
        )
    }

    private fun engineView(position: Position, engineState: EngineState): EngineView {
        when {
            position.isCheckmate -> return EngineView.GameOver(Evaluation.Checkmate(position.sideToMove.opposite))
            position.isStalemate -> return EngineView.GameOver(Evaluation.Stalemate)
        }
        return when (engineState) {
            EngineState.Off -> EngineView.Off
            EngineState.Starting -> EngineView.Thinking
            is EngineState.Failed -> EngineView.Failed(engineState.reason)
            is EngineState.Running -> {
                val analysis = engineState.analysis
                val best = analysis?.best
                if (analysis == null || best == null || analysis.position.fen != position.fen) {
                    EngineView.Thinking
                } else {
                    EngineView.Result(best.evaluation, best.depth, best.san, engineState.searching)
                }
            }
        }
    }

    companion object {
        /**
         * [sans] as move labels, played from [start]: a number before each White move, and
         * `N...` before a Black move that comes first.
         */
        fun labels(start: Position, sans: List<String>, cursorOf: (Int) -> AnalysisCursor): List<MoveLabel> {
            var number = start.fullMoveNumber
            var side = start.sideToMove
            return sans.mapIndexed { i, san ->
                val label = when {
                    side == Color.WHITE -> "$number. $san"
                    i == 0 -> "$number... $san"
                    else -> san
                }
                if (side == Color.BLACK) number++
                side = side.opposite
                MoveLabel(label, cursorOf(i), isCurrent = false)
            }
        }

        private fun List<MoveLabel>.markCurrent(cursor: AnalysisCursor) =
            map { if (it.cursor == cursor) it.copy(isCurrent = true) else it }
    }
}
