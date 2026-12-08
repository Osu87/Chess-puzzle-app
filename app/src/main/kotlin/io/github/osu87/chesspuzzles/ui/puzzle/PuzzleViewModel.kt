package io.github.osu87.chesspuzzles.ui.puzzle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.osu87.chesspuzzles.core.puzzle.MoveOutcome
import io.github.osu87.chesspuzzles.core.puzzle.PuzzlePhase
import io.github.osu87.chesspuzzles.core.puzzle.PuzzleSession
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleSupplier
import io.github.osu87.chesspuzzles.ui.board.BoardHighlights
import io.github.osu87.chesspuzzles.ui.board.BoardMove
import io.github.osu87.chesspuzzles.ui.board.BoardPosition
import io.github.osu87.chesspuzzles.ui.board.PieceColor
import io.github.osu87.chesspuzzles.ui.board.Square
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the line of text above the board says. */
enum class PuzzleStatus {
    /** A puzzle is being picked and loaded. */
    LOADING,

    /** The puzzle is on screen and the opponent's first move is about to come. */
    OPPONENT_FIRST,

    /** The player is to find the move. */
    YOUR_TURN,

    /** The player's last move was right and the puzzle goes on. */
    CORRECT,

    /** The player's last move was wrong: it is shown, then taken back, and the player tries again. */
    WRONG,

    /** The puzzle is solved. */
    SOLVED,

    /** Every puzzle has been seen. */
    NO_PUZZLES,

    /** The puzzle could not be loaded. */
    FAILED,
}

/**
 * Everything the puzzle screen draws.
 *
 * @property boardKey Keys the board, so that a new puzzle appears without sliding pieces. Null
 *   while there is no puzzle.
 * @property solverSide The side the player has.
 * @property bottomSide The side at the bottom: the solver's, unless the player flipped the board.
 * @property movableSide The side the player may move now, or null while the board is locked.
 * @property puzzleRating The puzzle's rating, shown once it is solved; otherwise null.
 */
data class PuzzleUiState(
    val status: PuzzleStatus,
    val boardKey: String?,
    val position: BoardPosition,
    val solverSide: PieceColor,
    val bottomSide: PieceColor,
    val movableSide: PieceColor?,
    val highlights: BoardHighlights,
    val puzzleRating: Int?,
) {
    companion object {
        val Loading = PuzzleUiState(
            status = PuzzleStatus.LOADING,
            boardKey = null,
            position = BoardPosition.Empty,
            solverSide = PieceColor.White,
            bottomSide = PieceColor.White,
            movableSide = null,
            highlights = BoardHighlights.None,
            puzzleRating = null,
        )
    }
}

/**
 * Runs the puzzle screen: picks a puzzle, plays the opponent's moves after the pauses in
 * [PuzzleTimings], checks the player's moves with [PuzzleSession] and takes wrong ones back. It
 * lives across rotation; the pending step carries on meanwhile.
 *
 * Room for v0.2.0: the hint and show-solution buttons call [PuzzleSession.hint] and
 * [PuzzleSession.showSolution] and then [publish]; the result for the rating is recorded in
 * [onResultDecided].
 *
 * @param supplier Where puzzles come from.
 * @param loadDispatcher Where [supplier] runs: off the main thread.
 */
