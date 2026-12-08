package io.github.osu87.chesspuzzles.core.engine

import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UciMessageTest {

    private fun moves(text: String) = text.split(' ').map(Move::fromUci)

    @Test
    fun `the handshake fixture gives id, options, uciok and readyok, and nothing for the banner`() {
        val lines = EngineFixtures.lines("handshake.txt")
        val parsed = lines.map(UciMessage::parse)

        assertNull(parsed[0], lines[0]) // "Stockfish 19 by the Stockfish developers …"
        assertEquals(UciMessage.Id("name", "Stockfish 19"), parsed[1])
        assertEquals(UciMessage.Id("author", "the Stockfish developers (see AUTHORS file)"), parsed[2])
        val options = parsed.filterIsInstance<UciMessage.Option>().associateBy { it.name }
        assertEquals(19, options.size)
        assertEquals(UciMessage.Option("Threads", UciMessage.OptionType.SPIN, "1", 1, 1024), options["Threads"])
        assertEquals(UciMessage.Option("Hash", UciMessage.OptionType.SPIN, "16", 1, 33554432), options["Hash"])
        assertEquals(UciMessage.Option("Clear Hash", UciMessage.OptionType.BUTTON), options["Clear Hash"])
        assertEquals(UciMessage.Option("UCI_ShowWDL", UciMessage.OptionType.CHECK, "false"), options["UCI_ShowWDL"])
        assertEquals("", options.getValue("Debug Log File").default) // "<empty>"
        assertEquals(UciMessage.OptionType.STRING, options.getValue("Debug Log File").type)
        assertEquals(listOf(UciMessage.UciOk, UciMessage.ReadyOk), parsed.takeLast(2))
    }

    @Test
    fun `a combo option keeps its vars`() {
        assertEquals(
            UciMessage.Option("Style", UciMessage.OptionType.COMBO, "Normal", vars = listOf("Solid", "Normal", "Risky")),
            UciMessage.parse("option name Style type combo default Normal var Solid var Normal var Risky"),
        )
    }

    @Test
    fun `a full info line is read field by field`() {
        val line = "info depth 8 seldepth 11 multipv 1 score cp 25 nodes 2712 nps 271200 hashfull 0 " +
            "tbhits 0 time 10 pv e2e4 c7c5 g1f3 b8c6 b1c3 a7a6 d2d4 c5d4 f3d4"
        assertEquals(
            UciMessage.Info(
                depth = 8, selDepth = 11, multiPv = 1, score = UciScore.Centipawns(25),
                nodes = 2712, nps = 271200, timeMs = 10,
                pv = moves("e2e4 c7c5 g1f3 b8c6 b1c3 a7a6 d2d4 c5d4 f3d4"),
            ),
            UciMessage.parse(line),
        )
    }

    @Test
    fun `wdl, mate scores and bounds`() {
        val wdl = assertIs<UciMessage.Info>(
            UciMessage.parse("info depth 1 seldepth 5 multipv 2 score cp 32 wdl 64 931 5 nodes 136 nps 136000 hashfull 0 tbhits 0 time 1 pv f1b5"),
        )
        assertEquals(Wdl(64, 931, 5), wdl.wdl)
        assertEquals(2, wdl.multiPv)

        assertEquals(UciScore.Mate(2), (UciMessage.parse("info depth 4 score mate 2 pv e2e8") as UciMessage.Info).score)
        assertEquals(UciScore.Mate(-1), (UciMessage.parse("info depth 4 score mate -1") as UciMessage.Info).score)
        val upper = UciMessage.parse("info depth 20 seldepth 38 multipv 1 score cp -23 upperbound nodes 529877 pv e7e5 g1f3")
        assertEquals(UciScore.Centipawns(-23, ScoreBound.UPPER), (upper as UciMessage.Info).score)
        assertEquals(529877L, upper.nodes)
        val lower = UciMessage.parse("info depth 9 score mate 3 lowerbound nodes 5")
        assertEquals(UciScore.Mate(3, ScoreBound.LOWER), (lower as UciMessage.Info).score)
    }

    @Test
    fun `checkmate and stalemate answers`() {
        assertEquals(UciMessage.Info(depth = 0, score = UciScore.Mate(0)), UciMessage.parse("info depth 0 score mate 0"))
        assertEquals(UciMessage.Info(depth = 0, score = UciScore.Centipawns(0)), UciMessage.parse("info depth 0 score cp 0"))
        assertEquals(UciMessage.BestMove(null), UciMessage.parse("bestmove (none)"))
    }

    @Test
    fun `bestmove with and without ponder`() {
        assertEquals(UciMessage.BestMove(Move.fromUci("e2e4"), Move.fromUci("c7c5")), UciMessage.parse("bestmove e2e4 ponder c7c5"))
        assertEquals(UciMessage.BestMove(Move.fromUci("e7e8q")), UciMessage.parse("bestmove e7e8q"))
    }

    @Test
    fun `info lines without a score, such as currmove, still parse`() {
        assertEquals(
            UciMessage.Info(depth = 12),
            UciMessage.parse("info depth 12 currmove e2e4 currmovenumber 1"),
        )
    }

    @Test
    fun `a pv stops at the first token that is not a move`() {
        val info = UciMessage.parse("info depth 3 pv e2e4 e7e5 nodes 99") as UciMessage.Info
        assertEquals(moves("e2e4 e7e5"), info.pv)
        assertEquals(99L, info.nodes)
    }

    @Test
    fun `lines that are not understood are ignored, never an exception`() {
        val junk = listOf(
            "", "   ", "Stockfish 19 by the Stockfish developers (see AUTHORS file)",
            "info string NNUE evaluation using nn-1a298aa575a0.nnue", "No such option: Foo",
            "Unknown command: 'foo'. Type help for more information.",
            "uciok extra", "bestmove", "bestmove e9e4", "id", "id name",
            "info depth x", "info depth", "info score cp", "info score cp abc", "info score foo 3",
            "info wdl 1 2", "info nodes 1.5", "option name Foo", "option type spin", "option name X type weird",
            "option name X type spin min z", "option garbage", "readyok now",
        )
        for (line in junk) assertNull(UciMessage.parse(line), line)
    }

    @Test
    fun `every line of every fixture parses without an exception`() {
        val names = listOf(
            "handshake.txt", "startpos_depth8.txt", "mate_in_2.txt", "being_mated.txt", "checkmate.txt",
            "stalemate.txt", "multipv3_wdl.txt", "bad_option.txt", "stopped_infinite.txt",
        )
        for (name in names) {
            val parsed = EngineFixtures.lines(name).map(UciMessage::parse)
            assertTrue(parsed.any { it != null }, name)
        }
        // "No such option: Foo" and the banner are ignored; readyok is kept.
        assertEquals(listOf<UciMessage?>(null, null, UciMessage.ReadyOk), EngineFixtures.lines("bad_option.txt").map(UciMessage::parse))
    }

    @Test
    fun `commands are formatted as UCI wants`() {
        assertEquals("uci", UciCommands.UCI)
        assertEquals("isready", UciCommands.IS_READY)
        assertEquals("ucinewgame", UciCommands.UCI_NEW_GAME)
        assertEquals("stop", UciCommands.STOP)
        assertEquals("quit", UciCommands.QUIT)
        assertEquals("setoption name MultiPV value 3", UciCommands.setOption("MultiPV", "3"))
        assertEquals("setoption name Clear Hash", UciCommands.setOption("Clear Hash"))
        assertEquals("go depth 12", UciCommands.go(SearchLimit.Depth(12)))
        assertEquals("go movetime 500", UciCommands.go(SearchLimit.MoveTime(500)))
        assertEquals("go infinite", UciCommands.go(SearchLimit.Infinite))
        assertEquals("position fen rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", UciCommands.position(Position.START))
        assertEquals(
            "position fen rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1 moves e2e4 e7e5",
            UciCommands.position(Position.START, moves("e2e4 e7e5")),
        )
    }

    @Test
    fun `commands that would upset the engine are refused`() {
        assertFailsWith<IllegalArgumentException> { UciCommands.position(Position.START, moves("e2e5")) }
        assertFailsWith<IllegalArgumentException> { UciCommands.position(Position.START, moves("e2e4 e2e4")) }
        assertFailsWith<IllegalArgumentException> { UciCommands.setOption("Hash", "16\ngo infinite") }
        assertFailsWith<IllegalArgumentException> { UciCommands.setOption(" ") }
        assertFailsWith<IllegalArgumentException> { SearchLimit.Depth(0) }
        assertFailsWith<IllegalArgumentException> { SearchLimit.MoveTime(0) }
    }
}
