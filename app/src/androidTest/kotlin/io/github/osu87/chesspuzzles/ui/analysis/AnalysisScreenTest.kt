package io.github.osu87.chesspuzzles.ui.analysis

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.click as touch
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.engine.Analysis
import io.github.osu87.chesspuzzles.core.engine.AnalysisLine
import io.github.osu87.chesspuzzles.core.engine.Evaluation
import io.github.osu87.chesspuzzles.core.engine.ScoreBound
import io.github.osu87.chesspuzzles.core.puzzle.SolutionLine
import io.github.osu87.chesspuzzles.data.engine.AnalysisEngine
import io.github.osu87.chesspuzzles.data.engine.EngineState
import io.github.osu87.chesspuzzles.data.settings.ArrowGesture
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.ui.board.BoardSemantics
import io.github.osu87.chesspuzzles.ui.board.BoardTestTags
import io.github.osu87.chesspuzzles.ui.board.Square
import io.github.osu87.chesspuzzles.ui.puzzle.AppTestPuzzles
import io.github.osu87.chesspuzzles.ui.theme.ChessPuzzlesTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The analysis screen with a pretend engine, driven by taps. On the emulator. */
@RunWith(AndroidJUnit4::class)
class AnalysisScreenTest {

    @get:Rule
    val rule = createComposeRule()

    /** Records what it is asked; the test says what it finds. */
    private class FakeEngine : AnalysisEngine {
        override val state = MutableStateFlow<EngineState>(EngineState.Off)
        val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
        @Volatile var started = 0
        @Volatile var closed = 0
        override fun start() { started++; state.value = EngineState.Running(null, searching = true) }
        override fun analyse(position: Position, newGame: Boolean) { asked += position.fen }
        override fun stop() {}
        override fun close() { closed++; state.value = EngineState.Off }
    }

    private val engine = FakeEngine()
    private val puzzle = AppTestPuzzles.MATE_IN_TWO
    private val line = SolutionLine.of(puzzle)

    private fun string(@StringRes id: Int, vararg args: Any): String =
        ApplicationProvider.getApplicationContext<Context>().getString(id, *args)

    private val settings = androidx.compose.runtime.mutableStateOf(Settings())

    private fun show(): AnalysisViewModel {
        lateinit var vm: AnalysisViewModel
        rule.runOnUiThread { vm = AnalysisViewModel({ puzzle }, engine, Dispatchers.IO) }
        rule.setContent { ChessPuzzlesTheme { AnalysisScreen(vm, settings.value) } }
        rule.waitUntil(5_000) { vm.state.value.status == AnalysisStatus.READY }
        rule.waitForIdle()
        return vm
    }

    private fun square(name: String) = rule.onNodeWithTag(BoardTestTags.square(Square(name)))

