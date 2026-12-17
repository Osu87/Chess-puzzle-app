package io.github.osu87.chesspuzzles.ui.puzzle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.puzzle.MoveOutcome
import io.github.osu87.chesspuzzles.core.puzzle.PuzzlePhase
import io.github.osu87.chesspuzzles.core.puzzle.PuzzleSession
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.data.progress.AttemptFinish
import io.github.osu87.chesspuzzles.data.progress.AttemptRecorder
import io.github.osu87.chesspuzzles.data.progress.DecidedResult
import io.github.osu87.chesspuzzles.data.progress.RecordedResult
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleSupplier
import io.github.osu87.chesspuzzles.ui.board.BoardHighlights
import io.github.osu87.chesspuzzles.ui.board.BoardMove
import io.github.osu87.chesspuzzles.ui.board.BoardPosition
import io.github.osu87.chesspuzzles.ui.board.PieceColor
import io.github.osu87.chesspuzzles.ui.board.Square
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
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

    /** The player is to move, and a hint highlights the piece to move. */
    HINT,

    /** The player's last move was right and the puzzle goes on. */
    CORRECT,

    /** The player's last move was wrong: it is shown, then taken back, and the player tries again. */
    WRONG,

    /** The puzzle is solved. */
    SOLVED,

    /** The player asked for the solution and its moves are being played. */
    SHOWING_SOLUTION,

    /** The solution has been played to the end. */
    SOLUTION_SHOWN,

    /** Every puzzle has been seen. */
    NO_PUZZLES,

    /**
     * An earlier puzzle is on screen, opened with "Previous puzzle", as it ended. The puzzle that
     * was on screen waits, as it was, for "Next puzzle".
     */
    LOOKING_BACK,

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
 * @property puzzleRating The puzzle's rating, shown once the result is known; otherwise null.
 * @property result The result for the rating, once it is known.
 * @property ratingChange The player's rating before and after this puzzle, once the result has
 *   been recorded.
 * @property canHint Whether the hint button works now.
 * @property canShowSolution Whether the show-solution button works now.
 * @property themes The puzzle's theme tags once it is over; empty until then.
 * @property openingTags The puzzle's opening tags once it is over; empty until then.
 * @property finishedPuzzleId The puzzle's id once it is finished (solved, or its solution shown),
 *   for the analysis board; null until then.
 * @property playerRating The player's rating now, shown for the whole puzzle as on Home; null
 *   until it has been read. It changes as soon as a rated puzzle's result is written.
 * @property canGoToPrevious Whether "Previous puzzle" works now: there is an earlier puzzle and it
 *   is on the phone.
 * @property lookBack The earlier puzzle on screen, while [status] is [PuzzleStatus.LOOKING_BACK].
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
    val result: PuzzleResult? = null,
    val ratingChange: RatingChange? = null,
    val canHint: Boolean = false,
    val canShowSolution: Boolean = false,
    val themes: List<String> = emptyList(),
    val openingTags: List<String> = emptyList(),
    val finishedPuzzleId: String? = null,
    val playerRating: PlayerRating? = null,
    val canGoToPrevious: Boolean = false,
    val lookBack: LookBackView? = null,
) {
    /** True once the puzzle is over and only the next one is left to do. */
    val isOver: Boolean get() = status == PuzzleStatus.SOLVED || status == PuzzleStatus.SOLUTION_SHOWN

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

/** The player's rating before and after one puzzle. */
data class RatingChange(val before: PlayerRating, val after: PlayerRating)

/**
 * Runs the puzzle screen: picks a puzzle, plays the opponent's moves after the pauses in
 * [PuzzleTimings], checks the player's moves with [PuzzleSession] and takes wrong ones back. It
 * lives across rotation; the pending step carries on meanwhile.
 *
 * The result for the rating is recorded the moment it becomes known (see [PuzzleSession]): a
 * loss at the first wrong move or at "show solution", a win or a draw when the puzzle is solved.
 * [AttemptRecorder.recordResult] writes the attempt and the new rating together. After a loss the
 * player may carry on; when the puzzle is then finished the attempt is updated (tries, completion
 * time), and the rating is left alone. Leaving earlier leaves the attempt as it was.
 *
 * Writes run in [recordScope], which outlives the screen, so leaving never loses one; a new puzzle
 * is only picked once they are done, so it is picked with the new rating.
 *
 * "Previous puzzle" ([previousPuzzle]) shows the puzzles done before, newest first, through the
 * attempt history by completion time ([LookBackSource]), each as it ended: the end of its stored
 * line, which can be stepped through ([showMove]), with the result stored then. Looking back only
 * reads: nothing is written and the rating stays. The puzzle that was on screen is kept as it was
 * (its pending steps and writes carry on unseen) and [nextPuzzle] comes forward again, one puzzle
 * at a time, back to it. The puzzle on screen's own attempt, once it has one, is left out of the
 * history, so "Previous puzzle" always means the one before it. An earlier puzzle whose pack is no
 * longer on the phone can't be shown, so the button is off when that one is next.
 *
 * @param supplier Where puzzles come from.
 * @param recorder Where results go.
 * @param loadDispatcher Where [supplier] runs: off the main thread.
 * @param recordScope Where the writes run; null for [viewModelScope] (tests).
 * @param origin How this screen's puzzles are picked; review puzzles don't change the rating.
 * @param originTag The theme or opening practised, for [PuzzleOrigin.THEME].
 * @param clock The time, in Unix milliseconds.
 * @param playerRating The player's rating as it changes (the progress database's), shown above the
 *   status line; empty in tests that don't need it.
 * @param lookBack Where earlier puzzles come from; null for no "Previous puzzle".
 */
class PuzzleViewModel(
    private val supplier: PuzzleSupplier,
    private val recorder: AttemptRecorder,
    private val timings: PuzzleTimings = PuzzleTimings.Default,
    private val loadDispatcher: CoroutineDispatcher = Dispatchers.IO,
    recordScope: CoroutineScope? = null,
    private val origin: PuzzleOrigin = PuzzleOrigin.RATED,
    private val originTag: String? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    playerRating: Flow<PlayerRating> = emptyFlow(),
    private val lookBack: LookBackSource? = null,
) : ViewModel() {

    private val recordScope: CoroutineScope = recordScope ?: viewModelScope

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

    /** Recording this puzzle's result; null until the result is known. */
    private var recording: Deferred<RecordedResult?>? = null

    /** The last write, of any puzzle. Each write waits for the one before. */
    private var lastWrite: Job? = null

    private var ratingChange: RatingChange? = null

    /** The player's rating now, for every state published. */
    private var currentRating: PlayerRating? = null

    /** How far back the earlier puzzle on screen is, or null while the live puzzle is on screen. */
    private var lookStep: Int? = null

    /** The position of the earlier puzzle's line on the board; see [LookBackView.moveIndex]. */
    private var lookMove = 0

    /** The earlier puzzle's board is turned round; the live puzzle keeps its own [flipped]. */
    private var lookFlipped = false

    /** Earlier puzzles read so far, by [lookStep]; null for one that can't be shown. */
    private val earlier = HashMap<Int, EarlierPuzzle?>()

    /** Reading an earlier puzzle. */
    private var earlierJob: Job? = null

    init {
        viewModelScope.launch { playerRating.collect(::showRating) }
        nextPuzzle()
    }

    /** Shows [rating] as the player's rating, whatever else is on screen. */
    private fun showRating(rating: PlayerRating) {
        currentRating = rating
        _state.update { it.copy(playerRating = rating) }
    }

    /** The empty state while loading, or with [status], keeping the side at the bottom and the rating. */
    private fun empty(status: PuzzleStatus = PuzzleStatus.LOADING) = PuzzleUiState.Loading.copy(
        status = status,
        bottomSide = _state.value.bottomSide,
        playerRating = currentRating,
    )

    /**
     * Leaves this puzzle and loads another. While looking back it comes forward one puzzle
     * instead, and from the newest earlier one back to the puzzle that was left.
     */
    fun nextPuzzle() {
        val step = lookStep
        if (step != null) {
            if (step == 0) {
                lookStep = null
                publish()
            } else {
                openEarlier(step - 1)
            }
            return
        }
        pending?.cancel()
        earlierJob?.cancel()
        earlier.clear()
        session = null
        feedback = null
        refusals = 0
        recording = null
        ratingChange = null
        _state.value = empty()
        val writes = lastWrite
        pending = viewModelScope.launch {
            // Pick with the rating and seen puzzles the last result left behind.
            writes?.join()
            val puzzle = try {
                withContext(loadDispatcher) { supplier.next() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = empty(PuzzleStatus.FAILED)
                return@launch
            }
            if (puzzle == null) {
                _state.value = empty(PuzzleStatus.NO_PUZZLES)
                return@launch
            }
            val newSession = PuzzleSession(puzzle)
            session = newSession
            flipped = false
            publish()
            readEarlier(0)
            delay(timings.firstMoveMillis)
            newSession.playOpponentMove()
            publish()
        }
    }

    /** Turns the board round. */
    fun flip() {
        if (lookStep != null) {
            lookFlipped = !lookFlipped
            showEarlier()
            return
        }
        flipped = !flipped
        publish()
    }

    /**
     * Opens the puzzle done before the one on screen, as it ended; again, the one before that.
     * Does nothing unless [PuzzleUiState.canGoToPrevious].
     */
    fun previousPuzzle() {
        if (session == null) return
        val target = (lookStep ?: -1) + 1
        if (earlier[target] == null) return
        openEarlier(target)
    }

    /** Shows the earlier puzzle [step] back, at its end, and reads the one before it. */
    private fun openEarlier(step: Int) {
        val shown = earlier[step] ?: return
        lookStep = step
        lookMove = shown.line.moves.size
        lookFlipped = false
        showEarlier()
        readEarlier(step + 1)
    }

    /** While looking back: shows the position after [index] moves of the earlier puzzle's line. */
    fun showMove(index: Int) {
        val shown = lookStep?.let { earlier[it] } ?: return
        val clamped = index.coerceIn(0, shown.line.moves.size)
        if (clamped == lookMove) return
        lookMove = clamped
        showEarlier()
    }

    /**
     * Reads the earlier puzzle [step] back, unless it is read already, then shows whether
     * "Previous puzzle" can open it. The writes so far are waited for first, so the history is
     * complete, and the live puzzle's own attempt is left out.
     */
    private fun readEarlier(step: Int) {
        val source = lookBack ?: return
        if (earlier.containsKey(step)) return
        earlierJob?.cancel()
        val writes = lastWrite
        val ownAttempt = recording
        earlierJob = viewModelScope.launch {
            writes?.join()
            val excluded = ownAttempt?.await()?.attemptId
            val found = try {
                withContext(loadDispatcher) { EarlierPuzzle.load(source, step, excluded) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            earlier[step] = found
            if (lookStep == null) publish() else showEarlier()
        }
    }

    /** Draws the earlier puzzle at [lookStep]. */
    private fun showEarlier() {
        val step = lookStep ?: return
        val shown = earlier[step] ?: return
        val line = shown.line
        val position = line.positions[lookMove]
        val solver = line.solverColor.toBoard()
        _state.value = PuzzleUiState(
            status = PuzzleStatus.LOOKING_BACK,
            boardKey = "earlier#$step#${shown.puzzle.id}",
            position = position.toBoard(),
            solverSide = solver,
            bottomSide = if (lookFlipped) solver.opposite else solver,
            movableSide = null,
            highlights = BoardHighlights(
                lastMove = if (lookMove == 0) null else line.moves[lookMove - 1].toBoard(),
                check = position.checkedKingSquare?.toBoard(),
            ),
            puzzleRating = shown.attempt.puzzleRating,
            result = shown.attempt.result,
            themes = shown.puzzle.themes,
            openingTags = shown.puzzle.openingTags,
            finishedPuzzleId = shown.puzzle.id,
            playerRating = currentRating,
            canGoToPrevious = earlier[step + 1] != null,
            lookBack = LookBackView(shown.attempt, step, lookMove, line.moves.size),
        )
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
        if (lookStep != null) return
        val current = session ?: return
        val before = current.state
        val outcome = current.tryMove(move.toCore())
        if (outcome != MoveOutcome.REFUSED) feedback = outcome
        publish(refused = outcome == MoveOutcome.REFUSED)
        afterStep(current, before.result, before.isFinished)

        when (outcome) {
            MoveOutcome.WRONG -> later(timings.wrongMoveMillis) { current.takeBackWrongMove() }
            MoveOutcome.CORRECT -> later(timings.replyMillis) { current.playOpponentMove() }
            MoveOutcome.SOLVED, MoveOutcome.REFUSED -> Unit
        }
    }

    /** Highlights the piece to move. Solving after a hint is a draw. */
    fun hint() {
        if (lookStep != null) return
        val current = session ?: return
        if (current.hint() != null) publish()
    }

    /**
     * Gives up: a loss, unless the result was already known. The remaining moves are then played
     * one by one, [PuzzleTimings.solutionMoveMillis] apart.
     */
    fun showSolution() {
        if (lookStep != null) return
        val current = session ?: return
        val before = current.state
        if (!current.showSolution()) return
        pending?.cancel()
        feedback = null
        publish()
        afterStep(current, before.result, before.isFinished)
        pending = viewModelScope.launch {
            while (current.state.phase == PuzzlePhase.SHOWING_SOLUTION) {
                delay(timings.solutionMoveMillis)
                val step = current.state
                current.playSolutionMove()
                publish()
                afterStep(current, step.result, step.isFinished)
            }
        }
    }

    /** Records what the step that turned [current]'s state from these values has decided. */
    private fun afterStep(current: PuzzleSession, resultBefore: PuzzleResult?, finishedBefore: Boolean) {
        val now = current.state
        when {
            resultBefore == null && now.result != null -> recordResult(current)
            !finishedBefore && now.isFinished -> recordFinish(current)
        }
    }

    /** The result has just become known: write it, with the new rating, and show the change. */
    private fun recordResult(current: PuzzleSession) {
        val now = current.state
        val decided = DecidedResult(
            puzzle = current.puzzle,
            result = checkNotNull(now.result),
            tries = now.tries,
            hintUsed = now.hintUsed,
            solutionShown = now.solutionShown,
            origin = origin,
            originTag = originTag,
            atEpochMs = clock(),
        )
        val previous = lastWrite
        val write = recordScope.async {
            previous?.join()
            writeOrNull { recorder.recordResult(decided) }
        }
        recording = write
        lastWrite = write
        viewModelScope.launch {
            val recorded = write.await() ?: return@launch
            // The new rating shows at once, without waiting for the database to say so.
            showRating(recorded.ratingAfter)
            if (session === current) {
                ratingChange = RatingChange(recorded.ratingBefore, recorded.ratingAfter)
                publish()
            }
        }
    }

    /** A puzzle lost earlier is now finished: update its attempt. The rating stays. */
    private fun recordFinish(current: PuzzleSession) {
        val recorded = recording ?: return
        val now = current.state
        val finish = AttemptFinish(now.tries, now.hintUsed, now.solutionShown, clock())
        val previous = lastWrite
        lastWrite = recordScope.launch {
            previous?.join()
            val attempt = recorded.await() ?: return@launch
            writeOrNull { recorder.finishAttempt(attempt.attemptId, finish) }
        }
    }

    /**
     * Runs a write. If it fails the screen carries on without the rating change: the puzzle can
     * still be finished, and nothing half-written is kept (the write is one transaction).
     */
    private suspend fun <T> writeOrNull(write: suspend () -> T): T? = try {
        write()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun later(millis: Long, step: () -> Unit) {
        pending?.cancel()
        pending = viewModelScope.launch {
            delay(millis)
            step()
            publish()
        }
    }

    /** Draws the session's state; not while looking back, when it waits unseen. */
    private fun publish(refused: Boolean = false) {
        val current = session ?: return
        if (refused) refusals++
        if (lookStep != null) return
        val puzzleState = current.state
        val solver = current.solverColor.toBoard()
        val lastTo = puzzleState.lastMove?.to?.toBoard()
        val status = when {
            puzzleState.phase == PuzzlePhase.FINISHED && puzzleState.solutionShown -> PuzzleStatus.SOLUTION_SHOWN
            puzzleState.phase == PuzzlePhase.FINISHED -> PuzzleStatus.SOLVED
            puzzleState.phase == PuzzlePhase.SHOWING_SOLUTION -> PuzzleStatus.SHOWING_SOLUTION
            puzzleState.phase == PuzzlePhase.WRONG_MOVE_SHOWN -> PuzzleStatus.WRONG
            puzzleState.movesPlayed == 0 -> PuzzleStatus.OPPONENT_FIRST
            puzzleState.phase == PuzzlePhase.PLAYER_TO_MOVE && puzzleState.hintSquare != null -> PuzzleStatus.HINT
            feedback == MoveOutcome.CORRECT -> PuzzleStatus.CORRECT
            feedback == MoveOutcome.WRONG -> PuzzleStatus.WRONG
            else -> PuzzleStatus.YOUR_TURN
        }
        // The puzzle's rating and tags are shown once the result is known.
        val revealed = puzzleState.isFinished || puzzleState.result != null
        val playerJustMoved = !puzzleState.solutionShown && (
            puzzleState.phase == PuzzlePhase.FINISHED ||
                (puzzleState.phase == PuzzlePhase.OPPONENT_TO_MOVE && puzzleState.movesPlayed > 0)
            )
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
            puzzleRating = if (revealed) current.puzzle.rating else null,
            result = puzzleState.result,
            ratingChange = ratingChange,
            canHint = puzzleState.phase == PuzzlePhase.PLAYER_TO_MOVE && puzzleState.hintSquare == null,
            canShowSolution = puzzleState.phase != PuzzlePhase.FINISHED &&
                puzzleState.phase != PuzzlePhase.SHOWING_SOLUTION,
            // Not before the end: after a loss the player may still be solving, and a theme is a clue.
            themes = if (puzzleState.isFinished) current.puzzle.themes else emptyList(),
            openingTags = if (puzzleState.isFinished) current.puzzle.openingTags else emptyList(),
            finishedPuzzleId = if (puzzleState.isFinished) current.puzzle.id else null,
            playerRating = currentRating,
            canGoToPrevious = earlier[0] != null,
        )
    }
}
