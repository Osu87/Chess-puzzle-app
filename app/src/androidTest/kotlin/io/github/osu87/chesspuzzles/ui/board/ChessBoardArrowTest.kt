package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Drawing arrows on the real board with real touches, for each choice of gesture. Runs on an emulator or phone. */
@RunWith(AndroidJUnit4::class)
class ChessBoardArrowTest {

    @get:Rule
    val rule = createComposeRule()

    private val harness by lazy { BoardHarness(rule, BoardPosition.Start) }

    private val notSelected = SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected)

    private fun show(start: ArrowStart?) {
        harness.arrowStart = start
        harness.show()
    }

    @Test
    fun withHoldAHoldDrawsAnArrowAndADoubleTapDoesWhatATapDoes() {
        show(ArrowStart.Hold)

        harness.hold("e2")
        assertEquals("e2", harness.arrowFrom())
        assertEquals(1, harness.arrowStarts)
        harness.square("e2").assert(notSelected)
        harness.touchTap("e4")
        assertEquals(listOf("e2e4"), harness.arrows())
        assertNull(harness.arrowFrom())
        assertEquals(emptyList(), harness.reported())
        assertEquals("e2, white pawn", harness.describe("e2"))

        // Select, then let go, as before; the tap after it on d4 is then an ordinary tap.
        harness.doubleTap("d2")
        assertNull(harness.arrowFrom())
        harness.square("d2").assert(notSelected)
        harness.touchTap("d4")
        assertEquals(listOf("e2e4"), harness.arrows())
        assertEquals(emptyList(), harness.reported())
        assertEquals(1, harness.arrowStarts)
    }

    @Test
    fun withDoubleTapADoubleTapDrawsAnArrowAndAHoldDoesWhatAPressDoes() {
        show(ArrowStart.DoubleTap)

        harness.doubleTap("g1")
        assertEquals("g1", harness.arrowFrom())
        harness.touchTap("f3")
        assertEquals(listOf("g1f3"), harness.arrows())
        assertEquals(emptyList(), harness.reported())

        // A long press selects the pawn, as a press always did, and the tap after it moves it.
        harness.hold("e2")
        assertNull(harness.arrowFrom())
        harness.square("e2").assertIsSelected()
        harness.touchTap("e4")
        assertEquals(listOf("e2e4"), harness.reported())
        assertEquals(emptyList(), harness.arrows(), "the move took the arrow away")
        assertEquals(1, harness.arrowStarts)
    }

    @Test
    fun withBothEitherGestureDrawsAnArrow() {
        show(ArrowStart.Both)

        harness.hold("g1")
        harness.touchTap("f3")
        harness.doubleTap("b1")
        harness.touchTap("c3")

        assertEquals(listOf("g1f3", "b1c3"), harness.arrows())
        assertEquals(emptyList(), harness.reported())
        assertEquals(2, harness.arrowStarts)
    }

    @Test
    fun aPlainTapTapAndAnImmediateDragStillMove() {
        show(ArrowStart.Both)

        harness.touchTap("e2")
        harness.square("e2").assertIsSelected()
        harness.touchTap("e4")
        assertEquals(listOf("e2e4"), harness.reported())

        harness.change { movableSide = PieceColor.Black }
        harness.drag("g8", "f6")
        assertEquals(listOf("e2e4", "g8f6"), harness.reported())

        // Two taps a second apart select and let go, as before.
        harness.change { movableSide = PieceColor.White }
        harness.twoSlowTaps("d2")
        harness.square("d2").assert(notSelected)
        assertNull(harness.arrowFrom())
        assertEquals(emptyList(), harness.arrows())
        assertEquals(0, harness.arrowStarts)
    }

    @Test
    fun theHoldGoesOnAsADragThatDrawsTheArrow() {
        show(ArrowStart.Hold)

        harness.holdAndDrag("g1", "h3", lift = false)
        assertEquals("g1", harness.arrowFrom())
        assertEquals(emptyList(), harness.arrows())
        harness.endDrag()

        assertEquals(listOf("g1h3"), harness.arrows())
        assertEquals(emptyList(), harness.reported())
        assertEquals("g1, white knight", harness.describe("g1"))
    }

    @Test
    fun anArrowGoesFromAnyPieceToAnySquare() {
        show(ArrowStart.Both)

        // A black piece while White is to move, to a square it cannot reach.
        harness.hold("d8")
        harness.touchTap("h4")
        // A white piece, by a drag from the piece after a double tap.
        harness.doubleTap("e1")
        harness.drag("e1", "e5")

        assertEquals(listOf("d8h4", "e1e5"), harness.arrows())
        assertEquals(emptyList(), harness.reported())
    }

    @Test
    fun aLockedBoardStillTakesArrows() {
        harness.movableSide = null
        show(ArrowStart.Both)

        harness.doubleTap("g1")
        harness.touchTap("f3")
        harness.hold("b8")
        harness.touchTap("c6")

        assertEquals(listOf("g1f3", "b8c6"), harness.arrows())
    }

    @Test
    fun drawingTheSameArrowAgainTakesItAway() {
        show(ArrowStart.Both)

        harness.hold("e2")
        harness.touchTap("e4")
        harness.hold("d2")
        harness.touchTap("d4")
        harness.hold("e2")
        harness.touchTap("e4")

        assertEquals(listOf("d2d4"), harness.arrows())
    }

    @Test
    fun liftingTheHoldOnItsSquareLeavesItReadyAndTappingThePieceAgainBacksOut() {
        show(ArrowStart.Both)

        harness.hold("e2")
        assertEquals("e2", harness.arrowFrom())
        harness.touchTap("e2")
        assertNull(harness.arrowFrom())
        assertEquals(emptyList(), harness.arrows())

        // Back to moving as usual.
        harness.touchTap("e2")
        harness.touchTap("e4")
        assertEquals(listOf("e2e4"), harness.reported())
    }

    @Test
    fun lettingGoOffTheBoardBacksOut() {
        harness.arrowStart = ArrowStart.Hold
        harness.show(width = 320.dp, height = 400.dp)

        harness.hold("e2")
        val below = harness.center("e1") + Offset(0f, harness.bounds("e1").height * 1.5f)
        harness.startDrag("e2", below)
        harness.endDrag()

        assertNull(harness.arrowFrom())
        assertEquals(emptyList(), harness.arrows())
        assertEquals(emptyList(), harness.reported())
    }

    @Test
    fun arrowsGoWhenAMoveIsPlayedOrThePositionChanges() {
        show(ArrowStart.Both)

        harness.hold("g1")
        harness.touchTap("f3")
        harness.drag("e2", "e4")
        assertEquals(emptyList(), harness.arrows())

        harness.change { movableSide = PieceColor.Black }
        harness.hold("e7")
        harness.touchTap("e5")
        assertEquals(listOf("e7e5"), harness.arrows())
        // The caller shows another position (an opponent's reply, a move taken back, a step).
        harness.change { position = BoardPosition.Start }
        assertEquals(emptyList(), harness.arrows())
        assertNull(harness.arrowFrom())

        // Arrow drawing started but not finished goes too.
        harness.hold("b8")
        harness.change { position = TestRules.play(position, BoardMove(Square("g1"), Square("f3"))) }
        assertNull(harness.arrowFrom())
        harness.touchTap("c6")
        assertEquals(emptyList(), harness.arrows())
    }

    @Test
    fun arrowsStayWhenTheBoardTurnsRoundAndAreDrawnWhereTheirSquaresGo() {
        show(ArrowStart.Both)
        harness.change { bottomSide = PieceColor.Black }
        val flippedWithout = harness.picture()
        harness.change { bottomSide = PieceColor.White }

        harness.hold("e2")
        harness.touchTap("e4")
        harness.change { bottomSide = PieceColor.Black }

        assertEquals(listOf("e2e4"), harness.arrows())
        // The arrow crosses e3, wherever e3 now is.
        val e3 = harness.bounds("e3").translate(-harness.boardBounds().topLeft)
        val changed = harness.picture().differences(flippedWithout)
        assertTrue(changed.any { (x, y) -> e3.contains(Offset(x + 0.5f, y + 0.5f)) })
    }

    @Test
    fun aBoardWithoutArrowsTakesHoldsAndDoubleTapsAsBefore() {
        show(null)

        harness.hold("g1")
        harness.touchTap("f3")
        assertEquals(listOf("g1f3"), harness.reported())
        rule.onNodeWithTag(BoardTestTags.Arrows).assertDoesNotExist()
        assertEquals(0, harness.arrowStarts)
    }
}
