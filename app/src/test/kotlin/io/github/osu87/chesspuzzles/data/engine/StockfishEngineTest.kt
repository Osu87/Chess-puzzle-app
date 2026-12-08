package io.github.osu87.chesspuzzles.data.engine

import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.engine.EngineOptions
import io.github.osu87.chesspuzzles.core.engine.Evaluation
import io.github.osu87.chesspuzzles.core.engine.SearchLimit
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** [StockfishEngine] against [FakeEngineProcess], with real threads. */
class StockfishEngineTest {

    private val start = Position.START
    private val afterE4 = Position.fromFen("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1")

    /** Hands out [processes] one per start, then fakes that cannot start. */
    private class Factory(vararg processes: FakeEngineProcess) : EngineProcessFactory {
        val queue = ArrayDeque(processes.toList())
        val started = CopyOnWriteArrayList<FakeEngineProcess>()
        override fun start(): EngineProcess {
            val next = synchronized(queue) { queue.removeFirstOrNull() } ?: throw IOException("No such file")
            started += next
            return next
        }
    }

    private fun engine(factory: EngineProcessFactory, options: EngineOptions = StockfishEngine.DEFAULT_OPTIONS) =
        StockfishEngine(factory, options, quitTimeoutMillis = 200)

    private fun StockfishEngine.await(what: String, predicate: (EngineState) -> Boolean): EngineState = runBlocking {
        try {
            withTimeout(5_000) { state.first(predicate) }
        } catch (e: Exception) {
            throw AssertionError("Waited for $what; the state is ${state.value}", e)
        }
    }

    private fun StockfishEngine.awaitResultFor(position: Position): EngineState.Running =
        await("a finished analysis of ${position.fen}") {
            it is EngineState.Running && !it.searching && it.analysis?.position?.fen == position.fen
        } as EngineState.Running

