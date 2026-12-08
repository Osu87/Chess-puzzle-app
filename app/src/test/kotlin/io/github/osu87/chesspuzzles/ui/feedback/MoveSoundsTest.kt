package io.github.osu87.chesspuzzles.ui.feedback

import io.github.osu87.chesspuzzles.ui.board.BoardMove
import io.github.osu87.chesspuzzles.ui.board.BoardPosition
import io.github.osu87.chesspuzzles.ui.board.Square
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Which changes of position make a sound (or a vibration), and which sound. */
class MoveSoundsTest {

    private fun move(uci: String) = BoardMove(Square(uci.substring(0, 2)), Square(uci.substring(2, 4)))
    private fun fen(placement: String) = BoardPosition.fromFen(placement)

    private val start = BoardPosition.Start
    private val e4 = fen("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR")

    @Test
    fun `a quiet move makes the move sound`() {
        assertEquals(MoveSound.Move, MoveSounds.of(start, e4, move("e2e4")))
    }

    @Test
    fun `a capture makes the capture sound`() {
        val before = fen("rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR")
        val after = fen("rnbqkbnr/ppp1pppp/8/3P4/8/8/PPPP1PPP/RNBQKBNR")
        assertEquals(MoveSound.Capture, MoveSounds.of(before, after, move("e4d5")))
    }

    @Test
    fun `en passant is a capture, castling a move`() {
        val before = fen("4k3/8/8/3pP3/8/8/8/4K3")
        val after = fen("4k3/8/3P4/8/8/8/8/4K3")
        assertEquals(MoveSound.Capture, MoveSounds.of(before, after, move("e5d6")))

        val castle = fen("4k3/8/8/8/8/8/8/R3K2R")
        val castled = fen("4k3/8/8/8/8/8/8/R4RK1")
        assertEquals(MoveSound.Move, MoveSounds.of(castle, castled, move("e1g1")))
    }

    @Test
    fun `a promotion sounds too`() {
        val before = fen("4k3/P7/8/8/8/8/8/4K3")
        val after = fen("Q3k3/8/8/8/8/8/8/4K3")
        assertEquals(MoveSound.Move, MoveSounds.of(before, after, move("a7a8")))
    }

    @Test
    fun `nothing sounds without a move, or for the first position`() {
        assertNull(MoveSounds.of(null, e4, move("e2e4")))
        assertNull(MoveSounds.of(start, e4, null))
        assertNull(MoveSounds.of(e4, e4, move("e2e4")))
    }

    @Test
    fun `a move taken back, or a new position, is silent`() {
        // The wrong move e2e4 taken back: the last move shown is the opponent's earlier one.
        val earlier = fen("rnbqkbnr/pppp1ppp/8/4p3/8/8/PPPPPPPP/RNBQKBNR")
        val wrong = fen("rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR")
        assertNull(MoveSounds.of(wrong, earlier, move("e7e5")))
        // A different puzzle: far more than one move's squares changed.
        assertNull(MoveSounds.of(e4, fen("8/8/8/4k3/8/8/8/4K3"), move("e2e4")))
    }
}
