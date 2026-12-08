package io.github.osu87.chesspuzzles.core

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.move.Move
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Checks that the chesslib dependency is on the classpath and behaves as the app expects. */
class ChesslibTest {

    @Test
    fun `starting position has 20 legal moves`() {
        val board = Board()

        assertEquals(20, board.legalMoves().size)
    }

    @Test
    fun `a checkmate position is detected as mate`() {
        // Fool's mate: 1. f3 e5 2. g4 Qh4#
        val board = Board()
        board.loadFromFen("rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3")

        assertTrue(board.isMated)
        assertTrue(board.legalMoves().isEmpty())
    }

    @Test
    fun `playing UCI moves from the start reaches the same mate`() {
        val board = Board()
        val moves = listOf("f2f3", "e7e5", "g2g4", "d8h4")

        for (uci in moves) {
            val move = Move(uci, board.sideToMove)
            assertTrue(move in board.legalMoves(), "$uci should be legal")
            board.doMove(move)
        }

        assertEquals(Side.WHITE, board.sideToMove)
        assertTrue(board.isMated)
    }

    @Test
    fun `a check that can be answered is not mate`() {
        // 1. e4 d5 2. Bb5+ : Black is in check but can block or capture.
        val board = Board()
        board.loadFromFen("rnbqkbnr/ppp1pppp/8/1B1p4/4P3/8/PPPP1PPP/RNBQK1NR b KQkq - 1 2")

        assertTrue(board.isKingAttacked)
        assertFalse(board.isMated)
    }
}
