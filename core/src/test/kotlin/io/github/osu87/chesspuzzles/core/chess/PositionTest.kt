package io.github.osu87.chesspuzzles.core.chess

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

/** Both sides can castle either way; pawns keep the rooks and kings out of each other's sight. */
private const val CASTLING_FEN = "r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1"

/** Reading and writing FEN, and what counts as the same position. */
class PositionFenTest {

    @Test
    fun `the starting position`() {
        val start = Position.START

        assertEquals(START_FEN, start.fen)
        assertEquals(START_FEN, start.toString())
        assertEquals(Color.WHITE, start.sideToMove)
        assertEquals(1, start.fullMoveNumber)
        assertEquals(WHITE_KING, start.pieceAt(Square.E1))
        assertEquals(Piece(Color.BLACK, PieceType.QUEEN), start.pieceAt(Square.D8))
        assertEquals(WHITE_PAWN, start.pieceAt(Square.H2))
        assertNull(start.pieceAt(Square.E4))
    }

    @Test
    fun `pieces lists the occupied squares from a1 to h8`() {
        val pieces = Position.START.pieces

        assertEquals(32, pieces.size)
        assertEquals(Square.A1, pieces.keys.first())
        assertEquals(Square.H8, pieces.keys.last())
        assertEquals(WHITE_ROOK, pieces[Square.A1])
        assertEquals(BLACK_KING, pieces[Square.E8])
        assertFalse(Square.E4 in pieces)
        for (square in Square.entries) assertEquals(Position.START.pieceAt(square), pieces[square])
    }

    @Test
    fun `a FEN that is already tidy comes back unchanged`() {
        val fens = listOf(
            START_FEN,
            "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
            "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1",
            "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8",
            "2kr1b1r/p1p2pp1/2pqb3/7p/3N2n1/2NPB3/PPP2PPP/R2Q1RK1 w - - 2 13",
            "rnbqkbnr/ppp1p1pp/8/3pPp2/8/8/PPPP1PPP/RNBQKBNR w KQkq f6 0 3",
            "4k3/8/8/8/8/8/8/4K2R b K - 37 112",
        )
        for (fen in fens) assertEquals(fen, position(fen).fen)
    }

    @Test
    fun `side to move and move number are read from the FEN`() {
        val position = position("4k3/8/8/8/8/8/8/4K2R b K - 37 112")

        assertEquals(Color.BLACK, position.sideToMove)
        assertEquals(112, position.fullMoveNumber)
    }

    @Test
    fun `missing counters become 0 and 1`() {
        assertEquals(Position.START, position("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -"))
        assertEquals(
            "4k3/8/8/8/8/8/8/4K3 w - - 7 1",
            position("4k3/8/8/8/8/8/8/4K3 w - - 7").fen,
        )
        assertEquals(
            "4k3/8/8/8/8/8/8/4K3 w - - 0 1",
            position("4k3/8/8/8/8/8/8/4K3 w - - 0 0").fen,
        )
    }

    @Test
    fun `spaces around and between the fields do not matter`() {
        assertEquals(Position.START, position("  rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR  w KQkq -  0 1\n"))
    }

    @Test
    fun `the en passant square is written only when a pawn can capture there`() {
        // After 1. e4 no black pawn can take on e3.
        assertEquals(
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
            Position.START.playUci("e2e4").fen,
        )
        // Here the pawn on d4 can.
        assertEquals(
            "rnbqkbnr/ppp1pppp/8/8/3pP3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 3",
            position("rnbqkbnr/ppp1pppp/8/8/3p4/8/PPPPPPPP/RNBQKBNR w KQkq - 0 3").playUci("e2e4").fen,
        )
    }

    @Test
    fun `an en passant square in the FEN is dropped when no capture is possible`() {
        // Nobody stands next to the pawn.
        assertEquals(
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
            position("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1").fen,
        )
        // The pawn that could capture is pinned: taking would open the fourth rank to the queen.
        val pinned = position("8/8/8/8/k2Pp2Q/8/8/3K4 b - d3 0 1")
        assertEquals("8/8/8/8/k2Pp2Q/8/8/3K4 b - - 0 1", pinned.fen)
        assertFalse(pinned.isLegal(move("e4d3")))
    }

