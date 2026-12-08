package io.github.osu87.chesspuzzles.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.data.engine.AnalysisEngine
import io.github.osu87.chesspuzzles.data.engine.EngineState
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleSupplier
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.ui.analysis.AnalysisScreen
import io.github.osu87.chesspuzzles.ui.analysis.AnalysisStatus
import io.github.osu87.chesspuzzles.ui.analysis.AnalysisViewModel
import io.github.osu87.chesspuzzles.ui.board.BoardTestTags
import io.github.osu87.chesspuzzles.ui.board.BoardTexture
import io.github.osu87.chesspuzzles.ui.board.BoardThemes
import io.github.osu87.chesspuzzles.ui.board.PieceSetCatalog
import io.github.osu87.chesspuzzles.ui.board.SvgPieceStore
import io.github.osu87.chesspuzzles.ui.puzzle.AppTestPuzzles
import io.github.osu87.chesspuzzles.ui.puzzle.FakeRecorder
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleScreen
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleViewModel
import io.github.osu87.chesspuzzles.ui.theme.ChessPuzzlesTheme
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The puzzle and analysis boards take the board theme and piece set from the settings, and change
 * the moment a setting does, with the puzzle left as it was. On the emulator.
 */
@RunWith(AndroidJUnit4::class)
class BoardFollowsSettingsTest {

    @get:Rule
    val rule = createComposeRule()

    private var settings by mutableStateOf(Settings())
    private val pixels = BoardPixels(rule)

    /** Lichess 01O3y after Black's Kg5: a8 (light) and b8 (dark) are empty, b7 holds the white queen. */
    private fun showPuzzle() {
        lateinit var vm: PuzzleViewModel
        rule.runOnUiThread { vm = PuzzleViewModel(PuzzleSupplier { AppTestPuzzles.MATE_IN_TWO }, FakeRecorder()) }
        rule.setContent { ChessPuzzlesTheme { PuzzleScreen(vm, settings) } }
        rule.waitUntil(10_000) { vm.state.value.movableSide != null }
        settle()
    }

    private class IdleEngine : AnalysisEngine {
        override val state = MutableStateFlow<EngineState>(EngineState.Off)
        override fun start() {}
        override fun analyse(position: Position, newGame: Boolean) {}
        override fun stop() {}
        override fun close() {}
    }

    private fun showAnalysis() {
        lateinit var vm: AnalysisViewModel
        rule.runOnUiThread { vm = AnalysisViewModel({ AppTestPuzzles.MATE_IN_TWO }, IdleEngine(), Dispatchers.IO) }
        rule.setContent { ChessPuzzlesTheme { AnalysisScreen(vm, settings) } }
        rule.waitUntil(10_000) { vm.state.value.status == AnalysisStatus.READY }
        settle()
    }

    /** Waits until the board is drawn and every piece set in use has been drawn too. */
    private fun settle() {
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(BoardTestTags.Board).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.waitUntil(10_000) { SvgPieceStore.isIdle }
        rule.waitForIdle()
    }

    private fun change(block: Settings.() -> Settings) {
        rule.runOnUiThread { settings = settings.block() }
        settle()
    }

    private fun checkThemes() {
        for (theme in BoardThemes.all) {
            change { copy(boardThemeId = theme.id) }
            val light = pixels.middleOf("a8")
            val dark = pixels.middleOf("b8")
            if (theme.texture == BoardTexture.Flat) {
                assertTrue(light.near(theme.lightSquare), "${theme.id}: a8 is $light")
                assertTrue(dark.near(theme.darkSquare), "${theme.id}: b8 is $dark")
            } else {
                // Wood: shaded and grained, so near its base colours but never one flat colour.
                assertTrue(light.near(theme.lightSquare, 0.2f), "${theme.id}: a8 is $light")
                assertTrue(dark.near(theme.darkSquare, 0.2f), "${theme.id}: b8 is $dark")
                assertTrue(pixels.square("a8").toSet().size > 10, "${theme.id}: a8 is one flat colour")
            }
        }
    }

    private fun checkPieceSets() {
        val pictures = PieceSetCatalog.SHIPPED_IDS.map { id ->
            change { copy(pieceSetId = id) }
            id to pixels.square("b7").toList()
        }
        for ((index, first) in pictures.withIndex()) {
            for (second in pictures.drop(index + 1)) {
                assertFalse(first.second == second.second, "${first.first} and ${second.first} look the same")
            }
        }
        // Back to the first: the same picture as before.
        change { copy(pieceSetId = pictures.first().first) }
        assertTrue(pixels.square("b7").toList() == pictures.first().second)
    }

    @Test
    fun thePuzzleBoardTakesEachThemeAtOnce() {
        showPuzzle()
        checkThemes()
    }

    @Test
    fun thePuzzleBoardTakesEachPieceSetAtOnce() {
        showPuzzle()
        checkPieceSets()
    }

    @Test
    fun theAnalysisBoardFollowsTheSettingsToo() {
        showAnalysis()
        checkThemes()
        checkPieceSets()
    }
}
