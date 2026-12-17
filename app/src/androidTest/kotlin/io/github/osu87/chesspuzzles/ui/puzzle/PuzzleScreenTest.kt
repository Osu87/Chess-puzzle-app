package io.github.osu87.chesspuzzles.ui.puzzle

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.lerp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.ui.RatingText
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleSupplier
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.ui.board.BoardSemantics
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

    private val recorder = FakeRecorder()

    private fun show(
        vararg puzzles: Puzzle,
        settings: Settings = Settings(),
        onAnalyse: ((String) -> Unit)? = null,
    ): PuzzleViewModel {
        val queue = ArrayDeque(puzzles.toList())
        lateinit var vm: PuzzleViewModel
        rule.runOnUiThread {
            vm = PuzzleViewModel(
                PuzzleSupplier { queue.removeFirstOrNull() },
                recorder,
                playerRating = recorder.ratingFlow,
                lookBack = recorder.lookBack(*puzzles),
            )
        }
        rule.setContent { ChessPuzzlesTheme { PuzzleScreen(vm, settings, onAnalyse = onAnalyse) } }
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
    fun aFinishedPuzzleOffersTheAnalysisBoard() {
        val queue = ArrayDeque(listOf(AppTestPuzzles.MATE_IN_TWO))
        lateinit var vm: PuzzleViewModel
        val opened = ArrayList<String>()
        rule.runOnUiThread { vm = PuzzleViewModel(PuzzleSupplier { queue.removeFirstOrNull() }, recorder) }
        rule.setContent { ChessPuzzlesTheme { PuzzleScreen(vm, Settings(), onAnalyse = { opened += it }) } }
        waitForStatus(string(R.string.puzzle_your_turn, white))
        rule.onNodeWithTag(PuzzleTestTags.Analyse).assertDoesNotExist()

        rule.onNodeWithTag(PuzzleTestTags.Solution).performClick()
        waitForStatus(string(R.string.puzzle_solution_shown))
        rule.onNodeWithTag(PuzzleTestTags.Analyse).assertIsDisplayed().performClick()
        assertEquals(listOf(AppTestPuzzles.MATE_IN_TWO.id), opened)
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

    private fun text(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.joinToString { it.text }

    @Test
    fun aSolveShowsTheRatingChangeAndTheNewRating() {
        show(AppTestPuzzles.MATE_IN_TWO)
        waitForStatus(string(R.string.puzzle_your_turn, white))
        tap("h1", "h5")
        rule.onNodeWithTag(PuzzleTestTags.RatingChange).assertDoesNotExist()
        rule.waitUntil(5_000) { describe("h5") == "h5, black pawn" }
        tap("b7", "g7")
        waitForStatus(string(R.string.puzzle_solved))
        rule.waitUntil(5_000) { rule.onAllNodesWithTag(PuzzleTestTags.RatingChange).fetchSemanticsNodes().isNotEmpty() }
        val after = recorder.rating
        val expected = string(
            R.string.puzzle_rating_change,
            string(R.string.puzzle_result_win),
            RatingText.change(PlayerRating.NEW_PLAYER, after),
        )
        assertEquals(expected, text(PuzzleTestTags.RatingChange))
        assert(expected.contains("+")) { expected }
        // The new rating is said once, on the rating line, not again in the result line.
        val newRating = string(R.string.puzzle_player_rating, RatingText.of(after))
        rule.waitUntil(5_000) { text(PuzzleTestTags.PlayerRating) == newRating }
        assert(!expected.contains(RatingText.of(after))) { expected }
        // Over: only the next puzzle is left.
        rule.onNodeWithTag(PuzzleTestTags.Hint).assertDoesNotExist()
        rule.onNodeWithTag(PuzzleTestTags.Solution).assertDoesNotExist()
    }

    @Test
    fun theHintButtonHighlightsThePieceToMove() {
        val vm = show(AppTestPuzzles.MATE_IN_TWO)
        waitForStatus(string(R.string.puzzle_your_turn, white))
        rule.onNodeWithTag(PuzzleTestTags.Hint).assertIsEnabled().performClick()
        waitForStatus(string(R.string.puzzle_hint))
        assertEquals(Square("h1"), vm.state.value.highlights.hint)
        rule.onNodeWithTag(PuzzleTestTags.Hint).assertIsNotEnabled()

        tap("h1", "h5")
        rule.waitUntil(5_000) { describe("h5") == "h5, black pawn" }
        tap("b7", "g7")
        waitForStatus(string(R.string.puzzle_solved))
        rule.waitUntil(5_000) { recorder.attempts.isNotEmpty() }
        assertEquals(PuzzleResult.DRAW, recorder.attempts.single().result)
    }

    @Test
    fun showSolutionPlaysTheMovesThenOnlyNextIsLeft() {
        show(AppTestPuzzles.MATE_IN_TWO)
        waitForStatus(string(R.string.puzzle_your_turn, white))
        rule.onNodeWithTag(PuzzleTestTags.Solution).performClick()
        waitForStatus(string(R.string.puzzle_showing_solution))
        rule.onNodeWithTag(PuzzleTestTags.Hint).assertIsNotEnabled()

        // One move at a time: the rook, then the pawn takes it, then the queen mates.
        rule.waitUntil(5_000) { describe("h5") == "h5, white rook" }
        assertEquals("b7, white queen", describe("b7"))
        rule.waitUntil(5_000) { describe("h5") == "h5, black pawn" }
        assertEquals("b7, white queen", describe("b7"))
        rule.waitUntil(5_000) { describe("g7") == "g7, white queen" }
        waitForStatus(string(R.string.puzzle_solution_shown))
        rule.onNodeWithTag(PuzzleTestTags.Hint).assertDoesNotExist()
        rule.onNodeWithTag(PuzzleTestTags.Solution).assertDoesNotExist()
        rule.onNodeWithTag(PuzzleTestTags.Next).assertIsEnabled()
        assertEquals(PuzzleResult.LOSS, recorder.attempts.single().result)
        assert(text(PuzzleTestTags.RatingChange).startsWith(string(R.string.puzzle_result_loss)))
    }

    @Test
    fun theRatingLineIsThereBeforeTheFirstMoveAndChangesWithTheResult() {
        recorder.rating = PlayerRating(1614.0, 150.0, 0.06)
        show(AppTestPuzzles.MATE_IN_TWO)
        // Before the opponent's first move, written as on Home: provisional, so with "?".
        waitForStatus(string(R.string.puzzle_you_play, white))
        assertEquals(string(R.string.puzzle_player_rating, "1614?"), text(PuzzleTestTags.PlayerRating))
        rule.onNodeWithTag(PuzzleTestTags.PlayerRating).assertIsDisplayed()

        waitForStatus(string(R.string.puzzle_your_turn, white))
        tap("b7", "b8") // wrong: a loss, written at once
        rule.waitUntil(5_000) { recorder.attempts.isNotEmpty() }
        val after = recorder.rating
        assert(after.rating < 1614.0)
        val expected = string(R.string.puzzle_player_rating, RatingText.of(after))
        rule.waitUntil(5_000) { text(PuzzleTestTags.PlayerRating) == expected }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag(PuzzleTestTags.RatingChange).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(
            string(R.string.puzzle_rating_change, string(R.string.puzzle_result_loss), RatingText.change(PlayerRating(1614.0, 150.0, 0.06), after)),
            text(PuzzleTestTags.RatingChange),
        )
    }

    @Test
    fun previousShowsTheLastPuzzleAsItEndedAndNextComesBackLeavingTheRatingAndHistoryAlone() {
        val analysed = ArrayList<String>()
        show(AppTestPuzzles.MATE_IN_TWO, AppTestPuzzles.TWO_MATES, onAnalyse = { analysed += it })
        waitForStatus(string(R.string.puzzle_your_turn, white))
        rule.onNodeWithTag(PuzzleTestTags.Previous).assertIsNotEnabled()
        tap("h1", "h5")
        rule.waitUntil(5_000) { describe("h5") == "h5, black pawn" }
        tap("b7", "g7")
        waitForStatus(string(R.string.puzzle_solved))
        rule.waitUntil(5_000) { recorder.attempts.isNotEmpty() }
        rule.onNodeWithTag(PuzzleTestTags.Next).performClick()
        waitForStatus(string(R.string.puzzle_your_turn, white))
        val ratingLine = text(PuzzleTestTags.PlayerRating)
        val attempts = recorder.attempts.toList()
        val rating = recorder.rating

        rule.waitUntil(5_000) { runCatching { rule.onNodeWithTag(PuzzleTestTags.Previous).assertIsEnabled() }.isSuccess }
        rule.onNodeWithTag(PuzzleTestTags.Previous).performClick()
        waitForStatus(string(R.string.puzzle_looking_back))
        assertEquals(string(R.string.puzzle_earlier_result, string(R.string.puzzle_result_win)), text(PuzzleTestTags.EarlierResult))
        assertEquals("g7, white queen", describe("g7"))
        rule.onNodeWithTag(PuzzleTestTags.Analyse).assertIsDisplayed().performClick()
        assertEquals(listOf(AppTestPuzzles.MATE_IN_TWO.id), analysed)
        rule.onNodeWithTag(PuzzleTestTags.Hint).assertDoesNotExist()
        rule.onNodeWithTag(PuzzleTestTags.Previous).assertIsNotEnabled()
        rule.onNodeWithTag(PuzzleTestTags.StepForward).assertIsNotEnabled()
        // Step back one move: the queen is home again.
        rule.onNodeWithTag(PuzzleTestTags.StepBack).performClick()
        rule.waitUntil(5_000) { describe("b7") == "b7, white queen" }
        assertEquals(ratingLine, text(PuzzleTestTags.PlayerRating))

        rule.onNodeWithTag(PuzzleTestTags.Next).performClick()
        waitForStatus(string(R.string.puzzle_your_turn, white))
        // The same unfinished puzzle: Black's king went to a8, the rook is still on h1.
        assertEquals("a8, black king", describe("a8"))
        assertEquals("h1, white rook", describe("h1"))
        assertEquals(ratingLine, text(PuzzleTestTags.PlayerRating))
        assertEquals(attempts, recorder.attempts)
        assertEquals(rating, recorder.rating)
        assertEquals(1, recorder.results)
    }

    // --- Arrows ---

    private val board get() = rule.onNodeWithTag(BoardTestTags.Board)

    private fun at(name: String) =
        square(name).fetchSemanticsNode().boundsInRoot.center - board.fetchSemanticsNode().boundsInRoot.topLeft

    private fun arrows(): List<String> =
        rule.onNodeWithTag(BoardTestTags.Arrows).fetchSemanticsNode().config.getOrNull(BoardSemantics.Arrows)!!

    private fun holdThenTap(from: String, to: String) {
        val start = at(from)
        val end = at(to)
        board.performTouchInput { longClick(start) }
        board.performTouchInput { click(end) }
    }

    private fun doubleTapThenTap(from: String, to: String) {
        val start = at(from)
        val end = at(to)
        board.performTouchInput { doubleClick(start) }
        board.performTouchInput { click(end) }
    }

    @Test
    fun arrowsAreNotMovesAndGoWithAMoveAndWithTheNextPuzzle() {
        show(AppTestPuzzles.MATE_IN_TWO, AppTestPuzzles.TWO_MATES)
        waitForStatus(string(R.string.puzzle_your_turn, white))
        val rating = recorder.rating

        // The right move and a wrong one, both drawn, neither played.
        holdThenTap("h1", "h5")
        doubleTapThenTap("b7", "b8")
        // A black piece too, to a square it cannot reach.
        holdThenTap("d6", "h2")
        assertEquals(listOf("h1h5", "b7b8", "d6h2"), arrows())
        assertEquals(string(R.string.puzzle_your_turn, white), status())
        assertEquals("b8, empty", describe("b8"))
        assertEquals("h5, empty", describe("h5"))
        assertEquals(0, recorder.results)
        assertEquals(rating, recorder.rating)

        tap("h1", "h5")
        assertEquals(string(R.string.puzzle_correct), status())
        assertEquals(emptyList(), arrows())

        // The reply comes; an arrow drawn after it stays until the next move.
        rule.waitUntil(5_000) { describe("h5") == "h5, black pawn" }
        holdThenTap("b7", "g7")
        assertEquals(listOf("b7g7"), arrows())
        drag("b7", "g7")
        waitForStatus(string(R.string.puzzle_solved))
        assertEquals(emptyList(), arrows())
        assertEquals(1, recorder.results)
        val solved = recorder.rating

        // The finished board still takes arrows; the next puzzle starts with none.
        doubleTapThenTap("g7", "a1")
        assertEquals(listOf("g7a1"), arrows())
        rule.onNodeWithTag(PuzzleTestTags.Next).performClick()
        waitForStatus(string(R.string.puzzle_your_turn, white))
        assertEquals(emptyList(), arrows())
        assertEquals(1, recorder.results)
        assertEquals(solved, recorder.rating)
    }
}
