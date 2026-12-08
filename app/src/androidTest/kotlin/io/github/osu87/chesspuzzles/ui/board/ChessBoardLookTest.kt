package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Which way up the board is, its coordinates, its shape and its pieces. Runs on an emulator or phone. */
@RunWith(AndroidJUnit4::class)
class ChessBoardLookTest {

    @get:Rule
    val rule = createComposeRule()

    private val harness by lazy { BoardHarness(rule, BoardPosition.Start) }

    @Test
    fun withWhiteAtTheBottomA1IsBottomLeft() {
        harness.show()

        val board = harness.boardBounds()
        val a1 = harness.bounds("a1")
        val h8 = harness.bounds("h8")
        assertEquals(board.left, a1.left)
        assertEquals(board.bottom, a1.bottom)
        assertEquals(board.right, h8.right)
        assertEquals(board.top, h8.top)
        assertEquals(board.width / 8f, a1.width, 1f)
        assertEquals(a1.width, a1.height, 1f)
    }

    @Test
    fun aFlippedBoardPutsA1TopRight() {
        harness.bottomSide = PieceColor.Black
        harness.show()

        val board = harness.boardBounds()
        val a1 = harness.bounds("a1")
        val h8 = harness.bounds("h8")
        assertEquals(board.right, a1.right)
        assertEquals(board.top, a1.top)
        assertEquals(board.left, h8.left)
        assertEquals(board.bottom, h8.bottom)
        // The pieces go with their squares.
        assertEquals("a1, white rook", harness.describe("a1"))
        assertEquals("h8, black rook", harness.describe("h8"))
    }

    @Test
    fun flippingTurnsTheBoardRoundAndBack() {
        harness.show()
        val whiteUp = harness.picture()
        val a1 = harness.bounds("a1")

        harness.change { bottomSide = PieceColor.Black }
        assertEquals(a1, harness.bounds("h8"))
        assertFalse(harness.picture().sameAs(whiteUp))

        harness.change { bottomSide = PieceColor.White }
        assertEquals(a1, harness.bounds("a1"))
        assertTrue(harness.picture().sameAs(whiteUp))
    }

    @Test
    fun movesWorkOnAFlippedBoard() {
        harness.bottomSide = PieceColor.Black
        harness.show()

        harness.tap("e2")
        harness.tap("e4")
        harness.drag("g1", "f3")

        assertEquals(listOf("e2e4", "g1f3"), harness.reported())
        assertEquals("e4, white pawn", harness.describe("e4"))
        assertEquals("f3, white knight", harness.describe("f3"))
    }

    @Test
    fun coordinatesAreDrawnAlongTheLeftAndBottomEdgesOnly() {
        // An empty board, so that no piece hides a letter.
        val harness = BoardHarness(rule, BoardPosition.Empty)
        harness.show()
        val with = harness.picture()

        harness.change { showCoordinates = false }
        val without = harness.picture()

        val changed = with.differences(without)
        assertTrue(changed.isNotEmpty(), "Hiding the coordinates changed nothing")
        val cell = with.width / 8
        val strays = changed.filter { (x, y) -> x >= cell && y < with.height - cell }
        assertEquals(emptyList(), strays, "Coordinates were drawn away from the left and bottom edges")
        // Something in every square of the left column (the rank numbers) and of the bottom row (the file letters).
        for (index in 0..7) {
            assertTrue(changed.any { (x, y) -> x < cell && y / cell == index }, "No rank number in row $index")
            assertTrue(changed.any { (x, y) -> y >= with.height - cell && x / cell == index }, "No file letter in column $index")
        }

        harness.change { showCoordinates = true }
        assertTrue(harness.picture().sameAs(with))
    }

    @Test
    fun onAFlippedBoardTheCoordinatesAreTurnedRoundToo() {
        val harness = BoardHarness(rule, BoardPosition.Empty)
        harness.show()
        val whiteUp = Labels(harness)
        harness.change { bottomSide = PieceColor.Black }
        val blackUp = Labels(harness)

        // The shapes can be told apart at all: "1" is not "8", "a" is not "h".
        assertFalse(sameShape(whiteUp.rank(row = 0), whiteUp.rank(row = 7)))
        assertFalse(sameShape(whiteUp.file(column = 0), whiteUp.file(column = 7)))

        // With black at the bottom the ranks run 1 to 8 downwards and the files h to a rightwards:
        // every label is the one found at the opposite end with white at the bottom.
        for (index in 0..7) {
            assertTrue(sameShape(blackUp.rank(row = index), whiteUp.rank(row = 7 - index)), "Rank number in row $index")
            assertTrue(sameShape(blackUp.file(column = index), whiteUp.file(column = 7 - index)), "File letter in column $index")
        }
    }

    /**
     * The pixels the coordinates add to an empty board, square by square, each measured from its
     * square's corner. The rank number is in the top half of a square, the file letter in the
     * bottom half, so the corner square with both can be told apart.
     */
    private class Labels(harness: BoardHarness) {
        private val cell: Int
        private val pixels: List<Pair<Int, Int>>

        init {
            harness.change { showCoordinates = true }
            val with = harness.picture()
            harness.change { showCoordinates = false }
            pixels = with.differences(harness.picture())
            harness.change { showCoordinates = true }
            cell = with.width / 8
        }

        fun rank(row: Int): Set<Pair<Int, Int>> = within(column = 0, row = row).filter { (_, y) -> y < cell / 2 }.toSet()

        fun file(column: Int): Set<Pair<Int, Int>> = within(column = column, row = 7).filter { (_, y) -> y >= cell / 2 }.toSet()

