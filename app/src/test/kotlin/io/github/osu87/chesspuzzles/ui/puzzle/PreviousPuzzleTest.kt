package io.github.osu87.chesspuzzles.ui.puzzle

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleSupplier
import io.github.osu87.chesspuzzles.ui.board.BoardMove
import io.github.osu87.chesspuzzles.ui.board.BoardPosition
import io.github.osu87.chesspuzzles.ui.board.PieceColor
import io.github.osu87.chesspuzzles.ui.board.Square
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

/** "Previous puzzle": looking back through the attempt history, which only reads. */
@OptIn(ExperimentalCoroutinesApi::class)
class PreviousPuzzleTest {

    private val dispatcher = StandardTestDispatcher()
    private val timings = PuzzleTimings.Default

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val mateInTwo = AppTestPuzzles.MATE_IN_TWO
    private val twoMates = AppTestPuzzles.TWO_MATES
    private val blackSolves = AppTestPuzzles.BLACK_SOLVES

    private fun TestScope.model(
        recorder: FakeRecorder,
        vararg puzzles: Puzzle,
        onPhone: List<Puzzle> = puzzles.toList(),
    ): PuzzleViewModel {
        val queue = ArrayDeque(puzzles.toList())
        return PuzzleViewModel(
            supplier = PuzzleSupplier { queue.removeFirstOrNull() },
            recorder = recorder,
            timings = timings,
            loadDispatcher = dispatcher,
            clock = { testScheduler.currentTime },
            playerRating = recorder.ratingFlow,
            lookBack = recorder.lookBack(*onPhone.toTypedArray()),
        )
    }

    private fun move(uci: String) = BoardMove(Square(uci.substring(0, 2)), Square(uci.substring(2, 4)))

    private fun TestScope.firstMove() {
        runCurrent()
        advanceTimeBy(timings.firstMoveMillis + 1)
    }

    /** MATE_IN_TWO: Rh5+, then Qg7#. */
    private fun TestScope.solveMateInTwo(vm: PuzzleViewModel) {
        vm.onMove(move("h1h5"))
        advanceTimeBy(timings.replyMillis + 1)
        vm.onMove(move("b7g7"))
        runCurrent()
    }

    private fun TestScope.next(vm: PuzzleViewModel) {
        vm.nextPuzzle()
        runCurrent()
    }

    private fun positionAfter(puzzle: Puzzle, moves: Int): BoardPosition {
        var position = io.github.osu87.chesspuzzles.core.chess.Position.fromFen(puzzle.fen)
        for (uci in puzzle.moves.take(moves)) position = position.play(io.github.osu87.chesspuzzles.core.chess.Move.fromUci(uci))
        return position.toBoard()
    }

