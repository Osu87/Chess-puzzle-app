package io.github.osu87.chesspuzzles.core.chess

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Counts every line of play to a fixed depth from well-known test positions and compares with the
 * published numbers (the "perft" results on the Chess Programming Wiki). The positions are built to
 * catch mistakes in en passant, castling, promotion, pins and checks, so a matching count says that
 * [Position.legalMoves] and [Position.play] together follow the rules.
 */
class PerftTest {

    private fun perft(position: Position, depth: Int): Long =
        if (depth == 1) {
            position.legalMoves.size.toLong()
        } else {
            position.legalMoves.sumOf { perft(position.play(it), depth - 1) }
        }

    private fun assertPerft(fen: String, vararg expected: Long) {
        val position = position(fen)
        for ((index, count) in expected.withIndex()) {
            assertEquals(count, perft(position, index + 1), "depth ${index + 1} of $fen")
        }
    }

    @Test
    fun `starting position`() {
        assertPerft("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", 20, 400, 8_902, 197_281)
    }

    @Test
    fun `position 2, with every kind of special move`() {
        assertPerft("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", 48, 2_039, 97_862, 4_085_603)
    }

    @Test
    fun `position 3, with en passant captures that would uncover check`() {
        assertPerft("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", 14, 191, 2_812, 43_238, 674_624)
    }

    @Test
    fun `position 4, with promotions and castling under attack`() {
        assertPerft("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", 6, 264, 9_467, 422_333)
    }

    @Test
    fun `position 4 mirrored, the same counts for Black`() {
        assertPerft("r2q1rk1/pP1p2pp/Q4n2/bbp1p3/Np6/1B3NBn/pPPP1PPP/R3K2R b KQ - 0 1", 6, 264, 9_467, 422_333)
    }

    @Test
    fun `position 5`() {
        assertPerft("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", 44, 1_486, 62_379)
    }

    @Test
    fun `position 6`() {
        assertPerft("r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10", 46, 2_079, 89_890)
    }
}
