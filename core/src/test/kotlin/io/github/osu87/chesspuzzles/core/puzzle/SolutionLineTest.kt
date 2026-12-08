package io.github.osu87.chesspuzzles.core.puzzle

import io.github.osu87.chesspuzzles.core.chess.Color
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.chess.moves
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SolutionLineTest {

    @Test
    fun `the line has every move and one position more, starting at the stored position`() {
        val puzzle = TestPuzzles.MATE_IN_TWO
        val line = SolutionLine.of(puzzle)

        assertEquals(moves("h6g5 h1h5 g6h5 b7g7"), line.moves)
        assertEquals(5, line.positions.size)
        assertEquals(puzzle.fen, line.positions[0].fen)

        var position = Position.fromFen(puzzle.fen)
        for ((index, move) in line.moves.withIndex()) {
            position = position.play(move)
            assertEquals(position, line.positions[index + 1])
        }
        assertEquals("8/6Qp/3q1p2/2p1p1kp/4P1P1/1PP2PK1/r2r4/8 b - - 1 46", line.positions.last().fen)
        assertTrue(line.positions.last().isCheckmate)
    }

    @Test
    fun `each move comes with its notation`() {
        assertEquals(listOf("Kg5", "Rh5+", "gxh5", "Qg7#"), SolutionLine.of(TestPuzzles.MATE_IN_TWO).sans)
        assertEquals(listOf("Bg4", "O-O-O+", "Kc8", "Nxe4"), SolutionLine.of(TestPuzzles.CASTLING).sans)
        assertEquals(listOf("Qb7", "Bh6", "f5", "exf6"), SolutionLine.of(TestPuzzles.EN_PASSANT).sans)
        assertEquals(
            listOf("Ra7", "Bc6", "Ra6", "d7", "Rxc6", "d8=Q+"),
            SolutionLine.of(TestPuzzles.PROMOTION).sans,
        )
        assertEquals(listOf("Rxg4", "e8=N+", "Qxe8"), SolutionLine.of(TestPuzzles.UNDER_PROMOTION).sans.take(3))
    }

    @Test
    fun `the solver has the side that does not move first`() {
        assertEquals(Color.WHITE, SolutionLine.of(TestPuzzles.MATE_IN_TWO).solverColor)
        assertEquals(Color.BLACK, SolutionLine.of(TestPuzzles.LONG).solverColor)
    }

    @Test
    fun `a long line`() {
        val line = SolutionLine.of(TestPuzzles.LONG)

        assertEquals(34, line.moves.size)
        assertEquals(35, line.positions.size)
        assertEquals(34, line.sans.size)
        assertEquals("h8=Q+", line.sans[28])
        assertEquals("Kxh8", line.sans[29])
        // After 34 half-moves from White's move 49 it is White's move 66.
        assertEquals(66, line.positions.last().fullMoveNumber)
        assertEquals(Color.WHITE, line.positions.last().sideToMove)
    }

    @Test
    fun `a puzzle that cannot be played is refused`() {
        val good = TestPuzzles.MATE_IN_TWO
        val bad = mapOf(
            "no moves" to good.copy(moves = emptyList()),
            "one move" to good.copy(moves = listOf("h6g5")),
            "an odd number of moves" to good.copy(moves = listOf("h6g5", "h1h5", "g6h5")),
            "a first move that is not legal" to good.copy(moves = listOf("h6h5", "h1h5")),
            "a later move that is not legal" to good.copy(moves = listOf("h6g5", "h1h5", "g6h5", "b7b1")),
            "a move that is not UCI" to good.copy(moves = listOf("h6g5", "Rh5+")),
            "a FEN that is not a position" to good.copy(fen = "8/8/8/8/8/8/8/8 w - - 0 1"),
        )
        for ((why, puzzle) in bad) {
            val error = assertFailsWith<IllegalArgumentException>(why) { SolutionLine.of(puzzle) }
            assertTrue(puzzle.id in error.message.orEmpty(), "$why: the message names the puzzle")
        }
    }
}
