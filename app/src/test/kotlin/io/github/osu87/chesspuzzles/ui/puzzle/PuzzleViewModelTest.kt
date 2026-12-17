package io.github.osu87.chesspuzzles.ui.puzzle

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleSupplier
import io.github.osu87.chesspuzzles.ui.board.BoardMove
import io.github.osu87.chesspuzzles.ui.board.BoardPosition
import io.github.osu87.chesspuzzles.ui.board.PieceColor
import io.github.osu87.chesspuzzles.ui.board.PieceType
import io.github.osu87.chesspuzzles.ui.board.Square
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PuzzleViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val timings = PuzzleTimings.Default

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model(vararg puzzles: Puzzle, recorder: FakeRecorder = FakeRecorder()): PuzzleViewModel {
        val queue = ArrayDeque(puzzles.toList())
        return PuzzleViewModel(
            supplier = PuzzleSupplier { queue.removeFirstOrNull() },
            recorder = recorder,
            timings = timings,
            loadDispatcher = dispatcher,
            clock = { testScheduler.currentTime },
            playerRating = recorder.ratingFlow,
        )
    }

    private fun move(uci: String) = BoardMove(
        Square(uci.substring(0, 2)),
        Square(uci.substring(2, 4)),
        when (uci.getOrNull(4)) {
            'q' -> PieceType.Queen
            'r' -> PieceType.Rook
            'b' -> PieceType.Bishop
            'n' -> PieceType.Knight
            else -> null
        },
    )

    private fun fenAfter(fen: String, vararg uci: String): BoardPosition {
        var position = io.github.osu87.chesspuzzles.core.chess.Position.fromFen(fen)
        for (m in uci) position = position.play(io.github.osu87.chesspuzzles.core.chess.Move.fromUci(m))
        return position.toBoard()
    }

    private fun TestScope.waitForFirstMove(vm: PuzzleViewModel) {
        runCurrent()
        assertEquals(PuzzleStatus.OPPONENT_FIRST, vm.state.value.status)
        advanceTimeBy(timings.firstMoveMillis + 1)
    }

    @Test
    fun opensTurnedToTheSolverAndPlaysTheOpponentsFirstMoveAfterAPause() = runTest(dispatcher) {
        val puzzle = AppTestPuzzles.BLACK_SOLVES
        val vm = model(puzzle)
        assertEquals(PuzzleStatus.LOADING, vm.state.value.status)
        runCurrent()

        var state = vm.state.value
        assertEquals(PuzzleStatus.OPPONENT_FIRST, state.status)
        assertEquals(PieceColor.Black, state.solverSide)
        assertEquals(PieceColor.Black, state.bottomSide)
        assertNull(state.movableSide)
        assertEquals(BoardPosition.fromFen(puzzle.fen), state.position)

        advanceTimeBy(timings.firstMoveMillis - 10)
        assertEquals(PuzzleStatus.OPPONENT_FIRST, vm.state.value.status)
        advanceTimeBy(20)
        state = vm.state.value
        assertEquals(PuzzleStatus.YOUR_TURN, state.status)
        assertEquals(PieceColor.Black, state.movableSide)
        assertEquals(move("d5e6"), state.highlights.lastMove)
        assertEquals(fenAfter(puzzle.fen, "d5e6"), state.position)
    }

    @Test
    fun aCorrectMoveIsAnsweredAndTheLastOneSolves() = runTest(dispatcher) {
        val puzzle = AppTestPuzzles.MATE_IN_TWO
        val vm = model(puzzle)
        waitForFirstMove(vm)

        vm.onMove(move("h1h5"))
        var state = vm.state.value
        assertEquals(PuzzleStatus.CORRECT, state.status)
        assertNull(state.movableSide)
        assertEquals(Square("h5"), state.highlights.correctMove)
        assertEquals(fenAfter(puzzle.fen, "h6g5", "h1h5"), state.position)

        advanceTimeBy(timings.replyMillis + 1)
        state = vm.state.value
        assertEquals(PuzzleStatus.CORRECT, state.status)
        assertEquals(PieceColor.White, state.movableSide)
        assertEquals(move("g6h5"), state.highlights.lastMove)
        assertNull(state.puzzleRating)

        vm.onMove(move("b7g7"))
        state = vm.state.value
        assertEquals(PuzzleStatus.SOLVED, state.status)
        assertNull(state.movableSide)
        assertEquals(1523, state.puzzleRating)
        assertEquals(Square("g7"), state.highlights.correctMove)
    }

    @Test
    fun aWrongMoveIsMarkedThenTakenBack() = runTest(dispatcher) {
        val puzzle = AppTestPuzzles.MATE_IN_TWO
        val vm = model(puzzle)
        waitForFirstMove(vm)
        val before = vm.state.value.position

        vm.onMove(move("b7b8"))
        var state = vm.state.value
        assertEquals(PuzzleStatus.WRONG, state.status)
        assertEquals(Square("b8"), state.highlights.wrongMove)
        assertNull(state.movableSide)
        assertEquals(fenAfter(puzzle.fen, "h6g5", "b7b8"), state.position)

        advanceTimeBy(timings.wrongMoveMillis + 1)
        state = vm.state.value
        assertEquals(PuzzleStatus.WRONG, state.status, "the text still says to try again")
        assertNull(state.highlights.wrongMove)
        assertEquals(before, state.position)
        assertEquals(move("h6g5"), state.highlights.lastMove)
        assertEquals(PieceColor.White, state.movableSide)

        vm.onMove(move("h1h5"))
        assertEquals(PuzzleStatus.CORRECT, vm.state.value.status)
    }

    @Test
    fun anyMateSolvesAndTheWrongPromotionIsWrong() = runTest(dispatcher) {
        val mates = model(AppTestPuzzles.TWO_MATES)
        waitForFirstMove(mates)
        mates.onMove(move("c2c8"))
        assertEquals(PuzzleStatus.SOLVED, mates.state.value.status)

        val promotion = model(AppTestPuzzles.PROMOTION)
        waitForFirstMove(promotion)
        promotion.onMove(move("f3c6"))
        advanceTimeBy(timings.replyMillis + 1)
        promotion.onMove(move("d6d7"))
        advanceTimeBy(timings.replyMillis + 1)
        assertEquals(true, promotion.isPromotion(Square("d7"), Square("d8")))
        promotion.onMove(move("d7d8r"))
        assertEquals(PuzzleStatus.WRONG, promotion.state.value.status)
        advanceTimeBy(timings.wrongMoveMillis + 1)
        promotion.onMove(move("d7d8q"))
        assertEquals(PuzzleStatus.SOLVED, promotion.state.value.status)
    }

    @Test
    fun legalDestinationsOnlyOnThePlayersTurn() = runTest(dispatcher) {
        val vm = model(AppTestPuzzles.MATE_IN_TWO)
        runCurrent()
        assertEquals(emptySet(), vm.legalDestinations(Square("h1")))
        advanceTimeBy(timings.firstMoveMillis + 1)
        assert(Square("h5") in vm.legalDestinations(Square("h1")))
        assertEquals(emptySet(), vm.legalDestinations(Square("a2")), "the opponent's rook")
    }

    @Test
    fun flipTurnsTheBoardAndANewPuzzleTurnsItBack() = runTest(dispatcher) {
        val vm = model(AppTestPuzzles.MATE_IN_TWO, AppTestPuzzles.BLACK_SOLVES)
        waitForFirstMove(vm)
        vm.flip()
        assertEquals(PieceColor.Black, vm.state.value.bottomSide)
        vm.flip()
        assertEquals(PieceColor.White, vm.state.value.bottomSide)
        vm.flip()

        vm.nextPuzzle()
        runCurrent()
        assertEquals("2A636", vm.state.value.boardKey?.substringBefore('#'))
        assertEquals(PieceColor.Black, vm.state.value.bottomSide)
    }

    @Test
    fun nextPuzzleCancelsTheWaitingStep() = runTest(dispatcher) {
        val vm = model(AppTestPuzzles.MATE_IN_TWO, AppTestPuzzles.TWO_MATES)
        waitForFirstMove(vm)
        vm.onMove(move("h1h5"))
        vm.nextPuzzle()
        runCurrent()
        advanceTimeBy(timings.replyMillis + 1)
        // The old puzzle's reply never lands on the new board: still waiting for its first move.
        assertEquals(BoardPosition.fromFen(AppTestPuzzles.TWO_MATES.fen), vm.state.value.position)
    }

    @Test
    fun whenNoPuzzleIsLeftItSaysSo() = runTest(dispatcher) {
        val vm = model()
        runCurrent()
        assertEquals(PuzzleStatus.NO_PUZZLES, vm.state.value.status)
    }

    @Test
    fun whenLoadingFailsItSaysSo() = runTest(dispatcher) {
        val vm = PuzzleViewModel(PuzzleSupplier { error("disk gone") }, FakeRecorder(), timings, dispatcher)
        runCurrent()
        assertEquals(PuzzleStatus.FAILED, vm.state.value.status)
    }

    // The result and the rating.

    /** MATE_IN_TWO solved without a mistake: Rh5+, then Qg7#. */
    private fun TestScope.solveMateInTwo(vm: PuzzleViewModel) {
        vm.onMove(move("h1h5"))
        advanceTimeBy(timings.replyMillis + 1)
        vm.onMove(move("b7g7"))
        runCurrent()
    }

    @Test
    fun aCleanSolveIsAWinThatRaisesTheRating() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val vm = model(AppTestPuzzles.MATE_IN_TWO, recorder = recorder)
        waitForFirstMove(vm)
        vm.onMove(move("h1h5"))
        runCurrent()
        assertEquals(0, recorder.results, "nothing is known before the end")
        assertNull(vm.state.value.ratingChange)
        advanceTimeBy(timings.replyMillis + 1)
        val solvedAt = testScheduler.currentTime
        vm.onMove(move("b7g7"))
        runCurrent()

        val attempt = recorder.attempts.single()
        assertEquals(PuzzleResult.WIN, attempt.result)
        assertEquals(1, attempt.tries)
        assertEquals(false, attempt.hintUsed)
        assertEquals(false, attempt.solutionShown)
        assertEquals(PuzzleOrigin.RATED, attempt.origin)
        assertEquals("01O3y", attempt.puzzleId)
        assertEquals(1523, attempt.puzzleRating)
        assertEquals(solvedAt, attempt.completedAtEpochMs)
        assertEquals(recorder.rating.rating, attempt.playerRatingAfter)
        assertTrue(recorder.rating.rating > 1500.0)

        val state = vm.state.value
        assertEquals(PuzzleResult.WIN, state.result)
        assertEquals(RatingChange(PlayerRating.NEW_PLAYER, recorder.rating), state.ratingChange)
        assertEquals(1523, state.puzzleRating)
        assertTrue(state.isOver)
        assertEquals(0, recorder.finishes)
    }

    @Test
    fun aHintShowsThePieceAndMakesItADraw() = runTest(dispatcher) {
        val winner = FakeRecorder()
        solveMateInTwo(model(AppTestPuzzles.MATE_IN_TWO, recorder = winner).also { waitForFirstMove(it) })

        val recorder = FakeRecorder()
        val vm = model(AppTestPuzzles.MATE_IN_TWO, recorder = recorder)
        waitForFirstMove(vm)
        assertTrue(vm.state.value.canHint)
        vm.hint()
        var state = vm.state.value
        assertEquals(PuzzleStatus.HINT, state.status)
        assertEquals(Square("h1"), state.highlights.hint)
        assertEquals(false, state.canHint, "the hint is already showing")
        assertEquals(0, recorder.results)

        solveMateInTwo(vm)
        state = vm.state.value
        val attempt = recorder.attempts.single()
        assertEquals(PuzzleResult.DRAW, attempt.result)
        assertEquals(true, attempt.hintUsed)
        assertEquals(1, attempt.tries)
        assertEquals(PuzzleResult.DRAW, state.result)
        val drawChange = recorder.rating.rating - 1500.0
        val winChange = winner.rating.rating - 1500.0
        assertTrue(kotlin.math.abs(drawChange) < winChange, "draw $drawChange, win $winChange")
    }

    @Test
    fun aWrongMoveIsALossAtOnceAndOnlyOnce() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val vm = model(AppTestPuzzles.MATE_IN_TWO, recorder = recorder)
        waitForFirstMove(vm)
        val lostAt = testScheduler.currentTime
        vm.onMove(move("b7b8"))
        runCurrent()

        assertEquals(1, recorder.results)
        var attempt = recorder.attempts.single()
        assertEquals(PuzzleResult.LOSS, attempt.result)
        assertEquals(2, attempt.tries)
        assertEquals(lostAt, attempt.completedAtEpochMs)
        val afterLoss = recorder.rating
        assertTrue(afterLoss.rating < 1500.0)
        var state = vm.state.value
        assertEquals(PuzzleResult.LOSS, state.result)
        assertEquals(RatingChange(PlayerRating.NEW_PLAYER, afterLoss), state.ratingChange)
        assertEquals(1523, state.puzzleRating, "the result is known, so the puzzle's rating is shown")
        assertEquals(false, state.isOver)

        // A second wrong move changes nothing for the rating.
        advanceTimeBy(timings.wrongMoveMillis + 1)
        vm.onMove(move("b7a8"))
        runCurrent()
        assertEquals(1, recorder.results)
        assertEquals(afterLoss, recorder.rating)

        // Finishing updates the attempt, not the rating.
        advanceTimeBy(timings.wrongMoveMillis + 1)
        solveMateInTwo(vm)
        state = vm.state.value
        assertEquals(PuzzleStatus.SOLVED, state.status)
        assertEquals(1, recorder.results)
        assertEquals(1, recorder.finishes)
        assertEquals(afterLoss, recorder.rating)
        attempt = recorder.attempts.single()
        assertEquals(PuzzleResult.LOSS, attempt.result)
        assertEquals(3, attempt.tries)
        assertEquals(testScheduler.currentTime, attempt.completedAtEpochMs)
        assertEquals(afterLoss.rating, attempt.playerRatingAfter)
        assertEquals(RatingChange(PlayerRating.NEW_PLAYER, afterLoss), state.ratingChange)
    }

    @Test
    fun showSolutionIsALossAndPlaysTheMovesOneByOne() = runTest(dispatcher) {
        val puzzle = AppTestPuzzles.MATE_IN_TWO
        val recorder = FakeRecorder()
        val vm = model(puzzle, recorder = recorder)
        waitForFirstMove(vm)
        assertTrue(vm.state.value.canShowSolution)
        vm.showSolution()
        runCurrent()

        var state = vm.state.value
        assertEquals(PuzzleStatus.SHOWING_SOLUTION, state.status)
        assertNull(state.movableSide)
        assertEquals(false, state.canHint)
        assertEquals(false, state.canShowSolution)
        val attempt = recorder.attempts.single()
        assertEquals(PuzzleResult.LOSS, attempt.result)
        assertEquals(true, attempt.solutionShown)
        assertTrue(recorder.rating.rating < 1500.0)

        val line = listOf("h1h5", "g6h5", "b7g7")
        val start = testScheduler.currentTime
        for ((i, uci) in line.withIndex()) {
            advanceTimeBy(start + (i + 1) * timings.solutionMoveMillis - 10 - testScheduler.currentTime)
            assertEquals(fenAfter(puzzle.fen, "h6g5", *line.take(i).toTypedArray()), vm.state.value.position, "not yet $uci")
            advanceTimeBy(20)
            state = vm.state.value
            assertEquals(fenAfter(puzzle.fen, "h6g5", *line.take(i + 1).toTypedArray()), state.position)
            assertEquals(move(uci), state.highlights.lastMove)
            assertNull(state.highlights.correctMove, "the player didn't make these moves")
        }
        runCurrent()
        assertEquals(PuzzleStatus.SOLUTION_SHOWN, state.status)
        assertTrue(state.isOver)
        assertEquals(1, recorder.results)
        assertEquals(1, recorder.finishes)
        assertEquals(1, recorder.attempts.single().tries)
    }

    @Test
    fun aLossStaysRecordedWhenThePuzzleIsLeft() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val vm = model(AppTestPuzzles.MATE_IN_TWO, AppTestPuzzles.TWO_MATES, recorder = recorder)
        waitForFirstMove(vm)
        vm.onMove(move("b7b8"))
        vm.nextPuzzle()
        runCurrent()

        val attempt = recorder.attempts.single()
        assertEquals(PuzzleResult.LOSS, attempt.result)
        assertEquals(2, attempt.tries)
        assertEquals(0, recorder.finishes)
        assertNull(vm.state.value.ratingChange, "the new puzzle has no result yet")
        assertEquals("twoMates", vm.state.value.boardKey?.substringBefore('#'))
    }

    @Test
    fun theNextPuzzleIsPickedOnlyOnceTheResultIsWritten() = runTest(dispatcher) {
        val recorder = FakeRecorder(writeMillis = 1_000)
        val seenAtPick = mutableListOf<Int>()
        val queue = ArrayDeque(listOf(AppTestPuzzles.MATE_IN_TWO, AppTestPuzzles.TWO_MATES))
        val vm = PuzzleViewModel(
            supplier = PuzzleSupplier { seenAtPick += recorder.attempts.size; queue.removeFirstOrNull() },
            recorder = recorder,
            timings = timings,
            loadDispatcher = dispatcher,
        )
        waitForFirstMove(vm)
        vm.onMove(move("b7b8"))
        vm.nextPuzzle()
        advanceTimeBy(500)
        assertEquals(PuzzleStatus.LOADING, vm.state.value.status)
        advanceTimeBy(600)
        assertEquals(listOf(0, 1), seenAtPick)
        assertEquals(PuzzleStatus.OPPONENT_FIRST, vm.state.value.status)
    }

    @Test
    fun theOriginIsRecorded() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val queue = ArrayDeque(listOf(AppTestPuzzles.MATE_IN_TWO))
        val vm = PuzzleViewModel(
            supplier = PuzzleSupplier { queue.removeFirstOrNull() },
            recorder = recorder,
            timings = timings,
            loadDispatcher = dispatcher,
            origin = PuzzleOrigin.REVIEW,
        )
        waitForFirstMove(vm)
        solveMateInTwo(vm)
        assertEquals(PuzzleOrigin.REVIEW, recorder.attempts.single().origin)
        assertEquals(PlayerRating.NEW_PLAYER, recorder.rating, "reviews don't change the rating")
        assertEquals("\u00B10", io.github.osu87.chesspuzzles.ui.RatingText.change(
            vm.state.value.ratingChange!!.before, vm.state.value.ratingChange!!.after))
    }

    @Test
    fun aPracticePuzzleCountsForRatingAndKeepsItsTag() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val mode = PuzzleMode.Practice(
            io.github.osu87.chesspuzzles.data.puzzles.PracticeTag(io.github.osu87.chesspuzzles.data.puzzles.TagKind.THEME, "mateIn2"),
            "Mate in 2",
        )
        val queue = ArrayDeque(listOf(AppTestPuzzles.MATE_IN_TWO))
        val vm = PuzzleViewModel(
            supplier = PuzzleSupplier { queue.removeFirstOrNull() },
            recorder = recorder,
            timings = timings,
            loadDispatcher = dispatcher,
            origin = mode.origin,
            originTag = mode.originTag,
        )
        waitForFirstMove(vm)
        solveMateInTwo(vm)
        val attempt = recorder.attempts.single()
        assertEquals(PuzzleOrigin.THEME, attempt.origin)
        assertEquals("mateIn2", attempt.originTag)
        assertTrue(recorder.rating.rating > 1500.0, "practice counts for rating")
    }

    @Test
    fun thePuzzlesTagsShowOnlyOnceItIsOver() = runTest(dispatcher) {
        val puzzle = AppTestPuzzles.MATE_IN_TWO.copy(
            themes = listOf("short", "mateIn2"),
            openingTags = listOf("Sicilian_Defense", "Sicilian_Defense_Najdorf_Variation"),
        )
        val vm = model(puzzle)
        waitForFirstMove(vm)
        // A wrong move: the result is known, but the player is still solving, so no clue yet.
        vm.onMove(move("h1h4"))
        runCurrent()
        assertEquals(PuzzleResult.LOSS, vm.state.value.result)
        assertEquals(emptyList(), vm.state.value.themes)
        advanceTimeBy(timings.wrongMoveMillis + 1)
        solveMateInTwo(vm)
        assertEquals(listOf("short", "mateIn2"), vm.state.value.themes)
        assertEquals(listOf("Sicilian_Defense", "Sicilian_Defense_Najdorf_Variation"), vm.state.value.openingTags)
        assertEquals(listOf("Mate in 2", "Short puzzle"), PuzzleTagsText.themes(vm.state.value.themes))
        assertEquals("Sicilian Defense: Najdorf Variation", PuzzleTagsText.opening(vm.state.value.openingTags))
    }

    // The player's rating on screen.

    @Test
    fun thePlayersRatingIsShownFromTheStartAndChangesAsSoonAsARatedPuzzleEnds() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        recorder.rating = PlayerRating(1614.0, 60.0, 0.06)
        val vm = model(AppTestPuzzles.MATE_IN_TWO, AppTestPuzzles.TWO_MATES, recorder = recorder)
        runCurrent()
        assertEquals(PuzzleStatus.OPPONENT_FIRST, vm.state.value.status)
        assertEquals(PlayerRating(1614.0, 60.0, 0.06), vm.state.value.playerRating, "before the first move")
        advanceTimeBy(timings.firstMoveMillis + 1)
        vm.onMove(move("h1h5"))
        assertEquals(1614.0, vm.state.value.playerRating?.rating, "while solving")

        advanceTimeBy(timings.replyMillis + 1)
        vm.onMove(move("b7g7"))
        runCurrent()
        val after = recorder.rating
        assertTrue(after.rating > 1614.0)
        assertEquals(after, vm.state.value.playerRating, "the new rating, straight after the end")
        assertEquals(after, vm.state.value.ratingChange?.after)

        vm.nextPuzzle()
        assertEquals(after, vm.state.value.playerRating, "also while the next one loads")
        runCurrent()
        assertEquals(after, vm.state.value.playerRating)
    }

    @Test
    fun theRatingLineFollowsTheDatabaseEvenBeforeThePuzzleEnds() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val vm = model(AppTestPuzzles.MATE_IN_TWO, recorder = recorder)
        waitForFirstMove(vm)
        assertEquals(PlayerRating.NEW_PLAYER, vm.state.value.playerRating)
        // A loss is written at the first wrong move: the rating line changes then.
        vm.onMove(move("b7b8"))
        runCurrent()
        assertTrue(vm.state.value.playerRating!!.rating < 1500.0)
        assertEquals(recorder.rating, vm.state.value.playerRating)
    }

    @Test
    fun aReviewPuzzleShowsTheRatingAndLeavesItAlone() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val queue = ArrayDeque(listOf(AppTestPuzzles.MATE_IN_TWO))
        val vm = PuzzleViewModel(
            supplier = PuzzleSupplier { queue.removeFirstOrNull() },
            recorder = recorder,
            timings = timings,
            loadDispatcher = dispatcher,
            origin = PuzzleOrigin.REVIEW,
            playerRating = recorder.ratingFlow,
        )
        waitForFirstMove(vm)
        assertEquals(PlayerRating.NEW_PLAYER, vm.state.value.playerRating)
        solveMateInTwo(vm)
        assertEquals(PlayerRating.NEW_PLAYER, vm.state.value.playerRating)
    }
}