    @Test
    fun `an en passant square with no pawn in front of it is ignored`() {
        // d6 is named, but no black pawn has just gone d7-d5: the pawn on e5 must not capture there.
        val position = position("rnbqkbnr/pppppppp/8/4P3/8/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3")

        assertEquals("rnbqkbnr/pppppppp/8/4P3/8/8/PPPP1PPP/RNBQKBNR w KQkq - 0 3", position.fen)
        assertFalse(position.isLegal(move("e5d6")))

        // The wrong rank for the side to move.
        assertEquals(
            "rnbqkbnr/ppp1pppp/8/8/3pP3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 3",
            position("rnbqkbnr/ppp1pppp/8/8/3pP3/8/PPPP1PPP/RNBQKBNR w KQkq e3 0 3").fen,
        )
    }

    @Test
    fun `castling rights without king and rook at home are dropped`() {
        val bareKings = position("4k3/8/8/8/8/8/8/4K3 w KQkq - 0 1")
        assertEquals("4k3/8/8/8/8/8/8/4K3 w - - 0 1", bareKings.fen)
        assertEquals(setOf(Square.D1, Square.F1, Square.D2, Square.E2, Square.F2), bareKings.legalDestinations(Square.E1))

        // White's king has left e1; Black's rook on h8 is gone.
        assertEquals(
            "r3k3/8/8/8/8/8/8/R2K3R w q - 0 1",
            position("r3k3/8/8/8/8/8/8/R2K3R w KQkq - 0 1").fen,
        )
    }

    @Test
    fun `castling rights are written in the order KQkq`() {
        assertEquals(
            "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1",
            position("r3k2r/8/8/8/8/8/8/R3K2R w qkQK - 0 1").fen,
        )
    }

    @Test
    fun `text that is not a position is refused`() {
        val bad = mapOf(
            "empty" to "",
            "not a FEN" to "hello world",
            "three fields" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq",
            "seven fields" to "$START_FEN 0",
            "seven ranks" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP w KQkq - 0 1",
            "nine ranks" to "rnbqkbnr/pppppppp/8/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            "nine squares in a rank" to "rnbqkbnrr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            "seven squares in a rank" to "rnbqkbn/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            "digits adding up to nine" to "rnbqkbnr/pppppppp/54/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            "unknown piece" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKXNR w KQkq - 0 1",
            "no kings" to "8/8/8/8/8/8/8/8 w - - 0 1",
            "no black king" to "8/8/8/8/8/8/8/4K3 w - - 0 1",
            "two white kings" to "4k3/8/8/8/8/8/8/3KK3 w - - 0 1",
            "pawn on the last rank" to "P3k3/8/8/8/8/8/8/4K3 w - - 0 1",
            "pawn on the first rank" to "4k3/8/8/8/8/8/8/p3K3 w - - 0 1",
            "side to move x" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR x KQkq - 0 1",
            "side to move W" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR W KQkq - 0 1",
            "castling letter" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkx - 0 1",
            "castling right twice" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KK - 0 1",
            "en passant not a square" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq e9 0 1",
            "negative clock" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - -1 1",
            "clock not a number" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - x 1",
            "move number not a number" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 one",
            "side not to move is in check" to "4k3/8/8/8/8/8/8/4K2q b - - 0 1",
        )
        for ((why, fen) in bad) {
            assertNull(Position.fromFenOrNull(fen), why)
            assertFailsWith<IllegalArgumentException>(why) { Position.fromFen(fen) }
        }
    }

    @Test
    fun `positions are equal when their FEN is equal`() {
        val viaKingsKnight = Position.START.playUci("g1f3", "g8f6", "b1c3", "b8c6")
        val viaQueensKnight = Position.START.playUci("b1c3", "b8c6", "g1f3", "g8f6")

        assertEquals(viaKingsKnight, viaQueensKnight)
        assertEquals(viaKingsKnight.hashCode(), viaQueensKnight.hashCode())
        assertEquals(viaKingsKnight, position(viaKingsKnight.fen))
        assertNotEquals(Position.START, viaKingsKnight)
        // Same pieces, other side to move.
        assertNotEquals(position("4k3/8/8/8/8/8/8/4K3 w - - 0 1"), position("4k3/8/8/8/8/8/8/4K3 b - - 0 1"))
    }

    @Test
    fun `reading a position's own FEN gives the same position and moves`() {
        var position = Position.START
        for (uci in listOf("e2e4", "d7d5", "e4e5", "f7f5", "e5f6", "g8f6", "g1f3", "e7e6", "f1e2", "f8e7", "e1g1", "e8g8")) {
            position = position.playUci(uci)
            val again = position(position.fen)

            assertEquals(position, again)
            assertEquals(position.legalMoves.toSet(), again.legalMoves.toSet())
        }
    }
}

