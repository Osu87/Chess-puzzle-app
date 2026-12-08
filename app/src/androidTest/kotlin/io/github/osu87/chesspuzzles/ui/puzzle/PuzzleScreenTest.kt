package io.github.osu87.chesspuzzles.ui.puzzle

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.lerp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleSupplier
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.ui.board.BoardTestTags
import io.github.osu87.chesspuzzles.ui.board.PieceType
import io.github.osu87.chesspuzzles.ui.board.Square
import io.github.osu87.chesspuzzles.ui.theme.ChessPuzzlesTheme
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The puzzle screen with fixed puzzles, driven by taps and drags. On the emulator. */
@RunWith(AndroidJUnit4::class)
class PuzzleScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private fun string(@StringRes id: Int, vararg args: Any): String =
        ApplicationProvider.getApplicationContext<android.content.Context>().getString(id, *args)

    private fun show(vararg puzzles: Puzzle, settings: Settings = Settings()): PuzzleViewModel {
        val queue = ArrayDeque(puzzles.toList())
        lateinit var vm: PuzzleViewModel
        rule.runOnUiThread { vm = PuzzleViewModel(PuzzleSupplier { queue.removeFirstOrNull() }) }
        rule.setContent { ChessPuzzlesTheme { PuzzleScreen(vm, settings) } }
        return vm
    }

    private fun status(): String =
        rule.onNodeWithTag(PuzzleTestTags.Status).fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.Text)!!.joinToString { it.text }

    private fun waitForStatus(text: String) {
        rule.waitUntil(5_000) { runCatching { status() == text }.getOrDefault(false) }
    }

    private fun square(name: String) = rule.onNodeWithTag(BoardTestTags.square(Square(name)))

    private fun describe(name: String): String =
        square(name).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)!!.single()

    private fun tap(from: String, to: String) {
        square(from).performClick()
        square(to).performClick()
    }

    private fun drag(from: String, to: String) {
        val board = rule.onNodeWithTag(BoardTestTags.Board)
        val origin = board.fetchSemanticsNode().boundsInRoot.topLeft
        val start = square(from).fetchSemanticsNode().boundsInRoot.center - origin
        val end = square(to).fetchSemanticsNode().boundsInRoot.center - origin
        board.performTouchInput {
            down(start)
            for (step in 1..8) moveTo(lerp(start, end, step / 8f))
            up()
        }
    }

    private val white get() = string(R.string.side_white)

    @Test
    fun theOpponentsFirstMoveIsPlayedThenTheRightMovesSolveIt() {
        show(AppTestPuzzles.MATE_IN_TWO)
        waitForStatus(string(R.string.puzzle_you_play, white))

        // Black's Kg5 arrives by itself.
        waitForStatus(string(R.string.puzzle_your_turn, white))
        assertEquals("g5, black king", describe("g5"))
        assertEquals("h6, empty", describe("h6"))

        tap("h1", "h5")
        assertEquals(string(R.string.puzzle_correct), status())
        // The reply: gxh5.
        rule.waitUntil(5_000) { describe("h5") == "h5, black pawn" }
        rule.onNodeWithTag(PuzzleTestTags.Rating).assertDoesNotExist()

        drag("b7", "g7")
        waitForStatus(string(R.string.puzzle_solved))
        rule.onNodeWithTag(PuzzleTestTags.Rating).assertIsDisplayed()
        assertEquals(string(R.string.puzzle_rating, 1523), rule.onNodeWithTag(PuzzleTestTags.Rating)
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.single().text)
    }

    @Test
    fun aWrongMoveIsMarkedThenTakenBack() {
        show(AppTestPuzzles.MATE_IN_TWO)
        waitForStatus(string(R.string.puzzle_your_turn, white))

        tap("b7", "b8")
        assertEquals(string(R.string.puzzle_wrong), status())
        assertEquals("b8, white queen", describe("b8"))

        // Taken back: the queen is home again and the player tries again.
        rule.waitUntil(5_000) { describe("b7") == "b7, white queen" }
        assertEquals("b8, empty", describe("b8"))
        assertEquals(string(R.string.puzzle_wrong), status())

        tap("h1", "h5")
        assertEquals(string(R.string.puzzle_correct), status())
    }

    @Test
    fun promotionShowsTheChoiceAndTheWrongPieceIsWrong() {
        show(AppTestPuzzles.PROMOTION)
        waitForStatus(string(R.string.puzzle_your_turn, white))
        tap("f3", "c6")
        rule.waitUntil(5_000) { describe("a6") == "a6, black rook" }
        tap("d6", "d7")
        rule.waitUntil(5_000) { describe("c6") == "c6, black rook" }

        tap("d7", "d8")
        for (type in listOf(PieceType.Queen, PieceType.Rook, PieceType.Bishop, PieceType.Knight)) {
            rule.onNodeWithTag(BoardTestTags.promotion(type)).assertIsDisplayed()
        }
        rule.onNodeWithTag(BoardTestTags.promotion(PieceType.Rook)).performClick()
        rule.waitForIdle()
        assertEquals(string(R.string.puzzle_wrong), status())
        rule.waitUntil(5_000) { describe("d7") == "d7, white pawn" }

        tap("d7", "d8")
        rule.onNodeWithTag(BoardTestTags.promotion(PieceType.Queen)).performClick()
        waitForStatus(string(R.string.puzzle_solved))
        assertEquals("d8, white queen", describe("d8"))
    }

    @Test
    fun eitherMateSolvesAPuzzleWithTwoMatingMoves() {
        val vm = show(AppTestPuzzles.TWO_MATES, AppTestPuzzles.TWO_MATES.copy(id = "twoMates2"))
        waitForStatus(string(R.string.puzzle_your_turn, white))
        tap("c2", "c8") // not the stored move, but mate
        waitForStatus(string(R.string.puzzle_solved))

        rule.onNodeWithTag(PuzzleTestTags.Next).performClick()
        waitForStatus(string(R.string.puzzle_your_turn, white))
        tap("h1", "h8") // the stored move
        waitForStatus(string(R.string.puzzle_solved))
        assertEquals(PuzzleStatus.SOLVED, vm.state.value.status)
    }

    @Test
    fun theBoardIsTurnedToTheSolverAndCanBeFlipped() {
        show(AppTestPuzzles.BLACK_SOLVES)
        waitForStatus(string(R.string.puzzle_you_play, string(R.string.side_black)))
        // Black at the bottom: h1 is in the top-left corner.
        val h1 = square("h1").fetchSemanticsNode().boundsInRoot
        val a8 = square("a8").fetchSemanticsNode().boundsInRoot
        assert(h1.top < a8.top && h1.left < a8.left)

        rule.onNodeWithTag(PuzzleTestTags.Flip).performClick()
        rule.waitForIdle()
        val h1Flipped = square("h1").fetchSemanticsNode().boundsInRoot
        val a8Flipped = square("a8").fetchSemanticsNode().boundsInRoot
        assert(h1Flipped.top > a8Flipped.top && h1Flipped.left > a8Flipped.left)

        waitForStatus(string(R.string.puzzle_your_turn, string(R.string.side_black)))
        tap("g3", "f2")
        waitForStatus(string(R.string.puzzle_solved))
    }

    @Test
    fun withoutAnimationsItStillWorks() {
        show(AppTestPuzzles.MATE_IN_TWO, settings = Settings(showCoordinates = false, animatePieces = false))
        waitForStatus(string(R.string.puzzle_your_turn, white))
        tap("h1", "h5")
        rule.waitUntil(5_000) { describe("h5") == "h5, black pawn" }
        tap("b7", "g7")
        waitForStatus(string(R.string.puzzle_solved))
    }
}