class PuzzleViewModel(
    private val supplier: PuzzleSupplier,
    private val timings: PuzzleTimings = PuzzleTimings.Default,
    private val loadDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(PuzzleUiState.Loading)
    val state: StateFlow<PuzzleUiState> = _state.asStateFlow()

    private var session: PuzzleSession? = null

    /** What the player's last move was, for the text and the mark on its square. */
    private var feedback: MoveOutcome? = null

    private var flipped = false

    /** Loading a puzzle, or the next timed step (an opponent's move, taking a wrong move back). */
    private var pending: Job? = null

    /** Counts refused moves, so that the board, which waits for a new position, is given one. */
    private var refusals = 0

    init {
        nextPuzzle()
    }

    /** Leaves this puzzle and loads another. */
    fun nextPuzzle() {
        pending?.cancel()
        session = null
        feedback = null
        refusals = 0
        _state.value = PuzzleUiState.Loading.copy(bottomSide = _state.value.bottomSide)
        pending = viewModelScope.launch {
            val puzzle = try {
                withContext(loadDispatcher) { supplier.next() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = PuzzleUiState.Loading.copy(status = PuzzleStatus.FAILED)
                return@launch
            }
            if (puzzle == null) {
                _state.value = PuzzleUiState.Loading.copy(status = PuzzleStatus.NO_PUZZLES)
                return@launch
            }
            val newSession = PuzzleSession(puzzle)
            session = newSession
            flipped = false
            publish()
            delay(timings.firstMoveMillis)
            newSession.playOpponentMove()
            publish()
        }
    }

    /** Turns the board round. */
    fun flip() {
        flipped = !flipped
        publish()
    }

    /** The squares the piece on [from] may go to now. */
    fun legalDestinations(from: Square): Set<Square> {
        val current = session?.state ?: return emptySet()
        if (current.phase != PuzzlePhase.PLAYER_TO_MOVE) return emptySet()
        return current.position.legalDestinations(from.toCore()).mapTo(HashSet()) { it.toBoard() }
    }

    fun isPromotion(from: Square, to: Square): Boolean =
        session?.state?.position?.isPromotion(from.toCore(), to.toCore()) ?: false

    /** The player made [move] on the board. */
    fun onMove(move: BoardMove) {
        val current = session ?: return
        val resultBefore = current.state.result
        val outcome = current.tryMove(move.toCore())
        if (outcome != MoveOutcome.REFUSED) feedback = outcome
        publish(refused = outcome == MoveOutcome.REFUSED)
        if (resultBefore == null && current.state.result != null) onResultDecided(current)

        when (outcome) {
            MoveOutcome.WRONG -> later(timings.wrongMoveMillis) { current.takeBackWrongMove() }
            MoveOutcome.CORRECT -> later(timings.replyMillis) { current.playOpponentMove() }
            MoveOutcome.SOLVED, MoveOutcome.REFUSED -> Unit
        }
    }

    /** The result for the rating has just been decided. v0.2.0 records it here. */
    private fun onResultDecided(@Suppress("UNUSED_PARAMETER") session: PuzzleSession) = Unit

    private fun later(millis: Long, step: () -> Unit) {
        pending?.cancel()
        pending = viewModelScope.launch {
            delay(millis)
            step()
            publish()
        }
    }

    /** Draws the session's state. */
    private fun publish(refused: Boolean = false) {
        val current = session ?: return
        if (refused) refusals++
        val puzzleState = current.state
        val solver = current.solverColor.toBoard()
        val lastTo = puzzleState.lastMove?.to?.toBoard()
        val status = when {
            puzzleState.phase == PuzzlePhase.FINISHED -> PuzzleStatus.SOLVED
            puzzleState.phase == PuzzlePhase.WRONG_MOVE_SHOWN -> PuzzleStatus.WRONG
            puzzleState.movesPlayed == 0 -> PuzzleStatus.OPPONENT_FIRST
            feedback == MoveOutcome.CORRECT -> PuzzleStatus.CORRECT
            feedback == MoveOutcome.WRONG -> PuzzleStatus.WRONG
            else -> PuzzleStatus.YOUR_TURN
        }
        val playerJustMoved = puzzleState.phase == PuzzlePhase.FINISHED ||
            (puzzleState.phase == PuzzlePhase.OPPONENT_TO_MOVE && puzzleState.movesPlayed > 0)
        _state.value = PuzzleUiState(
            status = status,
            boardKey = "${current.puzzle.id}#$refusals",
            position = puzzleState.position.toBoard(),
            solverSide = solver,
            bottomSide = if (flipped) solver.opposite else solver,
            movableSide = if (puzzleState.phase == PuzzlePhase.PLAYER_TO_MOVE) solver else null,
            highlights = BoardHighlights(
                lastMove = puzzleState.lastMove?.toBoard(),
                check = puzzleState.position.checkedKingSquare?.toBoard(),
                hint = puzzleState.hintSquare?.toBoard(),
                wrongMove = if (puzzleState.phase == PuzzlePhase.WRONG_MOVE_SHOWN) lastTo else null,
                correctMove = if (playerJustMoved) lastTo else null,
            ),
            puzzleRating = if (puzzleState.isFinished) current.puzzle.rating else null,
        )
    }
}