/** Legal moves, playing a move, check, mate and stalemate. */
class PositionMovesTest {

    @Test
    fun `the starting position has 20 legal moves`() {
        val start = Position.START

        assertEquals(20, start.legalMoves.size)
        assertEquals(setOf(Square.F3, Square.H3), start.legalDestinations(Square.G1))
        assertEquals(setOf(Square.E3, Square.E4), start.legalDestinations(Square.E2))
        assertEquals(listOf(move("e2e3"), move("e2e4")), start.legalMovesFrom(Square.E2).sortedBy { it.uci })
    }

    @Test
    fun `a blocked piece, the opponent's piece and an empty square have no destinations`() {
        val start = Position.START

        assertEquals(emptySet(), start.legalDestinations(Square.E1))
        assertEquals(emptySet(), start.legalDestinations(Square.E7))
        assertEquals(emptySet(), start.legalDestinations(Square.E4))
        assertEquals(emptyList(), start.legalMovesFrom(Square.E7))
    }

    @Test
    fun `playing a move gives a new position and leaves the old one alone`() {
        val before = Position.START
        val after = before.play(move("e2e4"))

        assertEquals(START_FEN, before.fen)
        assertEquals(WHITE_PAWN, before.pieceAt(Square.E2))
        assertNull(before.pieceAt(Square.E4))
        assertEquals(Color.WHITE, before.sideToMove)

        assertNull(after.pieceAt(Square.E2))
        assertEquals(WHITE_PAWN, after.pieceAt(Square.E4))
        assertEquals(Color.BLACK, after.sideToMove)
        assertEquals(20, after.legalMoves.size)
    }

    @Test
    fun `a move that is not legal is refused`() {
        val start = Position.START
        val notLegal = listOf(
            "e2e5", // too far
            "e7e5", // the other side's pawn
            "e4e5", // empty square
            "e1e2", // own pawn in the way
            "a1a3", // jumping over a pawn
            "e2e2", // going nowhere
            "e2e4q", // a promotion that is none
        )
        for (uci in notLegal) {
            assertFalse(start.isLegal(move(uci)), uci)
            assertNull(start.playOrNull(move(uci)), uci)
            assertFailsWith<IllegalArgumentException>(uci) { start.play(move(uci)) }
        }
        assertTrue(start.isLegal(move("e2e4")))
    }

    @Test
    fun `a move that leaves the king in check is not legal`() {
        // The knight on e3 is pinned to the king by the rook.
        val position = position("4r2k/8/8/8/8/4N3/8/4K3 w - - 0 1")

        assertEquals(emptySet(), position.legalDestinations(Square.E3))
        assertFalse(position.isLegal(move("e3c4")))
    }

    @Test
    fun `check that can be answered`() {
        // 1. e4 d5 2. Bb5+
        val position = position("rnbqkbnr/ppp1pppp/8/1B1p4/4P3/8/PPPP1PPP/RNBQK1NR b KQkq - 1 2")

        assertTrue(position.isCheck)
        assertFalse(position.isCheckmate)
        assertFalse(position.isStalemate)
        assertEquals(Square.E8, position.checkedKingSquare)
        // Block on c6 or d7 (pawn, knight, bishop or queen); the king has no square.
        assertEquals(setOf("c7c6", "b8c6", "b8d7", "c8d7", "d8d7"), position.legalMoves.map { it.uci }.toSet())
    }

    @Test
    fun `checkmate`() {
        // Fool's mate: 1. f3 e5 2. g4 Qh4#
        val position = Position.START.playUci("f2f3", "e7e5", "g2g4", "d8h4")

        assertTrue(position.isCheck)
        assertTrue(position.isCheckmate)
        assertFalse(position.isStalemate)
        assertEquals(emptyList(), position.legalMoves)
        assertEquals(Square.E1, position.checkedKingSquare)
        assertEquals("rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3", position.fen)
    }

    @Test
    fun `stalemate`() {
        val position = position("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1")

        assertFalse(position.isCheck)
        assertFalse(position.isCheckmate)
        assertTrue(position.isStalemate)
        assertEquals(emptyList(), position.legalMoves)
        assertNull(position.checkedKingSquare)
    }

    @Test
    fun `no check in a quiet position`() {
        val start = Position.START

        assertFalse(start.isCheck)
        assertFalse(start.isCheckmate)
        assertFalse(start.isStalemate)
        assertNull(start.checkedKingSquare)
    }

