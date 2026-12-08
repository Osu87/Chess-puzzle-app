package io.github.osu87.chesspuzzles.ui.analysis

import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.engine.Analysis
import io.github.osu87.chesspuzzles.core.engine.AnalysisLine
import io.github.osu87.chesspuzzles.core.engine.Evaluation
import io.github.osu87.chesspuzzles.core.engine.ScoreBound
import io.github.osu87.chesspuzzles.core.puzzle.SolutionLine
import io.github.osu87.chesspuzzles.data.engine.AnalysisEngine
import io.github.osu87.chesspuzzles.data.engine.EngineState
import io.github.osu87.chesspuzzles.ui.board.BoardMove
import io.github.osu87.chesspuzzles.ui.board.PieceColor
import io.github.osu87.chesspuzzles.ui.board.Square
import io.github.osu87.chesspuzzles.ui.puzzle.AppTestPuzzles
import io.github.osu87.chesspuzzles.ui.puzzle.toBoard
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A pretend engine that records what it is asked. */
class FakeAnalysisEngine : AnalysisEngine {
    override val state = MutableStateFlow<EngineState>(EngineState.Off)
    val asked = ArrayList<Pair<String, Boolean>>()
    var starts = 0
    var closes = 0

    override fun start() {
        starts++
        state.value = EngineState.Running(null, searching = false)
    }

    override fun analyse(position: Position, newGame: Boolean) {
        asked += position.fen to newGame
        if (state.value is EngineState.Running) state.value = EngineState.Running(null, searching = true)
    }

    override fun stop() {}

    override fun close() {
        closes++
        state.value = EngineState.Off
    }

