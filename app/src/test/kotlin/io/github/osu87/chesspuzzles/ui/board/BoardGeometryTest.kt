package io.github.osu87.chesspuzzles.ui.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BoardGeometryTest {

    private val white = PieceColor.White
    private val black = PieceColor.Black

    @Test
    fun `with white at the bottom a1 is bottom-left and h8 top-right`() {
        assertEquals(0 to 7, Square("a1").cell(white))
        assertEquals(7 to 7, Square("h1").cell(white))
        assertEquals(0 to 0, Square("a8").cell(white))
        assertEquals(7 to 0, Square("h8").cell(white))
        assertEquals(4 to 4, Square("e4").cell(white))
    }

    @Test
    fun `with black at the bottom a1 is top-right and h8 bottom-left`() {
        assertEquals(7 to 0, Square("a1").cell(black))
        assertEquals(0 to 0, Square("h1").cell(black))
        assertEquals(7 to 7, Square("a8").cell(black))
        assertEquals(0 to 7, Square("h8").cell(black))
        assertEquals(3 to 3, Square("e4").cell(black))
    }

    @Test
    fun `a cell leads back to its square either way up`() {
        for (bottomSide in PieceColor.entries) {
            for (index in 0 until 64) {
                val square = Square(index)
                assertEquals(square, squareAt(square.column(bottomSide), square.row(bottomSide), bottomSide))
            }
        }
    }

    @Test
    fun `a point on the board is on the square drawn there`() {
        // An 800-pixel board: squares are 100 pixels.
        assertEquals(Square("a8"), squareAtPoint(0f, 0f, 800f, white))
        assertEquals(Square("a1"), squareAtPoint(50f, 750f, 800f, white))
        assertEquals(Square("h1"), squareAtPoint(799f, 799f, 800f, white))
        assertEquals(Square("e4"), squareAtPoint(450f, 450f, 800f, white))
        assertEquals(Square("e4"), squareAtPoint(400f, 400f, 800f, white))
        assertEquals(Square("d5"), squareAtPoint(399.9f, 399.9f, 800f, white))

        assertEquals(Square("h1"), squareAtPoint(0f, 0f, 800f, black))
        assertEquals(Square("h8"), squareAtPoint(50f, 750f, 800f, black))
        assertEquals(Square("a8"), squareAtPoint(799f, 799f, 800f, black))
        assertEquals(Square("d5"), squareAtPoint(450f, 450f, 800f, black))
    }

    @Test
    fun `a point off the board is on no square`() {
        assertNull(squareAtPoint(-1f, 100f, 800f, white))
        assertNull(squareAtPoint(100f, -0.5f, 800f, white))
        assertNull(squareAtPoint(800f, 100f, 800f, white))
        assertNull(squareAtPoint(100f, 800f, 800f, black))
        assertNull(squareAtPoint(0f, 0f, 0f, white))
    }

    @Test
    fun `coordinates read a to h and 8 to 1 with white at the bottom`() {
        assertEquals(listOf("a", "b", "c", "d", "e", "f", "g", "h"), fileLabels(white))
        assertEquals(listOf("8", "7", "6", "5", "4", "3", "2", "1"), rankLabels(white))
    }

    @Test
    fun `coordinates read h to a and 1 to 8 with black at the bottom`() {
        assertEquals(listOf("h", "g", "f", "e", "d", "c", "b", "a"), fileLabels(black))
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8"), rankLabels(black))
    }

    @Test
    fun `a1 and h8 are dark, h1 and a8 light, either way up`() {
        for (bottomSide in PieceColor.entries) {
            assertTrue(Square("a1").isDark(bottomSide))
            assertTrue(Square("h8").isDark(bottomSide))
            assertTrue(Square("d4").isDark(bottomSide))
            assertFalse(Square("h1").isDark(bottomSide))
            assertFalse(Square("a8").isDark(bottomSide))
            assertFalse(Square("e4").isDark(bottomSide))
        }
    }

    @Test
    fun `files and ranks turn into columns and rows and back`() {
        assertEquals(2.5f, flipFile(2.5f, white))
        assertEquals(4.5f, flipFile(2.5f, black))
        assertEquals(4.5f, flipRank(2.5f, white))
        assertEquals(2.5f, flipRank(2.5f, black))
        for (bottomSide in PieceColor.entries) {
            assertEquals(1.25f, flipFile(flipFile(1.25f, bottomSide), bottomSide))
            assertEquals(1.25f, flipRank(flipRank(1.25f, bottomSide), bottomSide))
            // Whole numbers agree with the squares.
            val square = Square("c7")
            assertEquals(square.column(bottomSide).toFloat(), flipFile(square.file.toFloat(), bottomSide))
            assertEquals(square.row(bottomSide).toFloat(), flipRank(square.rank.toFloat(), bottomSide))
        }
    }

    @Test
    fun `square edges fall on whole pixels and cover the board`() {
        assertEquals(0f, cellEdge(0, 1080f))
        assertEquals(135f, cellEdge(1, 1080f))
        assertEquals(1080f, cellEdge(8, 1080f))
        // 1000 / 8 = 125, but 1001 / 8 is not whole: the edges are rounded, and still end at the side.
        assertEquals(125f, cellEdge(1, 1001f))
        assertEquals(375f, cellEdge(3, 1001f))
        assertEquals(1001f, cellEdge(8, 1001f))
    }

    private fun Square.cell(bottomSide: PieceColor) = column(bottomSide) to row(bottomSide)

    private fun Square.isDark(bottomSide: PieceColor) = isDarkCell(column(bottomSide), row(bottomSide))
}