    @Test
    fun withNoEarlierPuzzleTheButtonIsOff() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val vm = model(recorder, mateInTwo)
        firstMove()
        assertFalse(vm.state.value.canGoToPrevious)
        vm.previousPuzzle()
        runCurrent()
        assertEquals(PuzzleStatus.YOUR_TURN, vm.state.value.status)
    }

    @Test
    fun withoutASourceThereIsNoLookingBack() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val queue = ArrayDeque(listOf(mateInTwo, twoMates))
        val vm = PuzzleViewModel(PuzzleSupplier { queue.removeFirstOrNull() }, recorder, timings, dispatcher)
        firstMove()
        solveMateInTwo(vm)
        next(vm)
        assertFalse(vm.state.value.canGoToPrevious)
    }

    @Test
    fun fromANewPuzzleItShowsTheLastOneAsItEndedAndNextComesBackToTheSameUnfinishedPuzzle() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val vm = model(recorder, mateInTwo, twoMates)
        firstMove()
        solveMateInTwo(vm)
        val rating = recorder.rating
        next(vm)
        advanceTimeBy(timings.firstMoveMillis + 1)
        val unfinished = vm.state.value
        assertEquals(PuzzleStatus.YOUR_TURN, unfinished.status)
        assertTrue(unfinished.canGoToPrevious)

        vm.previousPuzzle()
        val earlier = vm.state.value
        assertEquals(PuzzleStatus.LOOKING_BACK, earlier.status)
        val view = earlier.lookBack!!
        assertEquals(mateInTwo.id, view.attempt.puzzleId)
        assertEquals(PuzzleResult.WIN, earlier.result)
        assertEquals(PuzzleResult.WIN, view.attempt.result)
        assertEquals(positionAfter(mateInTwo, 4), earlier.position, "the final position")
        assertEquals(move("b7g7"), earlier.highlights.lastMove)
        assertNull(earlier.movableSide, "nothing can be played")
        assertEquals(mateInTwo.id, earlier.finishedPuzzleId, "it can be analysed")
        assertEquals(1523, earlier.puzzleRating)
        assertEquals(rating, earlier.playerRating, "the rating line stays")
        assertFalse(earlier.canGoToPrevious, "nothing before it")

        // Moves and flips there change nothing for the puzzle left behind.
        vm.onMove(move("h1h8"))
        vm.hint()
        vm.showSolution()
        vm.flip()
        assertEquals(PieceColor.Black, vm.state.value.bottomSide)
        runCurrent()

        next(vm)
        val back = vm.state.value
        assertEquals(unfinished, back, "the same puzzle, as it was")
        assertEquals(1, recorder.results, "looking back wrote nothing")
        assertEquals(0, recorder.finishes)
        assertEquals(1, recorder.attempts.size)
        assertEquals(rating, recorder.rating)

        // And it is still a puzzle to solve.
        vm.onMove(move("h1h8"))
        runCurrent()
        assertEquals(PuzzleStatus.SOLVED, vm.state.value.status)
        assertEquals(2, recorder.attempts.size)
        assertEquals(1, recorder.attempts[1].tries)
    }

    @Test
    fun itGoesFurtherBackOneAtATimeAndNextComesForwardAgain() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val vm = model(recorder, mateInTwo, twoMates, blackSolves, mateInTwo.copy(id = "live"))
        // 1: solved; 2: shown the solution; 3: a wrong move, then solved.
        firstMove()
        solveMateInTwo(vm)
        next(vm)
        advanceTimeBy(timings.firstMoveMillis + 1)
        vm.showSolution()
        advanceTimeBy(5 * timings.solutionMoveMillis)
        next(vm)
        advanceTimeBy(timings.firstMoveMillis + 1)
        vm.onMove(move("g3g2"))
        advanceTimeBy(timings.wrongMoveMillis + 1)
        vm.onMove(move("g3f2"))
        runCurrent()
        next(vm)
        advanceTimeBy(timings.firstMoveMillis + 1)
        val live = vm.state.value
        val attempts = recorder.attempts.toList()

        fun shown() = vm.state.value.lookBack!!.attempt
        vm.previousPuzzle()
        assertEquals(blackSolves.id, shown().puzzleId)
        assertEquals(PuzzleResult.LOSS, shown().result)
        assertEquals(PieceColor.Black, vm.state.value.bottomSide, "turned to its solver")
        runCurrent()
        assertTrue(vm.state.value.canGoToPrevious)
        vm.previousPuzzle()
        assertEquals(twoMates.id, shown().puzzleId)
        assertEquals(true, shown().solutionShown)
        runCurrent()
        vm.previousPuzzle()
        assertEquals(mateInTwo.id, shown().puzzleId)
        runCurrent()
        assertFalse(vm.state.value.canGoToPrevious, "the oldest")
        assertEquals(2, vm.state.value.lookBack!!.stepsBack)

        next(vm)
        assertEquals(twoMates.id, shown().puzzleId)
        next(vm)
        assertEquals(blackSolves.id, shown().puzzleId)
        next(vm)
        assertEquals(live, vm.state.value)
        assertEquals(attempts, recorder.attempts, "nothing written")
    }

    @Test
    fun aFinishedPuzzleOnScreenIsLeftOutSoPreviousMeansTheOneBeforeIt() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val vm = model(recorder, twoMates, mateInTwo)
        firstMove()
        vm.onMove(move("h1h8"))
        runCurrent()
        next(vm)
        advanceTimeBy(timings.firstMoveMillis + 1)
        solveMateInTwo(vm)
        assertTrue(vm.state.value.isOver)
        assertTrue(vm.state.value.canGoToPrevious)

        vm.previousPuzzle()
        assertEquals(twoMates.id, vm.state.value.lookBack!!.attempt.puzzleId)
        next(vm)
        assertEquals(PuzzleStatus.SOLVED, vm.state.value.status, "back to the finished puzzle")
        assertEquals(mateInTwo.id, vm.state.value.finishedPuzzleId)
    }

    @Test
    fun aPuzzleLostButStillBeingSolvedWaitsAsItWasWhileTheOneBeforeIsShown() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val vm = model(recorder, twoMates, mateInTwo)
        firstMove()
        vm.onMove(move("h1h8"))
        runCurrent()
        next(vm)
        advanceTimeBy(timings.firstMoveMillis + 1)
        vm.onMove(move("b7b8")) // wrong: a loss, written now; it is taken back after a pause
        runCurrent()
        assertEquals(2, recorder.results)

        vm.previousPuzzle()
        runCurrent()
        assertEquals(twoMates.id, vm.state.value.lookBack!!.attempt.puzzleId, "not the lost puzzle's own attempt")
        advanceTimeBy(timings.wrongMoveMillis + 1)
        assertEquals(PuzzleStatus.LOOKING_BACK, vm.state.value.status, "its steps go on unseen")

        next(vm)
        val back = vm.state.value
        assertEquals(PuzzleStatus.WRONG, back.status)
        assertEquals(PieceColor.White, back.movableSide, "the wrong move was taken back meanwhile")
        assertEquals(positionAfter(mateInTwo, 1), back.position)
        solveMateInTwo(vm)
        assertEquals(2, recorder.results)
        assertEquals(1, recorder.finishes, "finishing updates the attempt as before")
        assertEquals(2, recorder.attempts[1].tries)
    }

    @Test
    fun theOpponentsFirstMoveStillComesWhileLookingBack() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val vm = model(recorder, twoMates, mateInTwo)
        firstMove()
        vm.onMove(move("h1h8"))
        runCurrent()
        next(vm)
        assertEquals(PuzzleStatus.OPPONENT_FIRST, vm.state.value.status)
        assertTrue(vm.state.value.canGoToPrevious)
        vm.previousPuzzle()
        advanceTimeBy(timings.firstMoveMillis + 1)
        assertEquals(PuzzleStatus.LOOKING_BACK, vm.state.value.status)
        next(vm)
        assertEquals(PuzzleStatus.YOUR_TURN, vm.state.value.status)
        assertEquals(positionAfter(mateInTwo, 1), vm.state.value.position)
    }

    @Test
    fun aPuzzleWhosePackIsGoneTurnsTheButtonOff() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        // twoMates was solved from a pack that has since been deleted.
        val vm = model(recorder, mateInTwo, twoMates, blackSolves, onPhone = listOf(mateInTwo, blackSolves))
        firstMove()
        solveMateInTwo(vm)
        next(vm)
        advanceTimeBy(timings.firstMoveMillis + 1)
        vm.onMove(move("h1h8"))
        runCurrent()
        next(vm)
        advanceTimeBy(timings.firstMoveMillis + 1)
        assertFalse(vm.state.value.canGoToPrevious, "the puzzle just before is not on the phone")
        vm.previousPuzzle()
        assertEquals(PuzzleStatus.YOUR_TURN, vm.state.value.status)
    }

    @Test
    fun theMovesCanBeSteppedThrough() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        val vm = model(recorder, mateInTwo, twoMates)
        firstMove()
        solveMateInTwo(vm)
        next(vm)
        vm.previousPuzzle()
        var view = vm.state.value.lookBack!!
        assertEquals(4, view.moveCount)
        assertEquals(4, view.moveIndex)
        assertTrue(view.canStepBack)
        assertFalse(view.canStepForward)

        vm.showMove(view.moveIndex - 1)
        assertEquals(positionAfter(mateInTwo, 3), vm.state.value.position)
        assertEquals(move("g6h5"), vm.state.value.highlights.lastMove)
        vm.showMove(0)
        view = vm.state.value.lookBack!!
        assertEquals(positionAfter(mateInTwo, 0), vm.state.value.position)
        assertNull(vm.state.value.highlights.lastMove)
        assertFalse(view.canStepBack)
        vm.showMove(-3)
        assertEquals(0, vm.state.value.lookBack!!.moveIndex)
        vm.showMove(99)
        assertEquals(4, vm.state.value.lookBack!!.moveIndex)
        assertEquals(1, recorder.attempts.size)
    }

    @Test
    fun theRatingIsUntouchedByLookingBack() = runTest(dispatcher) {
        val recorder = FakeRecorder()
        recorder.rating = PlayerRating(1700.0, 70.0, 0.06)
        val vm = model(recorder, mateInTwo, twoMates)
        firstMove()
        vm.onMove(move("b7b8"))
        advanceTimeBy(timings.wrongMoveMillis + 1)
        solveMateInTwo(vm)
        val after = recorder.rating
        next(vm)
        repeat(3) {
            vm.previousPuzzle()
            runCurrent()
            assertEquals(after, vm.state.value.playerRating)
            next(vm)
        }
        assertEquals(after, recorder.rating)
        assertEquals(1, recorder.results)
        assertEquals(1, recorder.finishes)
    }
}