    /** The engine reports [evaluation] at [depth] for [position], best line [moves]. */
    fun report(position: Position, evaluation: Evaluation, depth: Int, moves: List<Move>, searching: Boolean = false) {
        val line = AnalysisLine(1, depth, evaluation, ScoreBound.EXACT, moves, position.sanText(moves), null)
        state.value = EngineState.Running(Analysis(position, listOf(line), null, null, null, null), searching)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val puzzle = AppTestPuzzles.MATE_IN_TWO
    private val line = SolutionLine.of(puzzle)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun model(engine: FakeAnalysisEngine = FakeAnalysisEngine(), found: Boolean = true) =
        AnalysisViewModel({ if (found) puzzle else null }, engine, dispatcher)

    private fun move(uci: String): BoardMove = Move.fromUci(uci).toBoard()

    @Test
    fun opensWhereThePlayerStartedTurnedToTheSolverAndAsksTheEngine() {
        val engine = FakeAnalysisEngine()
        val vm = model(engine)
        val state = vm.state.value
        assertEquals(AnalysisStatus.READY, state.status)
        assertEquals(line.positions[1].toBoard(), state.position)
        assertEquals(PieceColor.White, state.bottomSide)
        assertEquals(PieceColor.White, state.movableSide)
        assertEquals(listOf(line.positions[1].fen to true), engine.asked)
        assertEquals(listOf("44... Kg5", "45. Rh5+", "gxh5", "46. Qg7#"), state.lineMoves.map { it.label })
        assertTrue(state.lineMoves[0].isCurrent)
    }

    @Test
    fun theEngineRunsOnlyWhileTheScreenIsStarted() {
        val engine = FakeAnalysisEngine()
        val vm = model(engine)
        assertEquals(EngineView.Off, vm.state.value.engine)
        vm.onScreenStarted()
        assertEquals(1, engine.starts)
        assertEquals(EngineView.Thinking, vm.state.value.engine)
        vm.onScreenStopped()
        assertEquals(1, engine.closes)
        assertEquals(EngineView.Off, vm.state.value.engine)
    }

    @Test
    fun showsTheEnginesResultOnlyForThePositionOnTheBoard() {
        val engine = FakeAnalysisEngine()
        val vm = model(engine)
        vm.onScreenStarted()
        val shown = line.positions[1]
        engine.report(shown, Evaluation.MateIn(2), 12, listOf(Move.fromUci("h1h5"), Move.fromUci("g6h5"), Move.fromUci("b7g7")))
        assertEquals(EngineView.Result(Evaluation.MateIn(2), 12, "45. Rh5+ gxh5 46. Qg7#", searching = false), vm.state.value.engine)

        // A result about another position (an old search) is not shown.
        engine.report(line.positions[0], Evaluation.Centipawns(-50), 20, emptyList())
        assertEquals(EngineView.Thinking, vm.state.value.engine)
    }

    @Test
    fun stepsThroughTheWholeLineFromTheStoredPosition() {
        val engine = FakeAnalysisEngine()
        val vm = model(engine)
        vm.back()
        assertEquals(line.positions[0].toBoard(), vm.state.value.position)
        assertFalse(vm.state.value.canGoBack)
        assertTrue(vm.state.value.lineMoves.none { it.isCurrent })
        vm.last()
        assertEquals(line.positions[4].toBoard(), vm.state.value.position)
        assertFalse(vm.state.value.canGoForward)
        vm.first()
        assertEquals(line.positions[0].toBoard(), vm.state.value.position)
        vm.forward()
        vm.forward()
        assertEquals(line.positions[2].toBoard(), vm.state.value.position)
        // The checkmate at the end is not sent.
        val fens = line.positions.map { it.fen }
        assertEquals(
            listOf(fens[1] to true, fens[0] to false, fens[0] to false, fens[1] to false, fens[2] to false),
            engine.asked,
        )
    }

    @Test
    fun theFinalCheckmateShowsTheResultWithoutAskingTheEngine() {
        val engine = FakeAnalysisEngine()
        val vm = model(engine)
        vm.onScreenStarted()
        engine.asked.clear()
        vm.last()
        assertEquals(EngineView.GameOver(Evaluation.Checkmate(io.github.osu87.chesspuzzles.core.chess.Color.WHITE)), vm.state.value.engine)
        assertNull(vm.state.value.movableSide)
    }

    @Test
    fun anOwnMoveStartsASideLineAndBackToLineDropsIt() {
        val engine = FakeAnalysisEngine()
        val vm = model(engine)
        // Instead of Rh5+, White plays Qb8.
        vm.onMove(move("b7b8"))
        var state = vm.state.value
        assertTrue(state.hasSideLine)
        assertEquals(listOf("45. Qb8"), state.sideMoves.map { it.label })
        assertTrue(state.sideMoves[0].isCurrent)
        assertEquals(PieceColor.Black, state.movableSide)
        assertEquals(line.positions[1].play(Move.fromUci("b7b8")).fen, engine.asked.last().first)

        // Black answers on the board too.
        vm.onMove(move("d6d4"))
        state = vm.state.value
        assertEquals(listOf("45. Qb8", "Qd4"), state.sideMoves.map { it.label })

        vm.back()
        vm.back()
        assertEquals(line.positions[1].toBoard(), vm.state.value.position)
        // Forward from the branch point goes back into the side line.
        vm.forward()
        assertTrue(vm.state.value.sideMoves[0].isCurrent)

        vm.backToLine()
        state = vm.state.value
        assertFalse(state.hasSideLine)
        assertEquals(line.positions[1].toBoard(), state.position)
        assertTrue(state.lineMoves[0].isCurrent)
    }

    @Test
    fun playingThePuzzlesOwnMoveStaysOnTheLine() {
        val vm = model()
        vm.onMove(move("h1h5"))
        val state = vm.state.value
        assertFalse(state.hasSideLine)
        assertEquals(line.positions[2].toBoard(), state.position)
        assertTrue(state.lineMoves[1].isCurrent)
    }

    @Test
    fun aMoveInTheMiddleOfTheSideLineCutsItThere() {
        val vm = model()
        vm.onMove(move("b7b8"))
        vm.onMove(move("d6d4"))
        vm.back()
        vm.onMove(move("d6d5"))
        assertEquals(listOf("45. Qb8", "Qd5"), vm.state.value.sideMoves.map { it.label })
    }

    @Test
    fun tappingAMoveGoesThere() {
        val vm = model()
        vm.goTo(AnalysisCursor.mainLine(3))
        assertEquals(line.positions[3].toBoard(), vm.state.value.position)
        assertTrue(vm.state.value.lineMoves[2].isCurrent)
    }

    @Test
    fun aPuzzleThatCannotBeFoundSaysSo() {
        val engine = FakeAnalysisEngine()
        val vm = model(engine, found = false)
        assertEquals(AnalysisStatus.FAILED, vm.state.value.status)
        vm.onScreenStarted()
        assertTrue(engine.asked.isEmpty())
    }

    @Test
    fun aFailedEngineIsShownAndRetried() {
        val engine = FakeAnalysisEngine()
        val vm = model(engine)
        vm.onScreenStarted()
        engine.state.value = EngineState.Failed(EngineState.FailReason.STOPPED_UNEXPECTEDLY)
        assertEquals(EngineView.Failed(EngineState.FailReason.STOPPED_UNEXPECTEDLY), vm.state.value.engine)
        vm.retry()
        assertEquals(2, engine.starts)
        assertEquals(EngineView.Thinking, vm.state.value.engine)
    }

    @Test
    fun flipTurnsTheBoardRound() {
        val vm = model()
        vm.flip()
        assertEquals(PieceColor.Black, vm.state.value.bottomSide)
    }

    @Test
    fun onlyLegalDestinationsAreOffered() {
        val vm = model()
        val rook = vm.legalDestinations(Square("h1"))
        assertTrue(Square("h7") in rook && Square("a1") in rook && Square("h8") !in rook, rook.toString())
        // Black is not to move.
        assertEquals(emptySet(), vm.legalDestinations(Square("d6")))
    }
}