    @Test
    fun `king squares`() {
        val position = position("2kr1b1r/p1p2pp1/2pqb3/7p/3N2n1/2NPB3/PPP2PPP/R2Q1RK1 w - - 2 13")

        assertEquals(Square.G1, position.kingSquare(Color.WHITE))
        assertEquals(Square.C8, position.kingSquare(Color.BLACK))
    }

    @Test
    fun `the halfmove clock restarts on a pawn move or capture and the move number goes up after Black`() {
        var position = position("4k3/8/8/8/8/6p1/4P3/4K1N1 w - - 10 20")

        position = position.playUci("g1f3")
        assertEquals("4k3/8/8/8/8/5Np1/4P3/4K3 b - - 11 20", position.fen)
        position = position.playUci("e8d8")
        assertEquals("3k4/8/8/8/8/5Np1/4P3/4K3 w - - 12 21", position.fen)
        assertEquals(21, position.fullMoveNumber)
        position = position.playUci("e2e3")
        assertEquals("3k4/8/8/8/8/4PNp1/8/4K3 b - - 0 21", position.fen)
        position = position.playUci("d8e8", "f3h4", "g3g2")
        assertEquals("4k3/8/8/8/7N/4P3/6p1/4K3 w - - 0 23", position.fen)
        position = position.playUci("e1d2", "e8d8")
        assertEquals("3k4/8/8/8/7N/4P3/3K2p1/8 w - - 2 24", position.fen)
        position = position.playUci("h4g2") // the knight takes the pawn
        assertEquals("3k4/8/8/8/8/4P3/3K2N1/8 b - - 0 24", position.fen)
    }
}

/** En passant, castling and promotion. */
class PositionSpecialMovesTest {

    @Test
    fun `en passant by Black takes the pawn that just passed`() {
        val before = position("rnbqkbnr/ppp1pppp/8/8/3p4/8/PPPPPPPP/RNBQKBNR w KQkq - 0 3").playUci("e2e4")
        val capture = move("d4e3")

        assertTrue(before.isLegal(capture))
        assertTrue(before.isEnPassant(capture))
        assertTrue(before.isCapture(capture))
        assertTrue(Square.E3 in before.legalDestinations(Square.D4))

        val after = before.play(capture)
        assertEquals(BLACK_PAWN, after.pieceAt(Square.E3))
        assertNull(after.pieceAt(Square.E4))
        assertNull(after.pieceAt(Square.D4))
        assertEquals("rnbqkbnr/ppp1pppp/8/8/8/4p3/PPPP1PPP/RNBQKBNR w KQkq - 0 4", after.fen)
    }

    @Test
    fun `en passant by White, read from a FEN`() {
        // Black has just played f7-f5; the d5 pawn got there earlier.
        val before = position("rnbqkbnr/ppp1p1pp/8/3pPp2/8/8/PPPP1PPP/RNBQKBNR w KQkq f6 0 3")

        assertTrue(before.isLegal(move("e5f6")))
        assertFalse(before.isLegal(move("e5d6")))

        val after = before.playUci("e5f6")
        assertEquals(WHITE_PAWN, after.pieceAt(Square.F6))
        assertNull(after.pieceAt(Square.F5))
        assertNull(after.pieceAt(Square.E5))
        assertEquals(BLACK_PAWN, after.pieceAt(Square.D5))
        assertEquals("rnbqkbnr/ppp1p1pp/5P2/3p4/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 3", after.fen)
    }

    @Test
    fun `en passant is only possible on the very next move`() {
        val later = position("rnbqkbnr/ppp1pppp/8/8/3p4/8/PPPPPPPP/RNBQKBNR w KQkq - 0 3")
            .playUci("e2e4", "a7a6", "a2a3")

        assertFalse(later.isLegal(move("d4e3")))
        assertEquals(setOf(Square.D3), later.legalDestinations(Square.D4))
    }

    @Test
    fun `en passant is not legal when it would uncover a check along the rank`() {
        // After g2-g4 the f4 pawn stands next to it, but taking would clear the fourth rank
        // between the rook on b4 and the king on h4.
        val position = position("8/8/8/8/1R3p1k/8/6P1/4K3 w - - 0 1").playUci("g2g4")

        assertFalse(position.isLegal(move("f4g3")))
        assertEquals("8/8/8/8/1R3pPk/8/8/4K3 b - - 0 1", position.fen)
    }