    private fun describe(name: String): String =
        square(name).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)!!.single()

    private fun text(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.joinToString { it.text }

    private fun click(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test
    fun opensAfterTheOpponentsFirstMoveAndStepsThroughTheLine() {
        show()
        assertEquals("g5, black king", describe("g5"))
        rule.onNodeWithTag(AnalysisTestTags.lineMove(0)).assertIsSelected()
        assertEquals(1, engine.started)

        // Back to the stored position, before the opponent's first move.
        click(AnalysisTestTags.Previous)
        assertEquals("h6, black king", describe("h6"))
        rule.onNodeWithTag(AnalysisTestTags.First).assertIsNotEnabled()

        click(AnalysisTestTags.Next)
        click(AnalysisTestTags.Next)
        rule.waitUntil(5_000) { describe("h5") == "h5, white rook" }

        click(AnalysisTestTags.Last)
        rule.waitUntil(5_000) { describe("g7") == "g7, white queen" }
        rule.onNodeWithTag(AnalysisTestTags.Next).assertIsNotEnabled()
        // The game is over there: the result instead of the engine.
        assertEquals(string(R.string.analysis_checkmate_white), text(AnalysisTestTags.Evaluation))

        // Tapping a move goes there.
        click(AnalysisTestTags.lineMove(0))
        rule.waitUntil(5_000) { describe("b7") == "b7, white queen" }
        assertEquals(line.positions[1].fen, engine.asked.last())
    }

    @Test
    fun showsTheEvaluationDepthAndBestLine() {
        show()
        rule.onNodeWithTag(AnalysisTestTags.EngineMessage).assertIsDisplayed()
        val position = line.positions[1]
        val moves = listOf("h1h5", "g6h5", "b7g7").map(Move::fromUci)
        rule.runOnUiThread {
            engine.state.value = EngineState.Running(
                Analysis(
                    position,
                    listOf(AnalysisLine(1, 18, Evaluation.MateIn(2), ScoreBound.EXACT, moves, position.sanText(moves), null)),
                    null, null, null, null,
                ),
                searching = false,
            )
        }
        rule.waitForIdle()
        assertEquals("Mate in 2 for White", text(AnalysisTestTags.Evaluation))
        assertEquals(string(R.string.analysis_depth, 18), text(AnalysisTestTags.Depth))
        assertEquals(string(R.string.analysis_best_line, "45. Rh5+ gxh5 46. Qg7#"), text(AnalysisTestTags.BestLine))
    }

    @Test
    fun anOwnMoveStartsASideLineTheEngineFollowsAndBackToTheLineEndsIt() {
        show()
        rule.onNodeWithTag(AnalysisTestTags.BackToLine).assertIsNotEnabled()

        // Instead of Rh5+, Qb8; then Black's reply, both played on the board.
        square("b7").performClick()
        square("b8").performClick()
        rule.waitUntil(5_000) { describe("b8") == "b8, white queen" }
        rule.onNodeWithTag(AnalysisTestTags.sideMove(0)).assertIsSelected()
        assertEquals(line.positions[1].play(Move.fromUci("b7b8")).fen, engine.asked.last())

        square("d6").performClick()
        square("d5").performClick()
        rule.waitUntil(5_000) { describe("d5") == "d5, black queen" }
        assertEquals("Qd5", text(AnalysisTestTags.sideMove(1)))

        click(AnalysisTestTags.Previous)
        rule.waitUntil(5_000) { describe("d6") == "d6, black queen" }

        click(AnalysisTestTags.BackToLine)
        rule.waitUntil(5_000) { describe("b7") == "b7, white queen" }
        rule.onNodeWithTag(AnalysisTestTags.sideMove(0)).assertDoesNotExist()
        rule.onNodeWithTag(AnalysisTestTags.lineMove(0)).assertIsSelected()
        rule.onNodeWithTag(AnalysisTestTags.BackToLine).assertIsNotEnabled()
        assertEquals(line.positions[1].fen, engine.asked.last())
    }

    @Test
    fun aFailedEngineOffersARetry() {
        show()
        rule.runOnUiThread { engine.state.value = EngineState.Failed(EngineState.FailReason.STOPPED_UNEXPECTEDLY) }
        rule.waitForIdle()
        assertEquals(string(R.string.analysis_engine_stopped), text(AnalysisTestTags.EngineMessage))
        rule.onNodeWithTag(AnalysisTestTags.Retry).assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(2, engine.started)
        rule.onNodeWithTag(AnalysisTestTags.Retry).assertDoesNotExist()
    }

    @Test
    fun theEngineIsClosedWhenTheScreenGoes() {
        lateinit var vm: AnalysisViewModel
        rule.runOnUiThread { vm = AnalysisViewModel({ puzzle }, engine, Dispatchers.IO) }
        val shown = MutableStateFlow(true)
        rule.setContent {
            ChessPuzzlesTheme {
                val visible = shown.collectAsState().value
                if (visible) AnalysisScreen(vm, Settings())
            }
        }
        rule.waitUntil(5_000) { engine.started == 1 }
        shown.value = false
        rule.waitForIdle()
        assertTrue(engine.closed >= 1)
        assertEquals(EngineState.Off, engine.state.value)
    }

    @Test
    fun theBoardPositionSettingPutsTheFreeSpaceWhereItSays() {
        show()
        fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        fun gaps(): Pair<Float, Float> {
            val layout = bounds(AnalysisTestTags.Layout)
            val board = bounds(BoardTestTags.Board)
            val panel = bounds(AnalysisTestTags.Panel)
            assertTrue(board.bottom <= panel.top + 1f, "the board is above the panel: $board, $panel")
            assertTrue(panel.bottom <= layout.bottom + 1f, "nothing is cut off")
            return (board.top - layout.top) to (layout.bottom - panel.bottom)
        }
        // Top, as before: the panel fills the rest.
        var (above, below) = gaps()
        assertTrue(above < 2f && below < 2f, "top: above $above, below $below")

        settings.value = Settings(boardPlacement = io.github.osu87.chesspuzzles.data.settings.BoardPlacement.Bottom)
        rule.waitForIdle()
        gaps().let { (a, b) -> above = a; below = b }
        assertTrue(below < 2f && above > 75f, "bottom: above $above, below $below")

        settings.value = Settings(boardPlacement = io.github.osu87.chesspuzzles.data.settings.BoardPlacement.Centre)
        rule.waitForIdle()
        gaps().let { (a, b) -> above = a; below = b }
        assertTrue(above > 35f && kotlin.math.abs(above - below) <= 2f, "centre: above $above, below $below")
    }

    @Test
    fun arrowsAreDrawnOnTheAnalysisBoardAndGoWhenThePositionChanges() {
        show()
        val board = rule.onNodeWithTag(BoardTestTags.Board)
        fun at(name: String) =
            square(name).fetchSemanticsNode().boundsInRoot.center - board.fetchSemanticsNode().boundsInRoot.topLeft
        fun arrows(): List<String> =
            rule.onNodeWithTag(BoardTestTags.Arrows).fetchSemanticsNode().config.getOrNull(BoardSemantics.Arrows)!!
        val asked = engine.asked.size

        board.performTouchInput { longClick(at("b7")) }
        board.performTouchInput { touch(at("b8")) }
        board.performTouchInput { doubleClick(at("g6")) }
        board.performTouchInput { touch(at("h5")) }

        assertEquals(listOf("b7b8", "g6h5"), arrows())
        assertEquals("b8, empty", describe("b8"))
        rule.onNodeWithTag(AnalysisTestTags.sideMove(0)).assertDoesNotExist()
        assertEquals(asked, engine.asked.size, "an arrow is not a move: the engine is not asked again")

        // Stepping through the moves shows another position, without the arrows.
        click(AnalysisTestTags.Previous)
        rule.waitUntil(5_000) { describe("h6") == "h6, black king" }
        assertEquals(emptyList(), arrows())

        // Settings > Board > Draw arrows with: hold only.
        settings.value = Settings(arrowGesture = ArrowGesture.Hold)
        rule.waitForIdle()
        board.performTouchInput { doubleClick(at("b7")) }
        board.performTouchInput { touch(at("b8")) }
        assertEquals(emptyList(), arrows())
    }
}