        private fun within(column: Int, row: Int) = pixels
            .filter { (x, y) -> x / cell == column && y / cell == row }
            .map { (x, y) -> (x - column * cell) to (y - row * cell) }
    }

    /**
     * True if two labels cover the same pixels. A few pixels at the edges may differ: there a
     * label is blended with the square under it, and the two squares need not have the same colour.
     */
    private fun sameShape(a: Set<Pair<Int, Int>>, b: Set<Pair<Int, Int>>): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        val onlyInOne = (a - b).size + (b - a).size
        return onlyInOne <= (a union b).size / 10
    }

    @Test
    fun eachHighlightIsPaintedOnItsOwnSquare() {
        harness.show()
        val plain = harness.picture()
        val cell = plain.width / 8

        /** The squares, as (column, row), in which [highlights] changes anything. */
        fun squaresChangedBy(highlights: BoardHighlights): Set<Pair<Int, Int>> {
            harness.change { this.highlights = highlights }
            return harness.picture().differences(plain).map { (x, y) -> (x / cell) to (y / cell) }.toSet()
        }

        // With white at the bottom: e2 is column 4, row 6; e4 is column 4, row 4; e8 is column 4, row 0.
        assertEquals(
            setOf(4 to 6, 4 to 4),
            squaresChangedBy(BoardHighlights(lastMove = BoardMove(Square("e2"), Square("e4")))),
        )
        assertEquals(setOf(4 to 0), squaresChangedBy(BoardHighlights(check = Square("e8"))))
        assertEquals(setOf(6 to 7), squaresChangedBy(BoardHighlights(hint = Square("g1"))))
        assertEquals(setOf(0 to 4), squaresChangedBy(BoardHighlights(wrongMove = Square("a4"))))
        assertEquals(setOf(7 to 3), squaresChangedBy(BoardHighlights(correctMove = Square("h5"))))
        assertEquals(emptySet(), squaresChangedBy(BoardHighlights.None))
    }

    @Test
    fun theMarksForAWrongAndACorrectMoveLookDifferent() {
        harness.show()

        harness.change { highlights = BoardHighlights(wrongMove = Square("e4")) }
        val wrong = harness.picture()
        harness.change { highlights = BoardHighlights(correctMove = Square("e4")) }
        val correct = harness.picture()
        harness.change { highlights = BoardHighlights(hint = Square("e4")) }
        val hint = harness.picture()

        assertFalse(wrong.sameAs(correct))
        assertFalse(wrong.sameAs(hint))
        assertFalse(correct.sameAs(hint))
    }

    @Test
    fun theBoardIsSquareAndFitsTheSpaceItIsGiven() {
        // Taller than wide, as on a phone held upright: the width decides.
        harness.show(width = 240.dp, height = 400.dp)
        val board = harness.boardBounds()
        assertEquals(board.width, board.height)
        assertEquals(with(rule.density) { 240.dp.toPx() }, board.width, 1f)
    }

    @Test
    fun theBoardIsSquareWhenTheSpaceIsWiderThanHigh() {
        // Wider than tall, as on a phone held sideways: the height decides.
        harness.show(width = 400.dp, height = 200.dp)
        val board = harness.boardBounds()
        assertEquals(board.width, board.height)
        assertEquals(with(rule.density) { 200.dp.toPx() }, board.width, 1f)
        // And the squares still fill it.
        assertEquals(board.bottom, harness.bounds("a1").bottom)
        assertEquals(board.right, harness.bounds("h8").right)
    }

    @Test
    fun allSixPieceShapesComeFromTheSystemFontsChessSymbols() {
        for (type in PieceType.entries) {
            val shape = GlyphShapes.of(type)
            assertNotEquals(GlyphSource.Letter, shape.source, "$type fell back to a letter")
            assertFalse(shape.body.isEmpty, "$type has no outline")
            val bounds = shape.body.getBounds()
            // Scaled to sit inside one square, and big enough to see.
            assertTrue(bounds.left >= 0f && bounds.top >= 0f && bounds.right <= 1f && bounds.bottom <= 1f, "$type: $bounds")
            assertTrue(bounds.height > 0.5f && bounds.width > 0.4f, "$type: $bounds")
        }
    }

    @Test
    fun thePawnIsAnOutlineLikeTheOtherPiecesNotAnEmoji() {
        // An emoji is a picture, and has no outline to take from the font: the pawn's shape
        // existing at all, in the same form as the other pieces, shows it is the text symbol.
        val pawn = GlyphShapes.of(PieceType.Pawn)
        assertFalse(pawn.body.isEmpty)
        assertFalse(pawn.silhouette.isEmpty)
        assertNotEquals(GlyphSource.Letter, pawn.source)
    }

    @Test
    fun whiteAndBlackPiecesAreDrawnDifferently() {
        val harness = BoardHarness(rule, BoardPosition.fromFen("8/8/8/8/3N4/8/8/8"))
        harness.show()
        val whiteKnight = harness.picture()

        harness.change { position = BoardPosition.fromFen("8/8/8/8/3n4/8/8/8") }
        val blackKnight = harness.picture()

        harness.change { position = BoardPosition.Empty }
        val empty = harness.picture()

        assertFalse(whiteKnight.sameAs(blackKnight))
        // Each is drawn on d4 and nowhere else.
        val cell = empty.width / 8
        for (picture in listOf(whiteKnight, blackKnight)) {
            val drawn = picture.differences(empty)
            assertTrue(drawn.size > cell * cell / 10, "The knight is too small to see: ${drawn.size} pixels")
            assertTrue(drawn.all { (x, y) -> x / cell == 3 && y / cell == 4 }, "The knight spills out of d4")
        }
    }
}
