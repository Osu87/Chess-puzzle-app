package io.github.osu87.chesspuzzles.data.engine

import io.github.osu87.chesspuzzles.core.chess.Position
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * A pretend UCI engine for the JVM tests: it answers `uci`, `isready`, `go`, `stop` and `quit` the
 * way Stockfish does, with one `info` line (the first legal move, `score cp 20`) per search.
 *
 * @param finishSearches Whether `go` ends by itself with a `bestmove` (as a bounded search does).
 *   When false the search runs until `stop`.
 * @param obeysQuit Whether `quit` ends the process; when false only [destroy] does.
 */
class FakeEngineProcess(
    private val finishSearches: Boolean = true,
    private val obeysQuit: Boolean = true,
) : EngineProcess {

    /** Every line written to the engine, in order. */
    val written = CopyOnWriteArrayList<String>()

    @Volatile
    var destroyed = false
        private set

    private val output = LinkedBlockingQueue<String>()
    private val exited = CountDownLatch(1)
    private var position: Position? = null
    private var searching = false

    override fun readLine(): String? {
        val line = output.take()
        return if (line == END) {
            output.put(END)
            null
        } else {
            line
        }
    }

    @Synchronized
    override fun writeLine(line: String) {
        if (!isAlive) throw IOException("Broken pipe")
        written += line
        val tokens = line.split(' ')
        when (tokens[0]) {
            "uci" -> {
                print("id name FakeFish 1")
                print("option name Threads type spin default 1 min 1 max 1024")
                print("option name Hash type spin default 16 min 1 max 33554432")
                print("option name MultiPV type spin default 1 min 1 max 256")
                print("uciok")
            }
            "isready" -> print("readyok")
            "position" -> position = Position.fromFen(line.removePrefix("position fen ").substringBefore(" moves"))
            "go" -> {
                searching = true
                val move = checkNotNull(position).legalMoves.first()
                print("info depth 1 seldepth 1 multipv 1 score cp 20 nodes 10 nps 100 time 1 pv ${move.uci}")
                if (finishSearches) finish()
            }
            "stop" -> if (searching) finish()
            "quit" -> if (obeysQuit) exit()
        }
    }

    private fun finish() {
        searching = false
        print("bestmove ${checkNotNull(position).legalMoves.first().uci}")
    }

    private fun print(line: String) = output.put(line)

    /** The process ends, as if it had crashed. */
    fun exit() {
        if (exited.count == 0L) return
        output.put(END)
        exited.countDown()
    }

    override fun closeInput() {}

    override fun waitFor(millis: Long): Boolean = exited.await(millis, TimeUnit.MILLISECONDS)

    override fun destroy() {
        destroyed = true
        exit()
    }

    override val isAlive: Boolean get() = exited.count > 0

    private companion object {
        const val END = "\u0000end"
    }
}
