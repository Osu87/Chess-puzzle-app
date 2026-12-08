package io.github.osu87.chesspuzzles.data.engine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.engine.Evaluation
import io.github.osu87.chesspuzzles.core.engine.SearchLimit
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The real Stockfish packaged in the app (x86_64 on the emulator), run through [StockfishEngine].
 * On the emulator: `gradlew connectedDebugAndroidTest`.
 */
@RunWith(AndroidJUnit4::class)
class StockfishOnDeviceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val real = StockfishProcessFactory.inNativeLibraryDir(context.applicationInfo.nativeLibraryDir)

    /** Every process the engine started, to check that each has ended. */
    private val processes = CopyOnWriteArrayList<EngineProcess>()
    private val factory = EngineProcessFactory { real.start().also { processes += it } }

    // A shallow depth keeps the test quick; the app searches deeper.
    private val engine = StockfishEngine(factory, limit = SearchLimit.Depth(14))

    @After
    fun tearDown() {
        engine.close()
        awaitTrue("every Stockfish process to end") { processes.none { it.isAlive } }
    }

    private fun await(what: String, predicate: (EngineState) -> Boolean): EngineState = runBlocking {
        try {
            withTimeout(30_000) { engine.state.first(predicate) }
        } catch (e: Exception) {
            throw AssertionError("Waited for $what; the state is ${engine.state.value}", e)
        }
    }

    private fun finishedAnalysisOf(position: Position) = (
        await("the analysis of ${position.fen}") {
            it is EngineState.Running && !it.searching && it.analysis?.position?.fen == position.fen
        } as EngineState.Running
        ).analysis!!

    private fun awaitTrue(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!condition()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Waited for $what")
            Thread.sleep(20)
        }
    }

    @Test
    fun findsAMateInOne() {
        val position = Position.fromFen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1")
        engine.start()
        engine.analyse(position, newGame = true)
        val analysis = finishedAnalysisOf(position)
        assertEquals(Evaluation.MateIn(1), analysis.evaluation)
        assertEquals(Move.fromUci("a1a8"), analysis.bestMove)
        assertEquals("1. Ra8#", analysis.best!!.san)
    }

    @Test
    fun theStartingPositionIsAboutEqual() {
        engine.start()
        engine.analyse(Position.START, newGame = true)
        val analysis = finishedAnalysisOf(Position.START)
        val evaluation = analysis.evaluation
        assertTrue(evaluation is Evaluation.Centipawns && abs(evaluation.centipawns) < 100, "$evaluation")
        assertEquals(14, analysis.depth)
    }

    @Test
    fun followsTheBoardFromOnePositionToTheNext() {
        val black = Position.fromFen("r5k1/5ppp/8/8/8/8/5PPP/6K1 b - - 0 1")
        engine.start()
        engine.analyse(Position.START, newGame = true)
        await("searching") { it is EngineState.Running && it.analysis != null }
        engine.analyse(black, newGame = true)
        val analysis = finishedAnalysisOf(black)
        // Black mates with Ra1#: from White's point of view, mate in 1 for Black.
        assertEquals(Evaluation.MateIn(-1), analysis.evaluation)
        assertEquals("1... Ra1#", analysis.best!!.san)
    }

    @Test
    fun closeEndsTheProcess() {
        engine.start()
        engine.analyse(Position.START)
        await("searching") { it is EngineState.Running && it.analysis != null }
        engine.close()
        assertEquals(EngineState.Off, engine.state.value)
        awaitTrue("the process to end") { processes.single().let { !it.isAlive } }
    }

    @Test
    fun aKilledEngineIsReportedAndRestartsOnTheSamePosition() {
        val position = Position.fromFen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1")
        engine.start()
        await("ready") { it is EngineState.Running }
        processes.single().destroy()
        await("failed") { it == EngineState.Failed(EngineState.FailReason.STOPPED_UNEXPECTEDLY) }

        engine.analyse(position)
        engine.start()
        assertEquals(Evaluation.MateIn(1), finishedAnalysisOf(position).evaluation)
        assertEquals(2, processes.size)
    }
}
