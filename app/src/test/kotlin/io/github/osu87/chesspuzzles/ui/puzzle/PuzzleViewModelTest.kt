package io.github.osu87.chesspuzzles.ui.puzzle

import io.github.osu87.chesspuzzles.core.model.Puzzle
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

    private fun model(vararg puzzles: Puzzle): PuzzleViewModel {
        val queue = ArrayDeque(puzzles.toList())
        return PuzzleViewModel(PuzzleSupplier { queue.removeFirstOrNull() }, timings, dispatcher)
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
        val vm = PuzzleViewModel(PuzzleSupplier { error("disk gone") }, timings, dispatcher)
        runCurrent()
        assertEquals(PuzzleStatus.FAILED, vm.state.value.status)
    }
}
