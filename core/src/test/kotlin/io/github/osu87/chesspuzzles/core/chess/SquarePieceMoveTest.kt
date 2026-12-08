package io.github.osu87.chesspuzzles.core.chess

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SquareTest {

    @Test
    fun `squares run from a1 along the ranks to h8`() {
        assertEquals(64, Square.entries.size)
        assertEquals(Square.A1, Square.entries.first())
        assertEquals(Square.B1, Square.entries[1])
        assertEquals(Square.A2, Square.entries[8])
        assertEquals(Square.H8, Square.entries.last())
    }

    @Test
    fun `file and rank count from zero`() {
        assertEquals(0, Square.A1.file)
        assertEquals(0, Square.A1.rank)
        assertEquals(4, Square.E4.file)
        assertEquals(3, Square.E4.rank)
        assertEquals(7, Square.H8.file)
        assertEquals(7, Square.H8.rank)
        assertEquals('e', Square.E4.fileChar)
        assertEquals('4', Square.E4.rankChar)
    }

    @Test
    fun `the name is lower case`() {
        assertEquals("e4", Square.E4.algebraic)
        assertEquals("e4", Square.E4.toString())
        assertEquals("a1", Square.A1.algebraic)
        assertEquals("h8", Square.H8.algebraic)
    }

    @Test
    fun `every square is found again by its name and by its file and rank`() {
        for (square in Square.entries) {
            assertEquals(square, Square.parse(square.algebraic))
            assertEquals(square, Square.of(square.file, square.rank))
        }
    }

    @Test
    fun `text that is not a square is refused`() {
        for (text in listOf("", "e", "e44", "i1", "a0", "a9", "E4", "4e", "  ")) {
            assertNull(Square.parseOrNull(text), "'$text'")
            assertFailsWith<IllegalArgumentException>("'$text'") { Square.parse(text) }
        }
    }

    @Test
    fun `a file or rank off the board is refused`() {
        assertNull(Square.ofOrNull(8, 0))
        assertNull(Square.ofOrNull(0, 8))
        assertNull(Square.ofOrNull(-1, 3))
        assertFailsWith<IllegalArgumentException> { Square.of(3, -1) }
    }

    @Test
    fun `a1 is dark and h1 is light`() {
        assertFalse(Square.A1.isLight)
        assertTrue(Square.H1.isLight)
        assertTrue(Square.A8.isLight)
        assertFalse(Square.D8.isLight)
        assertTrue(Square.E4.isLight)
        assertEquals(32, Square.entries.count { it.isLight })
    }
}

class PieceTest {

    @Test
    fun `each colour is the other's opposite`() {
        assertEquals(Color.BLACK, Color.WHITE.opposite)
        assertEquals(Color.WHITE, Color.BLACK.opposite)
    }

    @Test
    fun `piece types have their UCI and SAN letters`() {
        assertEquals("pnbrqk", PieceType.entries.map { it.letter }.joinToString(""))
        assertEquals("PNBRQK", PieceType.entries.map { it.sanLetter }.joinToString(""))
        assertEquals(PieceType.KNIGHT, PieceType.fromLetterOrNull('n'))
        assertEquals(PieceType.KNIGHT, PieceType.fromLetterOrNull('N'))
        assertNull(PieceType.fromLetterOrNull('x'))
    }

    @Test
    fun `promotion choices are queen, rook, bishop, knight`() {
        assertEquals(
            listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT),
            PieceType.PROMOTIONS,
        )
    }

    @Test
    fun `FEN letters are upper case for White and lower case for Black`() {
        assertEquals('K', Piece(Color.WHITE, PieceType.KING).fenChar)
        assertEquals('k', Piece(Color.BLACK, PieceType.KING).fenChar)
        assertEquals('P', Piece(Color.WHITE, PieceType.PAWN).fenChar)
        assertEquals('n', Piece(Color.BLACK, PieceType.KNIGHT).fenChar)
        for (color in Color.entries) {
            for (type in PieceType.entries) {
                val piece = Piece(color, type)
                assertEquals(piece, Piece.fromFenCharOrNull(piece.fenChar))
            }
        }
        assertNull(Piece.fromFenCharOrNull('x'))
        assertNull(Piece.fromFenCharOrNull('1'))
    }
}

class MoveTest {

    @Test
    fun `a plain move reads and writes as four characters`() {
        val move = Move.fromUci("e2e4")

        assertEquals(Square.E2, move.from)
        assertEquals(Square.E4, move.to)
        assertNull(move.promotion)
        assertEquals("e2e4", move.uci)
        assertEquals("e2e4", move.toString())
        assertEquals(Move(Square.E2, Square.E4), move)
    }

    @Test
    fun `a promotion carries its piece as a fifth character`() {
        for (type in PieceType.PROMOTIONS) {
            val uci = "e7e8${type.letter}"
            val move = Move.fromUci(uci)

            assertEquals(Move(Square.E7, Square.E8, type), move)
            assertEquals(uci, move.uci)
        }
        assertEquals("a2b1n", Move(Square.A2, Square.B1, PieceType.KNIGHT).uci)
    }

    @Test
    fun `castling is the king's move of two squares`() {
        assertEquals(Move(Square.E1, Square.G1), Move.fromUci("e1g1"))
        assertEquals(Move(Square.E8, Square.C8), Move.fromUci("e8c8"))
    }

    @Test
    fun `text that is not a UCI move is refused`() {
        val bad = listOf("", "e2", "e2e", "e2e9", "i2e4", "e2e4qq", "e7e8k", "e7e8p", "e7e8Q", "E2E4", "0000", "e2-e4", "Nf3")
        for (text in bad) {
            assertNull(Move.fromUciOrNull(text), "'$text'")
            assertFailsWith<IllegalArgumentException>("'$text'") { Move.fromUci(text) }
        }
    }

    @Test
    fun `a pawn cannot promote to a king or a pawn`() {
        assertFailsWith<IllegalArgumentException> { Move(Square.E7, Square.E8, PieceType.KING) }
        assertFailsWith<IllegalArgumentException> { Move(Square.E7, Square.E8, PieceType.PAWN) }
    }
}
