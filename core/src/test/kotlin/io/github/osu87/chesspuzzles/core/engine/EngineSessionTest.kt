package io.github.osu87.chesspuzzles.core.engine

import io.github.osu87.chesspuzzles.core.chess.Color
import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.engine.EngineSession.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EngineSessionTest {

    private val start = Position.START
    private val afterE4 = start.play(Move.fromUci("e2e4"))
    private val startFen = "position fen ${start.fen}"
    private val e4Fen = "position fen ${afterE4.fen}"

    private fun feed(session: EngineSession, lines: List<String>): EngineOutput {
        val commands = ArrayList<String>()
        val events = ArrayList<EngineEvent>()
        for (line in lines) {
            val out = session.onLine(line)
            commands += out.commands
            events += out.events
        }
        return EngineOutput(commands, events)
    }

    private fun feed(session: EngineSession, vararg lines: String) = feed(session, lines.toList())

    /** A session that has finished the handshake with the real Stockfish answer. */
    private fun ready(options: EngineOptions = EngineOptions()): EngineSession {
        val session = EngineSession(options)
        session.start()
        feed(session, EngineFixtures.lines("handshake.txt"))
        assertEquals(State.IDLE, session.state)
        return session
    }

    private fun updates(out: EngineOutput) = out.events.filterIsInstance<EngineEvent.Update>()

    @Test
    fun `handshake - uci, then options after uciok, then isready, then Ready`() {
        val session = EngineSession(EngineOptions(threads = 2, hashMb = 64, multiPv = 3, showWdl = true))
        assertEquals(EngineOutput(listOf("uci"), emptyList()), session.start())
        assertEquals(State.STARTING, session.state)

        val lines = EngineFixtures.lines("handshake.txt")
        val beforeUciOk = feed(session, lines.dropLast(2))
        assertEquals(EngineOutput.NONE, beforeUciOk)
        assertEquals("Stockfish 19", session.engineName)
        assertEquals(19, session.engineOptions.size)

        val atUciOk = session.onLine("uciok")
        assertEquals(
            listOf(
                "setoption name Threads value 2",
                "setoption name Hash value 64",
                "setoption name MultiPV value 3",
                "setoption name UCI_ShowWDL value true",
                "isready",
            ),
            atUciOk.commands,
        )
        assertEquals(State.STARTING, session.state)

        assertEquals(EngineOutput(emptyList(), listOf(EngineEvent.Ready("Stockfish 19"))), session.onLine("readyok"))
        assertEquals(State.IDLE, session.state)
    }

    @Test
    fun `default options are sent too, and options the engine lacks are not`() {
        val session = EngineSession()
        session.start()
        feed(session, "id name Tiny", "option name Hash type spin default 16 min 1 max 64")
        assertEquals(listOf("setoption name Hash value 16", "isready"), session.onLine("uciok").commands)
    }

    @Test
    fun `spin values are clamped to the engine's range`() {
        val session = EngineSession(EngineOptions(threads = 5000, hashMb = 0))
        session.start()
        feed(session, "option name Threads type spin default 1 min 1 max 1024", "option name Hash type spin default 16 min 1 max 33554432")
        assertEquals(
            listOf("setoption name Threads value 1024", "setoption name Hash value 1", "isready"),
            session.onLine("uciok").commands,
        )
    }

    @Test
    fun `a request during the handshake waits for readyok, and several collapse to the latest`() {
        val session = EngineSession()
        session.start()
        assertEquals(EngineOutput.NONE, session.analyse(AnalysisRequest(start)))
        feed(session, EngineFixtures.lines("handshake.txt").dropLast(2))
        session.onLine("uciok")
        assertEquals(EngineOutput.NONE, session.analyse(AnalysisRequest(afterE4, SearchLimit.Depth(10), newGame = true)))
        val out = session.onLine("readyok")
        assertEquals(listOf("ucinewgame", e4Fen, "go depth 10"), out.commands)
        assertEquals(listOf<EngineEvent>(EngineEvent.Ready("Stockfish 19")), out.events)
        assertEquals(State.SEARCHING, session.state)
    }

    @Test
    fun `a request before start is kept until the handshake is done`() {
        val session = EngineSession()
        session.analyse(AnalysisRequest(start, SearchLimit.Depth(8)))
        assertEquals(listOf("uci"), session.start().commands)
        val out = feed(session, EngineFixtures.lines("handshake.txt"))
        assertEquals(listOf("setoption name Threads value 1", "setoption name Hash value 16", "setoption name MultiPV value 1",
            "setoption name UCI_ShowWDL value false", "isready", startFen, "go depth 8"), out.commands)
    }

    @Test
    fun `a depth search reports each info and finishes with the real bestmove`() {
        val session = ready()
        assertEquals(listOf(startFen, "go depth 8"), session.analyse(AnalysisRequest(start, SearchLimit.Depth(8))).commands)

        val out = feed(session, EngineFixtures.lines("startpos_depth8.txt"))
        assertEquals(emptyList(), out.commands)
        val updates = updates(out)
        assertEquals((1..8).toList(), updates.map { it.analysis.depth })
        val finished = assertIs<EngineEvent.Finished>(out.events.last())
        assertEquals(false, finished.stopped)
        assertEquals(Move.fromUci("e2e4"), finished.analysis.bestMove)
        assertEquals(8, finished.analysis.depth)
        assertEquals(Evaluation.Centipawns(25), finished.analysis.evaluation)
        assertEquals("+0.3", finished.analysis.evaluation?.text)
        assertEquals("1. e4 c5 2. Nf3 Nc6 3. Nc3 a6 4. d4 cxd4 5. Nxd4", finished.analysis.best?.san)
        assertEquals(2712L, finished.analysis.nodes)
        assertEquals(State.IDLE, session.state)
    }

    @Test
    fun `MultiPV 3 with WDL keeps three lines, best first`() {
        val session = ready(EngineOptions(multiPv = 3, showWdl = true))
        val italian = Position.fromFen(EngineFixtures.ITALIAN)
        session.analyse(AnalysisRequest(italian, SearchLimit.Depth(3)))
        val out = feed(session, EngineFixtures.lines("multipv3_wdl.txt").filter { !it.startsWith("bestmove") })
        val last = updates(out).last().analysis
        assertEquals(listOf(1, 2, 3), last.lines.map { it.rank })
        assertEquals(listOf("3. Nc3 Nf6 4. d4 exd4", "3. Bb5 Nf6", "3. Be2 d5"), last.lines.map { it.san })
        assertEquals(listOf(35, 33, 28), last.lines.map { (it.evaluation as Evaluation.Centipawns).centipawns })
        assertEquals(Wdl(70, 925, 5), last.best?.wdl)
        assertEquals(3, last.depth)

        // During depth 2, line 1 is new and lines 2-3 still at depth 1.
        val mixed = updates(out)[3].analysis
        assertEquals(listOf(2, 1, 1), mixed.lines.map { it.depth })
    }

    @Test
    fun `a new request during a search stops it, and old info is never reported for the new position`() {
        val session = ready()
        session.analyse(AnalysisRequest(start))
        feed(session, "info depth 1 seldepth 2 multipv 1 score cp 30 nodes 20 nps 20000 time 1 pv d2d4")

        assertEquals(listOf("stop"), session.analyse(AnalysisRequest(afterE4)).commands)
        assertEquals(State.STOPPING, session.state)
        // Lines of the old search still in flight: none is reported.
        val inFlight = feed(session, "info depth 2 seldepth 3 multipv 1 score cp 29 nodes 148 pv e2e4")
        assertEquals(EngineOutput.NONE, inFlight)

        val atBestMove = session.onLine("bestmove e2e4 ponder e7e5")
        assertEquals(listOf(e4Fen, "go infinite"), atBestMove.commands)
        assertEquals(emptyList(), atBestMove.events) // the replaced search gets no Finished
        assertEquals(State.SEARCHING, session.state)

        val fresh = feed(session, EngineFixtures.lines("stopped_infinite.txt").filter { it.startsWith("info") })
        assertTrue(updates(fresh).all { it.analysis.position == afterE4 })
        assertEquals(Evaluation.Centipawns(23), updates(fresh).last().analysis.evaluation) // cp -23, Black to move
        assertEquals(ScoreBound.UPPER, updates(fresh).last().analysis.best?.bound)
    }

    @Test
    fun `two quick requests during a search send one stop and only the latest position`() {
        val session = ready()
        session.analyse(AnalysisRequest(start))
        val second = Position.fromFen(EngineFixtures.MATE_IN_2)
        assertEquals(listOf("stop"), session.analyse(AnalysisRequest(afterE4)).commands)
        assertEquals(EngineOutput.NONE, session.analyse(AnalysisRequest(second, SearchLimit.Depth(4))))
        val out = session.onLine("bestmove e2e4")
        assertEquals(listOf("position fen ${second.fen}", "go depth 4"), out.commands)

        val mate = feed(session, EngineFixtures.lines("mate_in_2.txt"))
        val finished = assertIs<EngineEvent.Finished>(mate.events.last())
        assertEquals(Evaluation.MateIn(2), finished.analysis.evaluation)
        assertEquals(Move.fromUci("e2e8"), finished.analysis.bestMove)
    }

    @Test
    fun `a new request when a depth search has just ended on its own`() {
        // The engine printed bestmove before it read our stop: the stop reaches an idle engine,
        // which ignores it, and the bestmove we got is the one for the old go.
        val session = ready()
        session.analyse(AnalysisRequest(start, SearchLimit.Depth(8)))
        assertEquals(listOf("stop"), session.analyse(AnalysisRequest(afterE4, SearchLimit.Depth(8))).commands)
        val out = feed(session, EngineFixtures.lines("startpos_depth8.txt"))
        assertEquals(listOf(e4Fen, "go depth 8"), out.commands)
        assertEquals(emptyList(), out.events)
    }

    @Test
    fun `stop with nothing running does nothing`() {
        val session = ready()
        assertEquals(EngineOutput.NONE, session.stop())
        assertEquals(State.IDLE, session.state)
        assertEquals(EngineOutput.NONE, EngineSession().stop())
    }

    @Test
    fun `stop ends an infinite search with Finished stopped, and a second stop does nothing`() {
        val session = ready()
        session.analyse(AnalysisRequest(afterE4))
        val lines = EngineFixtures.lines("stopped_infinite.txt")
        feed(session, lines.filter { it.startsWith("info") })
        assertEquals(listOf("stop"), session.stop().commands)
        assertEquals(EngineOutput.NONE, session.stop())
        val out = session.onLine(lines.last())
        val finished = assertIs<EngineEvent.Finished>(out.events.single())
        assertTrue(finished.stopped)
        assertEquals(Move.fromUci("e7e5"), finished.analysis.bestMove)
        assertEquals(20, finished.analysis.depth)
        assertEquals(State.IDLE, session.state)
    }

    @Test
    fun `stop drops a request that was waiting for the old search to end`() {
        val session = ready()
        session.analyse(AnalysisRequest(start))
        session.analyse(AnalysisRequest(afterE4))
        assertEquals(EngineOutput.NONE, session.stop())
        val out = session.onLine("bestmove e2e4")
        assertEquals(emptyList(), out.commands)
        assertTrue(assertIs<EngineEvent.Finished>(out.events.single()).stopped)
        assertEquals(start, (out.events.single() as EngineEvent.Finished).analysis.position)
    }

    @Test
    fun `a request when idle starts at once`() {
        val session = ready()
        assertEquals(listOf(startFen, "go movetime 200"), session.analyse(AnalysisRequest(start, SearchLimit.MoveTime(200))).commands)
    }

    @Test
    fun `checkmate on the board - depth 0 mate 0 then bestmove none`() {
        val session = ready()
        val mated = Position.fromFen(EngineFixtures.CHECKMATE)
        session.analyse(AnalysisRequest(mated, SearchLimit.Depth(6)))
        val out = feed(session, EngineFixtures.lines("checkmate.txt"))
        val finished = assertIs<EngineEvent.Finished>(out.events.last())
        assertEquals(Evaluation.Checkmate(Color.BLACK), finished.analysis.evaluation)
        assertNull(finished.analysis.bestMove)
        assertEquals(0, finished.analysis.depth)
        assertEquals(emptyList(), finished.analysis.best?.moves)
    }

    @Test
    fun `stalemate on the board - depth 0 cp 0 then bestmove none`() {
        val session = ready()
        session.analyse(AnalysisRequest(Position.fromFen(EngineFixtures.STALEMATE), SearchLimit.Depth(6)))
        val finished = assertIs<EngineEvent.Finished>(feed(session, EngineFixtures.lines("stalemate.txt")).events.last())
        assertEquals(Evaluation.Stalemate, finished.analysis.evaluation)
        assertEquals("½-½", finished.analysis.evaluation?.text)
        assertEquals(0.5, finished.analysis.evaluation?.bar)
    }

    @Test
    fun `a bestmove that is not legal in the position is dropped`() {
        val session = ready()
        session.analyse(AnalysisRequest(start, SearchLimit.Depth(1)))
        val finished = assertIs<EngineEvent.Finished>(session.onLine("bestmove e2e5").events.single())
        assertNull(finished.analysis.bestMove)
        assertEquals(emptyList(), finished.analysis.lines)
    }

    @Test
    fun `info lines without a score and junk lines during a search report nothing`() {
        val session = ready()
        session.analyse(AnalysisRequest(start))
        val out = feed(session, "info depth 12 currmove e2e4 currmovenumber 1", "info string hello", "garbage", "")
        assertEquals(EngineOutput.NONE, out)
    }

    @Test
    fun `changing options when idle sends only what changed`() {
        val session = ready()
        assertEquals(listOf("setoption name MultiPV value 3"), session.setOptions(EngineOptions(multiPv = 3)).commands)
        assertEquals(EngineOutput.NONE, session.setOptions(EngineOptions(multiPv = 3)))
    }

    @Test
    fun `changing options during a search restarts it with them`() {
        val session = ready()
        session.analyse(AnalysisRequest(afterE4))
        assertEquals(listOf("stop"), session.setOptions(EngineOptions(multiPv = 2)).commands)
        val out = session.onLine("bestmove e7e5")
        assertEquals(listOf("setoption name MultiPV value 2", e4Fen, "go infinite"), out.commands)
        assertEquals(emptyList(), out.events)
        // The same options again change nothing.
        assertEquals(EngineOutput.NONE, session.setOptions(EngineOptions(multiPv = 2)))
    }

    @Test
    fun `options changed while stopping are sent before the next go, or when idle`() {
        val session = ready()
        session.analyse(AnalysisRequest(start))
        session.stop()
        assertEquals(EngineOutput.NONE, session.setOptions(EngineOptions(hashMb = 32)))
        assertEquals(listOf("setoption name Hash value 32"), session.onLine("bestmove e2e4").commands)
    }

    @Test
    fun `options changed before uciok are used in the handshake`() {
        val session = EngineSession()
        session.start()
        assertEquals(EngineOutput.NONE, session.setOptions(EngineOptions(multiPv = 4)))
        val out = feed(session, EngineFixtures.lines("handshake.txt"))
        assertTrue("setoption name MultiPV value 4" in out.commands)
    }

    @Test
    fun `engine death mid-search is reported with the interrupted request, and a restart works`() {
        val session = ready()
        val request = AnalysisRequest(afterE4)
        session.analyse(request)
        feed(session, "info depth 1 seldepth 2 multipv 1 score cp -30 nodes 20 pv e7e5")
        val out = session.onEndOfStream()
        assertEquals(listOf<EngineEvent>(EngineEvent.Exited(expected = false, interrupted = request)), out.events)
        assertEquals(State.EXITED, session.state)

        // Lines after the end, and a second end, change nothing.
        assertEquals(EngineOutput.NONE, session.onLine("bestmove e7e5"))
        assertEquals(EngineOutput.NONE, session.onEndOfStream())

        // A request while dead waits for the restart.
        session.analyse(request)
        assertEquals(listOf("uci"), session.start().commands)
        val restarted = feed(session, EngineFixtures.lines("handshake.txt"))
        assertEquals(listOf(e4Fen, "go infinite"), restarted.commands.takeLast(2))
        assertEquals(EngineEvent.Ready("Stockfish 19"), restarted.events.single())
    }

    @Test
    fun `death while stopping reports the request that was waiting`() {
        val session = ready()
        session.analyse(AnalysisRequest(start))
        val waiting = AnalysisRequest(afterE4)
        session.analyse(waiting)
        assertEquals(EngineEvent.Exited(false, waiting), session.onEndOfStream().events.single())
    }

    @Test
    fun `death during the handshake or when idle`() {
        val starting = EngineSession()
        starting.start()
        assertEquals(EngineEvent.Exited(false, null), starting.onEndOfStream().events.single())

        val idle = ready()
        assertEquals(EngineEvent.Exited(false, null), idle.onEndOfStream().events.single())
    }

    @Test
    fun `shut down sends quit, ignores the rest and expects the end`() {
        val session = ready()
        session.analyse(AnalysisRequest(start))
        assertEquals(listOf("quit"), session.shutDown().commands)
        assertEquals(State.SHUTTING_DOWN, session.state)
        assertEquals(EngineOutput.NONE, session.shutDown())
        assertEquals(EngineOutput.NONE, session.analyse(AnalysisRequest(afterE4)))
        assertEquals(EngineOutput.NONE, session.onLine("bestmove e2e4"))
        assertEquals(EngineEvent.Exited(expected = true, interrupted = null), session.onEndOfStream().events.single())
    }

    @Test
    fun `start twice is a mistake`() {
        val session = ready()
        assertFailsWith<IllegalStateException> { session.start() }
    }

    @Test
    fun `info and bestmove when no search was asked for are ignored`() {
        val session = ready()
        assertEquals(EngineOutput.NONE, session.onLine("info depth 1 score cp 3 pv e2e4"))
        assertEquals(EngineOutput.NONE, session.onLine("bestmove e2e4"))
        assertEquals(EngineOutput.NONE, session.onLine("readyok"))
        assertEquals(State.IDLE, session.state)
    }

    @Test
    fun `every go gets exactly one bestmove over a run of mixed requests`() {
        val session = ready()
        var gos = 0
        var bestMoves = 0
        fun count(out: EngineOutput) { gos += out.commands.count { it.startsWith("go ") } }
        val positions = listOf(start, afterE4, Position.fromFen(EngineFixtures.ITALIAN))
        // Simulates an engine that answers every go (and the stop that follows) with one bestmove.
        repeat(30) { i ->
            count(session.analyse(AnalysisRequest(positions[i % 3])))
            if (i % 2 == 0) count(session.analyse(AnalysisRequest(positions[(i + 1) % 3])))
            if (i % 5 == 0) count(session.stop())
            while (gos > bestMoves) {
                bestMoves++
                count(session.onLine("bestmove ${positions[0].legalMoves.first().uci}"))
            }
        }
        assertEquals(gos, bestMoves)
        assertTrue(gos > 0)
    }
}