    @Test
    fun `an ordinary capture is a capture but not en passant`() {
        val position = position("rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2")

        assertTrue(position.isCapture(move("e4d5")))
        assertFalse(position.isEnPassant(move("e4d5")))
        assertFalse(position.isCapture(move("e4e5")))
        assertFalse(position.isEnPassant(move("e4e5")))
    }

    @Test
    fun `white castles kingside`() {
        val before = position(CASTLING_FEN)
        val castle = move("e1g1")

        assertTrue(before.isLegal(castle))
        assertTrue(before.isCastling(castle))
        assertFalse(before.isCapture(castle))

        val after = before.play(castle)
        assertEquals(WHITE_KING, after.pieceAt(Square.G1))
        assertEquals(WHITE_ROOK, after.pieceAt(Square.F1))
        assertNull(after.pieceAt(Square.E1))
        assertNull(after.pieceAt(Square.H1))
        assertEquals("r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R4RK1 b kq - 1 1", after.fen)
    }

    @Test
    fun `white castles queenside`() {
        val before = position(CASTLING_FEN)
        val castle = move("e1c1")

        assertTrue(before.isCastling(castle))

        val after = before.play(castle)
        assertEquals(WHITE_KING, after.pieceAt(Square.C1))
        assertEquals(WHITE_ROOK, after.pieceAt(Square.D1))
        assertNull(after.pieceAt(Square.A1))
        assertNull(after.pieceAt(Square.B1))
        assertNull(after.pieceAt(Square.E1))
        assertEquals("r3k2r/pppppppp/8/8/8/8/PPPPPPPP/2KR3R b kq - 1 1", after.fen)
    }

    @Test
    fun `black castles kingside`() {
        val before = position("r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R b KQkq - 0 1")

        val after = before.playUci("e8g8")
        assertEquals(BLACK_KING, after.pieceAt(Square.G8))
        assertEquals(BLACK_ROOK, after.pieceAt(Square.F8))
        assertNull(after.pieceAt(Square.E8))
        assertNull(after.pieceAt(Square.H8))
        assertEquals("r4rk1/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQ - 1 2", after.fen)
    }

    @Test
    fun `black castles queenside`() {
        val before = position("r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R b KQkq - 0 1")

        val after = before.playUci("e8c8")
        assertEquals(BLACK_KING, after.pieceAt(Square.C8))
        assertEquals(BLACK_ROOK, after.pieceAt(Square.D8))
        assertNull(after.pieceAt(Square.A8))
        assertNull(after.pieceAt(Square.E8))
        assertEquals("2kr3r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQ - 1 2", after.fen)
    }

    @Test
    fun `a king that can castle has the squares two files away as destinations`() {
        assertEquals(
            setOf(Square.C1, Square.D1, Square.F1, Square.G1),
            position(CASTLING_FEN).legalDestinations(Square.E1),
        )
    }

    @Test
    fun `a one-square king move is not castling`() {
        val position = position(CASTLING_FEN)

        assertFalse(position.isCastling(move("e1f1")))
        assertFalse(position.isCastling(move("a1c1")))
    }

    @Test
    fun `no castling through, into or out of check`() {
        // A rook on f3 covers f1: not kingside, but queenside is fine.
        val through = position("r3k2r/8/8/8/8/5r2/8/R3K2R w KQkq - 0 1")
        assertFalse(through.isLegal(move("e1g1")))
        assertTrue(through.isLegal(move("e1c1")))

        // A rook on g3 covers g1, where the king would land.
        val into = position("r3k2r/8/8/8/8/6r1/8/R3K2R w KQkq - 0 1")
        assertFalse(into.isLegal(move("e1g1")))
        assertTrue(into.isLegal(move("e1c1")))

        // A rook on e3 gives check.
        val outOf = position("r3k2r/8/8/8/8/4r3/8/R3K2R w KQkq - 0 1")
        assertTrue(outOf.isCheck)
        assertFalse(outOf.isLegal(move("e1g1")))
        assertFalse(outOf.isLegal(move("e1c1")))
    }

    @Test
    fun `queenside castling is allowed when only the rook's path is attacked`() {
        // A rook on b3 covers b1, which the king does not cross.
        val position = position("r3k2r/8/8/8/8/1r6/8/R3K2R w KQkq - 0 1")

        assertTrue(position.isLegal(move("e1c1")))
        assertTrue(position.isLegal(move("e1g1")))
    }

    @Test
    fun `no castling with a piece in between`() {
        val position = position("r3k2r/8/8/8/8/8/8/RN2K1NR w KQkq - 0 1")

        assertFalse(position.isLegal(move("e1g1")))
        assertFalse(position.isLegal(move("e1c1")))
    }

