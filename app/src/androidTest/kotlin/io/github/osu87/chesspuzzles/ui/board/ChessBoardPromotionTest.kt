package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The choice of piece when a pawn promotes. Runs on an emulator or phone. */
@RunWith(AndroidJUnit4::class)
class ChessBoardPromotionTest {

    @get:Rule
    val rule = createComposeRule()

    // White pawns on a7 and h7 can promote; the a-pawn can also take the knight on b8.
    private val harness by lazy { BoardHarness(rule, BoardPosition.fromFen("1n2k3/P6P/8/8/8/8/p7/4K3")) }

    private fun option(type: PieceType) = rule.onNodeWithTag(BoardTestTags.promotion(type))

    private fun assertChooserClosed() {
        for (type in PieceType.entries) option(type).assertDoesNotExist()
        rule.onNodeWithTag(BoardTestTags.PromotionCancel).assertDoesNotExist()
    }

    @Test
    fun promotingShowsAChoiceOfFourPieces() {
        harness.show()
        assertChooserClosed()

        harness.tap("a7")
        harness.tap("a8")

        option(PieceType.Queen).assertIsDisplayed().assertHasClickAction().assertContentDescriptionEquals("Promote to queen")
        option(PieceType.Rook).assertIsDisplayed().assertHasClickAction().assertContentDescriptionEquals("Promote to rook")
        option(PieceType.Bishop).assertIsDisplayed().assertHasClickAction().assertContentDescriptionEquals("Promote to bishop")
        option(PieceType.Knight).assertIsDisplayed().assertHasClickAction().assertContentDescriptionEquals("Promote to knight")
        option(PieceType.King).assertDoesNotExist()
        option(PieceType.Pawn).assertDoesNotExist()
        // Nothing is reported until a piece is chosen.
        assertEquals(emptyList(), harness.reported())
    }

    @Test
    fun theChoiceStartsOnThePromotionSquareAndRunsDownTheFile() {
        harness.show()

        harness.tap("a7")
        harness.tap("a8")

        assertEquals(harness.bounds("a8"), option(PieceType.Queen).fetchSemanticsNode().boundsInRoot)
        assertEquals(harness.bounds("a7"), option(PieceType.Knight).fetchSemanticsNode().boundsInRoot)
        assertEquals(harness.bounds("a6"), option(PieceType.Rook).fetchSemanticsNode().boundsInRoot)
        assertEquals(harness.bounds("a5"), option(PieceType.Bishop).fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun onAFlippedBoardTheChoiceRunsUpFromTheBottomEdge() {
        harness.bottomSide = PieceColor.Black
        harness.show()

        harness.tap("h7")
        harness.tap("h8")

        // h8 is now in the bottom-left corner, so the other pieces are above it.
        assertEquals(harness.bounds("h8"), option(PieceType.Queen).fetchSemanticsNode().boundsInRoot)
        assertEquals(harness.bounds("h7"), option(PieceType.Knight).fetchSemanticsNode().boundsInRoot)
        assertEquals(harness.bounds("h6"), option(PieceType.Rook).fetchSemanticsNode().boundsInRoot)
        assertEquals(harness.bounds("h5"), option(PieceType.Bishop).fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun theChosenPieceIsReportedWithTheMove() {
        harness.show()

        harness.tap("a7")
        harness.tap("a8")
        option(PieceType.Rook).performClick()

        assertEquals(listOf("a7a8r"), harness.reported())
        assertEquals(PieceType.Rook, harness.moves.single().promotion)
        assertEquals("a8, white rook", harness.describe("a8"))
        assertEquals("a7, empty", harness.describe("a7"))
        assertChooserClosed()
    }

    @Test
    fun everyPieceInTheChoiceCanBeChosen() {
        val start = harness.position
        harness.show()
        for ((type, letter) in listOf(PieceType.Queen to "q", PieceType.Knight to "n", PieceType.Rook to "r", PieceType.Bishop to "b")) {
            harness.change {
                moves.clear()
                position = start
            }

            harness.tap("h7")
            harness.tap("h8")
            option(type).performClick()

            assertEquals(listOf("h7h8$letter"), harness.reported())
            assertEquals("h8, white ${type.name.lowercase()}", harness.describe("h8"))
        }
    }

    @Test
    fun promotingByDraggingOntoACaptureAsksTooAndReportsTheChoice() {
        harness.show()

        harness.drag("a7", "b8")

        option(PieceType.Queen).assertIsDisplayed()
        assertEquals(emptyList(), harness.reported())
        // The choice is over b8, where the pawn was dropped.
        assertEquals(harness.bounds("b8"), option(PieceType.Queen).fetchSemanticsNode().boundsInRoot)

        option(PieceType.Knight).performClick()

        assertEquals(listOf("a7b8n"), harness.reported())
        assertEquals("b8, white knight", harness.describe("b8"))
        assertEquals("a7, empty", harness.describe("a7"))
        assertChooserClosed()
    }

    @Test
    fun tappingElsewhereCancelsAndThePawnGoesBack() {
        harness.show()
        val before = harness.picture()

        harness.tap("a7")
        harness.tap("a8")
        option(PieceType.Queen).assertIsDisplayed()
        // e3 is far from the four pieces: the tap lands on the dimmed board.
        harness.tap("e3")

        assertChooserClosed()
        assertEquals(emptyList(), harness.reported())
        assertEquals("a7, white pawn", harness.describe("a7"))
        assertEquals("a8, empty", harness.describe("a8"))
        assertEquals(true, harness.picture().sameAs(before))
    }

    @Test
    fun cancellingAPromotionWithACapturePutsBothPiecesBack() {
        harness.show()
        val before = harness.picture()

        harness.drag("a7", "b8")
        rule.onNodeWithTag(BoardTestTags.PromotionCancel).assertHasClickAction()
        harness.tap("h1")

        assertChooserClosed()
        assertEquals(emptyList(), harness.reported())
        assertEquals("a7, white pawn", harness.describe("a7"))
        assertEquals("b8, black knight", harness.describe("b8"))
        assertEquals(true, harness.picture().sameAs(before))
    }

    @Test
    fun afterCancellingThePawnCanPromoteAgain() {
        harness.show()

        harness.tap("a7")
        harness.tap("a8")
        harness.tap("e3")
        harness.tap("a7")
        harness.tap("a8")
        option(PieceType.Bishop).performClick()

        assertEquals(listOf("a7a8b"), harness.reported())
        assertEquals("a8, white bishop", harness.describe("a8"))
    }

    @Test
    fun aBlackPawnPromotesAtTheBottomWithBlackPieces() {
        harness.movableSide = PieceColor.Black
        harness.show()

        harness.tap("a2")
        harness.tap("a1")

        // a1 is at the bottom, so the choice runs up the file.
        assertEquals(harness.bounds("a1"), option(PieceType.Queen).fetchSemanticsNode().boundsInRoot)
        assertEquals(harness.bounds("a4"), option(PieceType.Bishop).fetchSemanticsNode().boundsInRoot)
        option(PieceType.Queen).performClick()

        assertEquals(listOf("a2a1q"), harness.reported())
        assertEquals("a1, black queen", harness.describe("a1"))
    }

    @Test
    fun anOrdinaryMoveDoesNotAsk() {
        val harness = BoardHarness(rule, BoardPosition.Start)
        harness.show()

        harness.tap("e2")
        harness.tap("e4")

        assertChooserClosed()
        assertEquals(listOf("e2e4"), harness.reported())
        // The caller is asked once whether the move promotes, and only for a move that is made.
        assertEquals(1, harness.promotionQuestions)
    }
}
