package io.github.osu87.chesspuzzles.core.chess

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Standard algebraic notation for one move and for a line. */
class SanTest {

    private fun san(fen: String, uci: String): String = position(fen).san(move(uci))

    @Test
    fun `pawn and piece moves`() {
        assertEquals("e4", Position.START.san(move("e2e4")))
        assertEquals("Nf3", Position.START.san(move("g1f3")))
        assertEquals("Nc3", Position.START.san(move("b1c3")))
    }

    @Test
    fun `captures`() {
        val fen = "rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2"

        assertEquals("exd5", san(fen, "e4d5"))
        assertEquals("Qxd5", position(fen).playUci("e4d5").san(move("d8d5")))
    }

    @Test
    fun `check and checkmate`() {
        assertEquals("Bb5+", san("rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2", "f1b5"))
        assertEquals("Qh4#", san("rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq - 0 2", "d8h4"))
        // The knight steps off the e-file and the rook behind it gives check.
        assertEquals("Nc3+", san("4k3/8/8/8/8/8/4N3/4RK2 w - - 0 1", "e2c3"))
    }

    @Test
    fun `castling`() {
        val white = "r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1"
        val black = "r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R b KQkq - 0 1"

        assertEquals("O-O", san(white, "e1g1"))
        assertEquals("O-O-O", san(white, "e1c1"))
        assertEquals("O-O", san(black, "e8g8"))
        assertEquals("O-O-O", san(black, "e8c8"))
        assertEquals("Kf1", san(white, "e1f1"))
    }

    @Test
    fun `castling with check`() {
        assertEquals("O-O+", san("5k2/8/8/8/8/8/8/4K2R w K - 0 1", "e1g1"))
        assertEquals("O-O-O+", san("3k4/8/8/8/8/8/8/R3K3 w Q - 0 1", "e1c1"))
    }

    @Test
    fun `en passant is written like any pawn capture`() {
        assertEquals("exf6", san("rnbqkbnr/ppp1p1pp/8/3pPp2/8/8/PPPP1PPP/RNBQKBNR w KQkq f6 0 3", "e5f6"))
    }

    @Test
    fun `promotion`() {
        val white = "8/4P3/8/8/8/8/k7/4K3 w - - 0 1"
        assertEquals("e8=Q", san(white, "e7e8q"))
        assertEquals("e8=R", san(white, "e7e8r"))
        assertEquals("e8=B", san(white, "e7e8b"))
        assertEquals("e8=N", san(white, "e7e8n"))

        val black = "4k3/8/8/8/8/8/p7/1N2K3 b - - 0 1"
        assertEquals("axb1=Q+", san(black, "a2b1q"))
        assertEquals("axb1=N", san(black, "a2b1n"))
        assertEquals("a1=Q", san(black, "a2a1q"))
    }

    @Test
    fun `promotion with mate, and with only a check`() {
        val fen = "6k1/4P1pp/8/8/8/8/8/K7 w - - 0 1"

        assertEquals("e8=Q#", san(fen, "e7e8q"))
        assertEquals("e8=R+", san(fen, "e7e8r")) // the king escapes to f7
    }

    @Test
    fun `two pieces on different files are told apart by file`() {
        val rooks = "4k3/8/8/8/8/8/4K3/R6R w - - 0 1"
        assertEquals("Rad1", san(rooks, "a1d1"))
        assertEquals("Rhd1", san(rooks, "h1d1"))

        val knights = "rnbqkbnr/pppppppp/8/8/3P4/5N2/PPP1PPPP/RNBQKB1R w KQkq - 0 1"
        assertEquals("Nbd2", san(knights, "b1d2"))
        assertEquals("Nfd2", san(knights, "f3d2"))
    }

    @Test
    fun `two pieces on the same file are told apart by rank`() {
        val rooks = "4k3/8/R7/8/8/8/R7/4K3 w - - 0 1"
        assertEquals("R2a4", san(rooks, "a2a4"))
        assertEquals("R6a4", san(rooks, "a6a4"))

        val knights = "4k3/8/8/8/8/N7/8/N3K3 w - - 0 1"
        assertEquals("N1c2", san(knights, "a1c2"))
        assertEquals("N3c2", san(knights, "a3c2"))
    }

    @Test
    fun `three queens can need file, rank or both`() {
        // Queens on e4, h4 and h1 can all go to e1.
        val fen = "1k6/8/8/8/4Q2Q/8/8/K6Q w - - 0 1"

        assertEquals("Qee1", san(fen, "e4e1")) // the only one on the e-file
        assertEquals("Q1e1", san(fen, "h1e1")) // shares the h-file, alone on the first rank
        assertEquals("Qh4e1", san(fen, "h4e1")) // shares its file with one and its rank with the other
    }

    @Test
    fun `a piece that is pinned and cannot make the move does not count`() {
        // Both knights attack c4, but the one on e3 is pinned by the rook on e8.
        assertEquals("Nc4", san("4r2k/8/8/8/8/4N3/1N6/4K3 w - - 0 1", "b2c4"))
    }

    @Test
    fun `a piece of another kind going to the same square does not count`() {
        // The queen on h1 could go to d1 as well.
        assertEquals("Rd1", san("4k3/8/8/8/8/8/4K3/R6Q w - - 0 1", "a1d1"))
        assertEquals("Qd1", san("4k3/8/8/8/8/8/4K3/R6Q w - - 0 1", "h1d1"))
    }

    @Test
    fun `a move that is not legal has no notation`() {
        assertFailsWith<IllegalArgumentException> { Position.START.san(move("e2e5")) }
        assertFailsWith<IllegalArgumentException> { position("8/4P3/8/8/8/8/k7/4K3 w - - 0 1").san(move("e7e8")) }
    }

    @Test
    fun `a line of moves`() {
        val line = moves("e2e4 e7e5 g1f3 b8c6 f1b5")

        assertEquals(listOf("e4", "e5", "Nf3", "Nc6", "Bb5"), Position.START.sanLine(line))
        assertEquals("1. e4 e5 2. Nf3 Nc6 3. Bb5", Position.START.sanText(line))
    }

    @Test
    fun `a line that starts with a black move`() {
        val afterE4 = Position.START.playUci("e2e4")
        assertEquals("1... e5 2. Nf3", afterE4.sanText(moves("e7e5 g1f3")))
        assertEquals("1... e5", afterE4.sanText(moves("e7e5")))

        val move12 = position("r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 0 12")
        assertEquals(listOf("Bc5", "O-O", "O-O"), move12.sanLine(moves("f8c5 e1g1 e8g8")))
        assertEquals("12... Bc5 13. O-O O-O", move12.sanText(moves("f8c5 e1g1 e8g8")))
    }

    @Test
    fun `a line that ends in mate`() {
        assertEquals("1. f3 e5 2. g4 Qh4#", Position.START.sanText(moves("f2f3 e7e5 g2g4 d8h4")))
    }

    @Test
    fun `an empty line`() {
        assertEquals(emptyList(), Position.START.sanLine(emptyList()))
        assertEquals("", Position.START.sanText(emptyList()))
    }

    @Test
    fun `a line with a move that is not legal when its turn comes is refused`() {
        assertFailsWith<IllegalArgumentException> { Position.START.sanLine(moves("e2e4 e2e4")) }
        assertFailsWith<IllegalArgumentException> { Position.START.sanText(moves("e2e4 e7e5 e4e5")) }
    }
}