    @Test
    fun `moving the king gives up both castling rights for good`() {
        val position = position(CASTLING_FEN).playUci("e1f1", "a7a6", "f1e1", "a6a5")

        assertEquals("r3k2r/1ppppppp/8/p7/8/8/PPPPPPPP/R3K2R w kq - 0 3", position.fen)
        assertFalse(position.isLegal(move("e1g1")))
        assertFalse(position.isLegal(move("e1c1")))
    }

    @Test
    fun `moving a rook gives up castling on that side`() {
        val position = position(CASTLING_FEN).playUci("h1g1", "a8b8", "g1h1", "b8a8")

        assertEquals("r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w Qk - 4 3", position.fen)
        assertFalse(position.isLegal(move("e1g1")))
        assertTrue(position.isLegal(move("e1c1")))
    }

    @Test
    fun `losing a rook on its starting square gives up castling on that side`() {
        val position = position("r3k2r/8/8/8/8/8/6b1/R3K2R b KQkq - 0 1").playUci("g2h1")

        assertEquals("r3k2r/8/8/8/8/8/8/R3K2b w Qkq - 0 2", position.fen)
        assertFalse(position.isLegal(move("e1g1")))
        assertTrue(position.isLegal(move("e1c1")))
    }

    @Test
    fun `a pawn reaching the last rank can become a queen, rook, bishop or knight`() {
        val before = position("8/4P3/8/8/8/8/k7/4K3 w - - 0 1")

        assertTrue(before.isPromotion(Square.E7, Square.E8))
        assertEquals(setOf(Square.E8), before.legalDestinations(Square.E7))
        assertEquals(
            setOf("e7e8q", "e7e8r", "e7e8b", "e7e8n"),
            before.legalMovesFrom(Square.E7).map { it.uci }.toSet(),
        )
        for (type in PieceType.PROMOTIONS) {
            val after = before.play(Move(Square.E7, Square.E8, type))

            assertEquals(Piece(Color.WHITE, type), after.pieceAt(Square.E8))
            assertNull(after.pieceAt(Square.E7))
        }
        assertEquals("4N3/8/8/8/8/8/k7/4K3 b - - 0 1", before.playUci("e7e8n").fen)
    }

    @Test
    fun `a promotion without its piece is not legal`() {
        val position = position("8/4P3/8/8/8/8/k7/4K3 w - - 0 1")

        assertFalse(position.isLegal(Move(Square.E7, Square.E8)))
        assertNull(position.playOrNull(Move(Square.E7, Square.E8)))
    }

    @Test
    fun `only a legal pawn move to the last rank is a promotion`() {
        val position = position("8/4P3/8/8/8/8/k7/4K3 w - - 0 1")

        assertFalse(position.isPromotion(Square.E1, Square.E2)) // a king move
        assertFalse(position.isPromotion(Square.E7, Square.D8)) // nothing to capture there
        assertFalse(Position.START.isPromotion(Square.E2, Square.E4))
        // A blocked pawn on the seventh rank cannot promote.
        assertFalse(position("4k3/4P3/8/8/8/8/8/4K3 w - - 0 1").isPromotion(Square.E7, Square.E8))
    }

    @Test
    fun `under-promotion to a knight can give a check that a queen would not`() {
        val before = position("8/5P1k/8/8/8/8/8/K7 w - - 0 1")

        assertTrue(before.playUci("f7f8n").isCheck)
        assertFalse(before.playUci("f7f8q").isCheck)
    }

    @Test
    fun `Black promotes by capturing or by stepping forward`() {
        val before = position("4k3/8/8/8/8/8/p7/1N2K3 b - - 0 1")

        assertTrue(before.isPromotion(Square.A2, Square.A1))
        assertTrue(before.isPromotion(Square.A2, Square.B1))
        assertEquals(setOf(Square.A1, Square.B1), before.legalDestinations(Square.A2))
        assertEquals(8, before.legalMovesFrom(Square.A2).size)
        assertTrue(before.isCapture(move("a2b1r")))
        assertFalse(before.isCapture(move("a2a1r")))

        val after = before.playUci("a2b1r")
        assertEquals(BLACK_ROOK, after.pieceAt(Square.B1))
        assertNull(after.pieceAt(Square.A2))
        assertTrue(after.isCheck)
        assertEquals("4k3/8/8/8/8/8/8/1r2K3 w - - 0 2", after.fen)
    }
}