    private fun awaitTrue(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!condition()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Waited for $what")
            Thread.sleep(5)
        }
    }

    @Test
    fun startsDoesTheHandshakeWithTheDefaultOptionsAndBecomesReady() {
        val process = FakeEngineProcess()
        val engine = engine(Factory(process))
        assertEquals(EngineState.Off, engine.state.value)

        engine.start()
        engine.await("ready") { it is EngineState.Running }

        assertEquals("uci", process.written.first())
        assertTrue("setoption name Threads value 2" in process.written, process.written.toString())
        assertTrue("setoption name Hash value 64" in process.written, process.written.toString())
        assertTrue("isready" in process.written)
        engine.close()
    }

    @Test
    fun optionsAreKeptToFourThreadsAnd128MbOfHash() {
        val process = FakeEngineProcess()
        val engine = engine(Factory(process), EngineOptions(threads = 16, hashMb = 1024))
        engine.start()
        engine.await("ready") { it is EngineState.Running }
        assertTrue("setoption name Threads value 4" in process.written, process.written.toString())
        assertTrue("setoption name Hash value 128" in process.written, process.written.toString())
        engine.close()
    }

    @Test
    fun analysesWithABoundedSearchAndReportsTheResult() {
        val process = FakeEngineProcess()
        val engine = engine(Factory(process))
        engine.analyse(start, newGame = true)
        engine.start()

        val result = engine.awaitResultFor(start)
        val analysis = checkNotNull(result.analysis)
        assertEquals(Evaluation.Centipawns(20), analysis.evaluation)
        assertEquals(1, analysis.depth)
        assertTrue("ucinewgame" in process.written)
        assertTrue("position fen ${start.fen}" in process.written)
        assertTrue("go depth 22" in process.written, process.written.toString())
        assertFalse(process.written.any { it == "go infinite" })
        engine.close()
    }

    @Test
    fun aNewPositionStopsTheSearchAndWaitsForItsBestmoveFirst() {
        val process = FakeEngineProcess(finishSearches = false)
        val engine = StockfishEngine(Factory(process), limit = SearchLimit.Depth(30), quitTimeoutMillis = 200)
        engine.start()
        engine.analyse(start)
        engine.await("searching the start") { it is EngineState.Running && it.analysis?.position?.fen == start.fen }

        engine.analyse(afterE4)
        engine.await("searching after e4") { it is EngineState.Running && it.analysis?.position?.fen == afterE4.fen }

        val lines = process.written.toList()
        val stop = lines.indexOf("stop")
        val second = lines.indexOf("position fen ${afterE4.fen}")
        assertTrue(stop in 0 until second, lines.toString())
        assertEquals(2, lines.count { it.startsWith("go ") }, lines.toString())
        engine.close()
    }

    @Test
    fun stopEndsTheSearchAndKeepsTheLastResult() {
        val process = FakeEngineProcess(finishSearches = false)
        val engine = engine(Factory(process))
        engine.start()
        engine.analyse(start)
        engine.await("searching") { it is EngineState.Running && it.analysis != null }
        engine.stop()
        val state = engine.await("stopped") { it is EngineState.Running && !it.searching } as EngineState.Running
        assertEquals(start.fen, state.analysis?.position?.fen)
        engine.close()
    }

    @Test
    fun aPositionWithNoLegalMoveIsNeverSent() {
        val process = FakeEngineProcess()
        val engine = engine(Factory(process))
        engine.start()
        engine.await("ready") { it is EngineState.Running }
        val mated = Position.fromFen("R5k1/5ppp/8/8/8/8/8/6K1 b - - 1 1")
        engine.analyse(mated)
        assertEquals(EngineState.Running(null, searching = false), engine.state.value)
        assertFalse(process.written.any { it.startsWith("position") || it.startsWith("go") })
        engine.close()
    }

    @Test
    fun anEngineThatDiesIsReportedAndARetryStartsANewOneOnTheSamePosition() {
        val first = FakeEngineProcess(finishSearches = false)
        val second = FakeEngineProcess()
        val factory = Factory(first, second)
        val engine = engine(factory)
        engine.start()
        engine.analyse(afterE4)
        engine.await("searching") { it is EngineState.Running && it.analysis != null }

        first.exit()
        engine.await("failed") { it == EngineState.Failed(EngineState.FailReason.STOPPED_UNEXPECTEDLY) }

        engine.start()
        engine.awaitResultFor(afterE4)
        assertEquals(2, factory.started.size)
        assertTrue("position fen ${afterE4.fen}" in second.written)
        engine.close()
    }

    @Test
    fun anEngineThatCannotStartIsReportedAndCanBeRetried() {
        var working: FakeEngineProcess? = null
        val factory = EngineProcessFactory { working ?: throw IOException("Permission denied") }
        val engine = engine(factory)
        engine.analyse(start)
        engine.start()
        engine.await("failed") { it == EngineState.Failed(EngineState.FailReason.CANNOT_START) }

        working = FakeEngineProcess()
        engine.start()
        engine.awaitResultFor(start)
        engine.close()
    }

    @Test
    fun closeSendsQuitAndTheProcessEnds() {
        val process = FakeEngineProcess(finishSearches = false)
        val engine = engine(Factory(process))
        engine.start()
        engine.analyse(start)
        engine.await("searching") { it is EngineState.Running && it.analysis != null }

        engine.close()
        assertEquals(EngineState.Off, engine.state.value)
        awaitTrue("the process to end") { !process.isAlive }
        assertEquals("quit", process.written.last())
        assertFalse(process.destroyed)
    }

    @Test
    fun anEngineThatIgnoresQuitIsKilled() {
        val process = FakeEngineProcess(obeysQuit = false)
        val engine = engine(Factory(process))
        engine.start()
        engine.await("ready") { it is EngineState.Running }

        engine.close()
        awaitTrue("the process to be killed") { process.destroyed && !process.isAlive }
    }

    @Test
    fun closingWhileStartingKillsTheNewProcessAndStartCanRunAnother() {
        val first = FakeEngineProcess()
        val second = FakeEngineProcess()
        val gate = java.util.concurrent.CountDownLatch(1)
        val factory = Factory(first, second)
        val slow = EngineProcessFactory { gate.await(); factory.start() }
        val engine = engine(slow)
        engine.start()
        assertEquals(EngineState.Starting, engine.state.value)
        engine.close()
        gate.countDown()
        awaitTrue("the late process to be killed") { first.destroyed }
        assertEquals(EngineState.Off, engine.state.value)

        engine.analyse(start)
        engine.start()
        engine.awaitResultFor(start)
        engine.close()
        awaitTrue("the second process to end") { !second.isAlive }
    }
}
