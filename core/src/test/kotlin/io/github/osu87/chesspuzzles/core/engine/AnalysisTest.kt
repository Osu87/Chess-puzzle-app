package io.github.osu87.chesspuzzles.core.engine

import io.github.osu87.chesspuzzles.core.chess.Color
import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnalysisTest {

    private fun moves(text: String) = text.split(' ').map(Move::fromUci)

    private fun info(line: String) = UciMessage.parse(line) as UciMessage.Info

    @Test
    fun `centipawn text has one decimal and a sign`() {
        assertEquals("+0.3", Evaluation.Centipawns(25).text)
        assertEquals("+0.3", Evaluation.Centipawns(30).text)
        assertEquals("-1.2", Evaluation.Centipawns(-123).text)
        assertEquals("-1.3", Evaluation.Centipawns(-125).text)
        assertEquals("0.0", Evaluation.Centipawns(0).text)
        assertEquals("0.0", Evaluation.Centipawns(-4).text)
        assertEquals("+0.1", Evaluation.Centipawns(5).text)
        assertEquals("+12.5", Evaluation.Centipawns(1250).text)
    }

    @Test
    fun `mate and game-over text`() {
        assertEquals("#3", Evaluation.MateIn(3).text)
        assertEquals("-#2", Evaluation.MateIn(-2).text)
        assertEquals("1-0", Evaluation.Checkmate(Color.WHITE).text)
        assertEquals("0-1", Evaluation.Checkmate(Color.BLACK).text)
        assertEquals("½-½", Evaluation.Stalemate.text)
        assertFailsWith<IllegalArgumentException> { Evaluation.MateIn(0) }
    }

    @Test
    fun `the bar runs from 0 for Black to 1 for White`() {
        assertEquals(0.5, Evaluation.Centipawns(0).bar)
        val plus2 = Evaluation.Centipawns(200).bar
        assertTrue(plus2 > 0.67 && plus2 < 0.68, "$plus2")
        assertEquals(1.0, Evaluation.Centipawns(200).bar + Evaluation.Centipawns(-200).bar, 1e-12)
        assertTrue(Evaluation.Centipawns(100_000).bar <= 1.0 && Evaluation.Centipawns(-100_000).bar >= 0.0)
        assertTrue(Evaluation.Centipawns(300).bar > Evaluation.Centipawns(100).bar)
        assertEquals(1.0, Evaluation.MateIn(5).bar)
        assertEquals(0.0, Evaluation.MateIn(-1).bar)
        assertEquals(1.0, Evaluation.Checkmate(Color.WHITE).bar)
        assertEquals(0.0, Evaluation.Checkmate(Color.BLACK).bar)
        assertEquals(0.5, Evaluation.Stalemate.bar)
    }

    @Test
    fun `scores are turned to White's point of view`() {
        val blackToMove = Position.START.play(Move.fromUci("e2e4"))
        assertEquals(Evaluation.Centipawns(30), Evaluation.of(UciScore.Centipawns(30), Position.START))
        assertEquals(Evaluation.Centipawns(32), Evaluation.of(UciScore.Centipawns(-32), blackToMove))
        assertEquals(Evaluation.MateIn(-3), Evaluation.of(UciScore.Mate(3), blackToMove))
        assertEquals(Evaluation.MateIn(2), Evaluation.of(UciScore.Mate(-2), blackToMove))
    }

    @Test
    fun `mate in 2 for White from the fixture`() {
        val position = Position.fromFen(EngineFixtures.MATE_IN_2)
        val last = EngineFixtures.lines("mate_in_2.txt").mapNotNull(UciMessage::parse).filterIsInstance<UciMessage.Info>().last()
        val line = assertNotNull(AnalysisLine.of(last, position))
        assertEquals(Evaluation.MateIn(2), line.evaluation)
        assertEquals("#2", line.evaluation.text)
        assertEquals(moves("e2e8 a8e8 e1e8"), line.moves)
        assertEquals("1. Re8+ Rxe8 2. Rxe8#", line.san)
        assertEquals(4, line.depth)
    }

    @Test
    fun `Black to move being mated is a mate for White`() {
        val position = Position.fromFen(EngineFixtures.BEING_MATED)
        val last = EngineFixtures.lines("being_mated.txt").mapNotNull(UciMessage::parse).filterIsInstance<UciMessage.Info>().last()
        val line = assertNotNull(AnalysisLine.of(last, position))
        assertEquals(Evaluation.MateIn(1), line.evaluation) // engine: "score mate -1", Black to move
        assertEquals("#1", line.evaluation.text)
        assertEquals("1... Rxe8 2. Rxe8#", line.san)
    }

    @Test
    fun `checkmate and stalemate on the board`() {
        val mated = Position.fromFen(EngineFixtures.CHECKMATE)
        val mateInfo = EngineFixtures.lines("checkmate.txt").mapNotNull(UciMessage::parse).filterIsInstance<UciMessage.Info>().single()
        val mateLine = assertNotNull(AnalysisLine.of(mateInfo, mated))
        assertEquals(Evaluation.Checkmate(Color.BLACK), mateLine.evaluation)
        assertEquals("0-1", mateLine.evaluation.text)
        assertEquals(emptyList(), mateLine.moves)
        assertEquals("", mateLine.san)
        assertEquals(0, mateLine.depth)

        val stalemate = Position.fromFen(EngineFixtures.STALEMATE)
        val staleInfo = EngineFixtures.lines("stalemate.txt").mapNotNull(UciMessage::parse).filterIsInstance<UciMessage.Info>().single()
        assertEquals(Evaluation.Stalemate, assertNotNull(AnalysisLine.of(staleInfo, stalemate)).evaluation)
    }

    @Test
    fun `WDL is turned to White's point of view`() {
        val blackToMove = Position.START.play(Move.fromUci("e2e4"))
        val line = assertNotNull(AnalysisLine.of(info("info depth 5 multipv 1 score cp -30 wdl 50 900 50 pv e7e5"), blackToMove))
        assertEquals(Wdl(50, 900, 50), line.wdl)
        val skewed = assertNotNull(AnalysisLine.of(info("info depth 5 score cp -90 wdl 10 800 190 pv e7e5"), blackToMove))
        assertEquals(Wdl(190, 800, 10), skewed.wdl)
        val white = assertNotNull(AnalysisLine.of(info("info depth 5 score cp 90 wdl 190 800 10 pv e2e4"), Position.START))
        assertEquals(Wdl(190, 800, 10), white.wdl)
        assertNull(AnalysisLine.of(info("info depth 5 score cp 90 pv e2e4"), Position.START)?.wdl)
    }

    @Test
    fun `a pv with an illegal move is cut there`() {
        val line = assertNotNull(AnalysisLine.of(info("info depth 5 score cp 20 pv e2e4 e7e5 e4e5 g8f6"), Position.START))
        assertEquals(moves("e2e4 e7e5"), line.moves)
        assertEquals("1. e4 e5", line.san)

        val none = assertNotNull(AnalysisLine.of(info("info depth 5 score cp 20 pv a1a8"), Position.START))
        assertEquals(emptyList(), none.moves)
        assertEquals("", none.san)
    }

    @Test
    fun `a promotion without its piece is not legal, so the line stops`() {
        val position = Position.fromFen("8/4P3/8/8/8/8/k7/4K3 w - - 0 1")
        assertEquals(moves("e7e8q"), AnalysisLine.of(info("info depth 1 score cp 900 pv e7e8q"), position)?.moves)
        assertEquals(emptyList(), AnalysisLine.of(info("info depth 1 score cp 900 pv e7e8"), position)?.moves)
    }

    @Test
    fun `an info without a score is no line`() {
        assertNull(AnalysisLine.of(info("info depth 12 currmove e2e4 currmovenumber 1"), Position.START))
    }
}
