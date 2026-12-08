package io.github.osu87.chesspuzzles.data.engine

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.TimeUnit

/**
 * A running engine program, seen as lines of text in and out. [StockfishEngine] talks to it; the
 * JVM tests give it a fake one.
 */
interface EngineProcess {

    /** The next line the engine printed, without the line break; null once its output has ended. Blocks. */
    @Throws(IOException::class)
    fun readLine(): String?

    /** Writes [line] and a line break to the engine's input, and flushes. */
    @Throws(IOException::class)
    fun writeLine(line: String)

    /** Closes the engine's input; an engine that is still reading then sees the end of it. */
    fun closeInput()

    /** Waits up to [millis] for the process to exit; true when it has. */
    fun waitFor(millis: Long): Boolean

    /** Kills the process at once, if it is still running. */
    fun destroy()

    val isAlive: Boolean
}

/** Starts a new engine process. */
fun interface EngineProcessFactory {
    /** @throws IOException (or another exception) when the program cannot be started. */
    @Throws(IOException::class)
    fun start(): EngineProcess
}

/**
 * Starts the Stockfish build that ships in the app. It is packaged as `libstockfish.so` (see
 * `build_stockfish.py`) so that Android extracts it to the app's `nativeLibraryDir`, the one app
 * folder a program may be run from; `useLegacyPackaging` in `app/build.gradle.kts` makes Android
 * extract it.
 */
class StockfishProcessFactory(private val binary: File) : EngineProcessFactory {

    override fun start(): EngineProcess {
        // stderr goes into stdout: unread, a full stderr pipe would stall the engine.
        val process = ProcessBuilder(binary.absolutePath).redirectErrorStream(true).start()
        return JavaEngineProcess(process)
    }

    companion object {
        /** The file name Stockfish is packaged under, in every ABI's folder. */
        const val FILE_NAME = "libstockfish.so"

        /** The packaged Stockfish in [nativeLibraryDir] (`ApplicationInfo.nativeLibraryDir`). */
        fun inNativeLibraryDir(nativeLibraryDir: String): StockfishProcessFactory =
            StockfishProcessFactory(File(nativeLibraryDir, FILE_NAME))
    }
}

/** An [EngineProcess] over a [Process]. UCI is plain ASCII. */
internal class JavaEngineProcess(private val process: Process) : EngineProcess {

    private val reader = BufferedReader(InputStreamReader(process.inputStream, Charsets.US_ASCII))
    private val writer = BufferedWriter(OutputStreamWriter(process.outputStream, Charsets.US_ASCII))

    override fun readLine(): String? = reader.readLine()

    override fun writeLine(line: String) {
        writer.write(line)
        writer.write("\n")
        writer.flush()
    }

    override fun closeInput() {
        try {
            writer.close()
        } catch (_: IOException) {
            // Already gone.
        }
    }

    override fun waitFor(millis: Long): Boolean = process.waitFor(millis, TimeUnit.MILLISECONDS)

    override fun destroy() {
        process.destroyForcibly()
    }

    override val isAlive: Boolean get() = process.isAlive
}
