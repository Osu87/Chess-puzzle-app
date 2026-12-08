package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Moving pieces by tapping and by dragging. Runs on an emulator or phone. */
@RunWith(AndroidJUnit4::class)
class ChessBoardMoveTest {

    @get:Rule
    val rule = createComposeRule()

    private val harness by lazy { BoardHarness(rule, BoardPosition.Start) }

    private val notSelected = SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected)
    private val legalMove = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "legal move")
    private val noLegalMove = SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription)

    @Test
    fun squaresSayWhatStandsOnThem() {
        harness.show()

        assertEquals("e1, white king", harness.describe("e1"))
        assertEquals("g8, black knight", harness.describe("g8"))
        assertEquals("a2, white pawn", harness.describe("a2"))
        assertEquals("e4, empty", harness.describe("e4"))
    }

    @Test
    fun tappingAPieceSelectsItAndShowsWhereItCanGo() {
        harness.show()

        harness.tap("e2")

        harness.square("e2").assertIsSelected()
        harness.square("e3").assert(legalMove)
        harness.square("e4").assert(legalMove)
        harness.square("e5").assert(noLegalMove)
        harness.square("d3").assert(noLegalMove)
        assertEquals(emptyList(), harness.reported())
    }

    @Test
    fun tapTapMovesAPiece() {
        harness.show()

        harness.tap("e2")
        harness.tap("e4")

        assertEquals(listOf("e2e4"), harness.reported())
        assertEquals("e4, white pawn", harness.describe("e4"))
        assertEquals("e2, empty", harness.describe("e2"))
        harness.square("e2").assert(notSelected)
        harness.square("e4").assert(notSelected)
        harness.square("e3").assert(noLegalMove)
    }

    @Test
    fun dragMovesAPiece() {
        harness.show()

        harness.drag("g1", "f3")

        assertEquals(listOf("g1f3"), harness.reported())
        assertEquals("f3, white knight", harness.describe("f3"))
        assertEquals("g1, empty", harness.describe("g1"))
        harness.square("f3").assert(notSelected)
    }

    @Test
    fun aDraggedPieceLeavesItsSquareOnlyWhenLetGo() {
        harness.show()
        val before = harness.picture()

        harness.startDrag("g1", "f3")

        // Still in the hand: nothing reported, and the piece is drawn somewhere new.
        assertEquals(emptyList(), harness.reported())
        assertEquals("g1, white knight", harness.describe("g1"))
        harness.square("g1").assertIsSelected()
        harness.square("f3").assert(legalMove)
        assertEquals(false, harness.picture().sameAs(before))

        harness.endDrag()

        assertEquals(listOf("g1f3"), harness.reported())
    }

    @Test
    fun anIllegalTapIsRefused() {
        harness.show()
        val before = harness.picture()

        harness.tap("e2")
        harness.tap("e5")

        assertEquals(emptyList(), harness.reported())
        assertEquals("e2, white pawn", harness.describe("e2"))
        assertEquals("e5, empty", harness.describe("e5"))
        // The piece is let go of, and the board looks as it did.
        harness.square("e2").assert(notSelected)
        harness.square("e3").assert(noLegalMove)
        assertEquals(true, harness.picture().sameAs(before))
    }

    @Test
    fun anIllegalDragIsRefusedAndThePieceGoesBack() {
        harness.show()
        val before = harness.picture()

        harness.drag("e2", "e6")

        assertEquals(emptyList(), harness.reported())
        assertEquals("e2, white pawn", harness.describe("e2"))
        assertEquals("e6, empty", harness.describe("e6"))
        harness.square("e2").assert(notSelected)
        assertEquals(true, harness.picture().sameAs(before))
    }

    @Test
    fun aPieceDraggedOffTheBoardGoesBack() {
        harness.show(width = 320.dp, height = 400.dp)
        val before = harness.picture()

        // To a point below the board, which is 320 dp high in a box of 400 dp.
        val below = Offset(harness.center("e2").x, harness.boardBounds().height * 1.15f)
        harness.startDrag("e2", below)
        harness.endDrag()

        assertEquals(emptyList(), harness.reported())
        assertEquals("e2, white pawn", harness.describe("e2"))
        assertEquals(true, harness.picture().sameAs(before))
    }

    @Test
    fun tappingAnotherPieceSelectsThatOneInstead() {
        harness.show()

        harness.tap("e2")
        harness.tap("g1")

        harness.square("g1").assertIsSelected()
        harness.square("e2").assert(notSelected)
        harness.square("f3").assert(legalMove)
        harness.square("e4").assert(noLegalMove)
        assertEquals(emptyList(), harness.reported())
    }

    @Test
    fun tappingTheSelectedPieceAgainLetsGoOfIt() {
        harness.show()

        harness.tap("e2")
        harness.tap("e2")

        harness.square("e2").assert(notSelected)
        harness.square("e4").assert(noLegalMove)
    }

    @Test
    fun onlyTheMovableSidesPiecesCanBePickedUp() {
        harness.show()

        harness.tap("e7")
        harness.square("e7").assert(notSelected)

        harness.drag("e7", "e5")
        assertEquals(emptyList(), harness.reported())
        assertEquals("e7, black pawn", harness.describe("e7"))

        harness.change { movableSide = PieceColor.Black }
        harness.drag("e7", "e5")
        assertEquals(listOf("e7e5"), harness.reported())
    }

    @Test
    fun aLockedBoardTakesNoMoves() {
        harness.movableSide = null
        harness.show()

        harness.tap("e2")
        harness.square("e2").assert(notSelected)
        harness.tap("e4")
        harness.drag("g1", "f3")

        assertEquals(emptyList(), harness.reported())
        assertEquals("e2, white pawn", harness.describe("e2"))
        assertEquals("g1, white knight", harness.describe("g1"))
    }

    @Test
    fun lockingTheBoardLetsGoOfTheSelectedPiece() {
        harness.show()
        harness.tap("e2")

        harness.change { movableSide = null }

        harness.square("e2").assert(notSelected)
        harness.square("e4").assert(noLegalMove)
    }

    @Test
    fun aCaptureIsALegalDestinationToo() {
        val harness = BoardHarness(rule, BoardPosition.fromFen("4k3/8/8/3p4/4P3/8/8/4K3"))
        harness.show()

        harness.tap("e4")
        harness.square("d5").assert(legalMove)
        harness.square("e5").assert(legalMove)
        harness.tap("d5")

        assertEquals(listOf("e4d5"), harness.reported())
        assertEquals("d5, white pawn", harness.describe("d5"))
        assertEquals("e4, empty", harness.describe("e4"))
    }

    @Test
    fun aScreenReadersClicksMoveAPieceLikeTaps() {
        harness.show()

        harness.square("b1").performSemanticsAction(SemanticsActions.OnClick)
        harness.square("b1").assertIsSelected()
        harness.square("c3").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("b1c3"), harness.reported())
        assertEquals("c3, white knight", harness.describe("c3"))
    }

    @Test
    fun anOutsideMoveLetsGoOfTheSelectedPiece() {
        harness.show()
        harness.tap("e2")

        harness.change { position = BoardPosition.fromFen("rnbqkbnr/pppp1ppp/8/4p3/8/8/PPPPPPPP/RNBQKBNR") }

        harness.square("e2").assert(notSelected)
        harness.square("e4").assert(noLegalMove)
        assertEquals("e5, black pawn", harness.describe("e5"))
    }
}
