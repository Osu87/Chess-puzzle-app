package io.github.osu87.chesspuzzles.core.engine

/**
 * Real Stockfish 19 output saved under `engine/` in the test resources. The first line of each file
 * (starting with `#`) says what was sent; it is not engine output and is dropped here.
 */
internal object EngineFixtures {
    fun lines(name: String): List<String> {
        val path = "/engine/$name"
        val stream = checkNotNull(EngineFixtures::class.java.getResourceAsStream(path)) { "No test resource $path" }
        return stream.bufferedReader().use { reader -> reader.readLines().filter { !it.startsWith("# ") } }
    }

    const val MATE_IN_2 = "r5k1/5ppp/8/8/8/8/4RPPP/4R1K1 w - - 0 1"
    const val BEING_MATED = "r3R1k1/5ppp/8/8/8/8/4RPPP/6K1 b - - 1 1"
    const val CHECKMATE = "6k1/5ppp/8/8/8/8/6PP/1r5K w - - 0 1"
    const val STALEMATE = "k7/8/8/8/8/1q6/8/K7 w - - 0 1"
    const val ITALIAN = "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3"
}
