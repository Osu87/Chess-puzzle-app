package io.github.osu87.chesspuzzles.ui.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class BoardModelTest {

    @Test
    fun `squares count from a1 along the rank to h8`() {
        assertEquals(0, Square("a1").index)
        assertEquals(1, Square("b1").index)
        assertEquals(7, Square("h1").index)
        assertEquals(8, Square("a2").index)
        assertEquals(63, Square("h8").index)
    }

    @Test
    fun `a square knows its file, rank and name`() {
        val e4 = Square("e4")
        assertEquals(4, e4.file)
        assertEquals(3, e4.rank)
        assertEquals("e4", e4.name)
        assertEquals("e4", e4.toString())
        assertEquals(e4, Square(file = 4, rank = 3))
        assertEquals(e4, Square(28))
    }

    @Test
    fun `every square's name leads back to it`() {
        for (index in 0 until 64) {
            assertEquals(Square(index), Square(Square(index).name))
        }
    }

    @Test
    fun `squares off the board are refused`() {
        assertFailsWith<IllegalArgumentException> { Square(64) }
        assertFailsWith<IllegalArgumentException> { Square(-1) }
        assertFailsWith<IllegalArgumentException> { Square(file = 8, rank = 0) }
        assertFailsWith<IllegalArgumentException> { Square("i1") }
        assertFailsWith<IllegalArgumentException> { Square("a9") }
        assertFailsWith<IllegalArgumentException> { Square("e") }
    }

    @Test
    fun `the starting position has every piece on its square`() {
        val start = BoardPosition.Start
        assertEquals(32, start.pieces.size)
        assertEquals(Piece(PieceColor.White, PieceType.King), start[Square("e1")])
        assertEquals(Piece(PieceColor.White, PieceType.Queen), start[Square("d1")])
        assertEquals(Piece(PieceColor.White, PieceType.Rook), start[Square("a1")])
        assertEquals(Piece(PieceColor.White, PieceType.Knight), start[Square("g1")])
        assertEquals(Piece(PieceColor.White, PieceType.Pawn), start[Square("h2")])
        assertEquals(Piece(PieceColor.Black, PieceType.King), start[Square("e8")])
        assertEquals(Piece(PieceColor.Black, PieceType.Bishop), start[Square("c8")])
        assertEquals(Piece(PieceColor.Black, PieceType.Pawn), start[Square("a7")])
        assertNull(start[Square("e4")])
    }

    @Test
    fun `a full FEN is read like its piece placement alone`() {
        val full = BoardPosition.fromFen("r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4")
        val placement = BoardPosition.fromFen("r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR")
        assertEquals(placement, full)
        assertEquals(Piece(PieceColor.White, PieceType.Queen), full[Square("h5")])
        assertEquals(Piece(PieceColor.Black, PieceType.Knight), full[Square("c6")])
        assertNull(full[Square("d1")])
    }

    @Test
    fun `a broken FEN is refused`() {
        assertFailsWith<IllegalArgumentException> { BoardPosition.fromFen("8/8/8/8/8/8/8") }
        assertFailsWith<IllegalArgumentException> { BoardPosition.fromFen("9/8/8/8/8/8/8/8") }
        assertFailsWith<IllegalArgumentException> { BoardPosition.fromFen("7/8/8/8/8/8/8/8") }
        assertFailsWith<IllegalArgumentException> { BoardPosition.fromFen("8/8/8/8/8/8/8/7x") }
        assertFailsWith<IllegalArgumentException> { BoardPosition.fromFen("8/8/8/8/8/8/8/ppppppppp") }
    }

    @Test
    fun `a move is written in UCI`() {
        assertEquals("e2e4", BoardMove(Square("e2"), Square("e4")).uci)
        assertEquals("e7e8q", BoardMove(Square("e7"), Square("e8"), PieceType.Queen).uci)
        assertEquals("a2b1n", BoardMove(Square("a2"), Square("b1"), PieceType.Knight).uci)
        assertEquals("h7h8r", BoardMove(Square("h7"), Square("h8"), PieceType.Rook).uci)
        assertEquals("c7c8b", BoardMove(Square("c7"), Square("c8"), PieceType.Bishop).uci)
    }

    @Test
    fun `moving a piece empties its square and replaces what it lands on`() {
        val before = BoardPosition.fromFen("4k3/8/8/3p4/4P3/8/8/4K3")
        val after = before.withMove(Square("e4"), Square("d5"))
        assertEquals(BoardPosition.fromFen("4k3/8/8/3P4/8/8/8/4K3"), after)
        // The position it was made from is left as it was.
        assertEquals(Piece(PieceColor.White, PieceType.Pawn), before[Square("e4")])
        // Moving from an empty square changes nothing.
        assertEquals(before, before.withMove(Square("a3"), Square("a4")))
    }

    @Test
    fun `putting a piece on a square replaces what was there`() {
        val before = BoardPosition.fromFen("P3k3/8/8/8/8/8/8/4K3")
        val after = before.withPiece(Square("a8"), Piece(PieceColor.White, PieceType.Queen))
        assertEquals(BoardPosition.fromFen("Q3k3/8/8/8/8/8/8/4K3"), after)
    }

    @Test
    fun `each side's opposite is the other`() {
        assertEquals(PieceColor.Black, PieceColor.White.opposite)
        assertEquals(PieceColor.White, PieceColor.Black.opposite)
    }
}
