package io.github.osu87.chesspuzzles.ui.puzzle

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleSupplier
import io.github.osu87.chesspuzzles.data.settings.BoardPlacement
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.ui.board.BoardTestTags
import io.github.osu87.chesspuzzles.ui.theme.ChessPuzzlesTheme
import kotlin.math.abs
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Settings > Board > Board position on the puzzle screen, in portrait. On the emulator. */
@RunWith(AndroidJUnit4::class)
class BoardPositionTest {

    @get:Rule
    val rule = createComposeRule()

    private val settings = mutableStateOf(Settings())

    private fun show(placement: BoardPlacement) {
        settings.value = Settings(boardPlacement = placement)
        lateinit var vm: PuzzleViewModel
        val queue = ArrayDeque(listOf(AppTestPuzzles.MATE_IN_TWO))
        rule.runOnUiThread { vm = PuzzleViewModel(PuzzleSupplier { queue.removeFirstOrNull() }, FakeRecorder()) }
        rule.setContent { ChessPuzzlesTheme { PuzzleScreen(vm, settings.value) } }
        rule.waitUntil(5_000) { vm.state.value.status == PuzzleStatus.YOUR_TURN }
        rule.waitForIdle()
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    /** The free space above the board and below its buttons, in pixels. */
    private fun gaps(): Pair<Float, Float> {
        val layout = bounds(PuzzleTestTags.Layout)
        val board = bounds(BoardTestTags.Board)
        val controls = bounds(PuzzleTestTags.Controls)
        val next = bounds(PuzzleTestTags.Next)
        assertTrue(board.bottom <= controls.top + 1f, "the board is above its buttons: $board, $controls")
        assertTrue(next.bottom <= layout.bottom + 1f && board.top >= layout.top - 1f, "nothing is cut off")
        return (board.top - layout.top) to (layout.bottom - controls.bottom)
    }

    @Test
    fun topLeavesTheSpaceAtTheBottom() {
        show(BoardPlacement.Top)
        val (above, below) = gaps()
        assertTrue(above < 2f, "above $above")
        assertTrue(below > 150f, "below $below")
    }

    @Test
    fun centrePutsTheSameSpaceAboveAndBelow() {
        show(BoardPlacement.Centre)
        val (above, below) = gaps()
        assertTrue(above > 75f, "above $above")
        assertTrue(abs(above - below) <= 2f, "above $above, below $below")
    }

    @Test
    fun bottomPutsTheBoardAndButtonsAgainstTheBottomEdge() {
        show(BoardPlacement.Bottom)
        val (above, below) = gaps()
        assertTrue(below < 2f, "below $below")
        assertTrue(above > 150f, "above $above")
    }

    @Test
    fun aChangeShowsStraightAway() {
        show(BoardPlacement.Top)
        val top = bounds(BoardTestTags.Board).top
        settings.value = Settings(boardPlacement = BoardPlacement.Bottom)
        rule.waitForIdle()
        val bottom = bounds(BoardTestTags.Board).top
        assertTrue(bottom > top + 150f, "top $top, then $bottom")
        settings.value = Settings(boardPlacement = BoardPlacement.Centre)
        rule.waitForIdle()
        val centre = bounds(BoardTestTags.Board).top
        assertTrue(centre > top + 75f && centre < bottom - 75f, "top $top, centre $centre, bottom $bottom")
    }

    @Test
    fun awayFromTheTopTheBoardStaysPutWhenTheTextUnderItGetsShorter() {
        lateinit var vm: PuzzleViewModel
        settings.value = Settings(boardPlacement = BoardPlacement.Bottom)
        val queue = ArrayDeque(listOf(AppTestPuzzles.MATE_IN_TWO, AppTestPuzzles.TWO_MATES))
        rule.runOnUiThread { vm = PuzzleViewModel(PuzzleSupplier { queue.removeFirstOrNull() }, FakeRecorder()) }
        rule.setContent { ChessPuzzlesTheme { PuzzleScreen(vm, settings.value) } }
        rule.waitUntil(5_000) { vm.state.value.status == PuzzleStatus.YOUR_TURN }
        val solving = bounds(BoardTestTags.Board).top

        // Showing the solution ends the puzzle: the result lines come and the buttons change.
        rule.onNodeWithTag(PuzzleTestTags.Solution).performClick()
        rule.waitUntil(10_000) { vm.state.value.status == PuzzleStatus.SOLUTION_SHOWN }
        rule.waitForIdle()
        val ended = bounds(BoardTestTags.Board).top
        assertTrue(ended <= solving + 1f, "taller text below only moves the board up: $solving, then $ended")

        // The next puzzle has less text under the board, but the board stays where it was.
        rule.onNodeWithTag(PuzzleTestTags.Next).performClick()
        rule.waitUntil(5_000) { vm.state.value.status == PuzzleStatus.YOUR_TURN }
        rule.waitForIdle()
        assertTrue(abs(bounds(BoardTestTags.Board).top - ended) <= 1f, "$ended, then ${bounds(BoardTestTags.Board).top}")
    }
}
