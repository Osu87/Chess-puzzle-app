package io.github.osu87.chesspuzzles.core.puzzle

import io.github.osu87.chesspuzzles.core.model.Puzzle
import java.io.BufferedReader
import java.io.File

/** A puzzle for a test, with everything that does not matter to the chess filled in. */
internal fun puzzle(fen: String, moves: String, id: String = "test", themes: String = ""): Puzzle =
    Puzzle(
        id = id,
        fen = fen,
        moves = moves.split(' ').filter { it.isNotEmpty() },
        rating = 1500,
        ratingDeviation = 80,
        popularity = 90,
        plays = 1000,
        themes = themes.split(' ').filter { it.isNotEmpty() },
        openingTags = emptyList(),
        gameUrl = "https://lichess.org/$id",
    )

/** Puzzles used by name in the tests. All but the last two are from the Lichess database. */
internal object TestPuzzles {

    /** Lichess 00HXr. One move: White mates with Qa8. */
    val ONE_MOVE = puzzle(
        fen = "2k4r/Q1p2pp1/5n2/3rNq2/4p2p/6Pb/PPP1BP1P/R3R1K1 b - - 1 22",
        moves = "h4g3 a7a8",
        id = "00HXr",
        themes = "mate mateIn1 middlegame oneMove",
    )

    /** Lichess 01O3y. White mates in two: Rh5+ gxh5, Qg7#. */
    val MATE_IN_TWO = puzzle(
        fen = "8/1Q5p/3q1ppk/2p1p3/4P1P1/1PP2PK1/r2r4/7R b - - 13 44",
        moves = "h6g5 h1h5 g6h5 b7g7",
        id = "01O3y",
        themes = "endgame mate mateIn2 sacrifice short",
    )

    /** Lichess 00wWX. Three moves for White, not ending in mate: Rxd8+ Kxd8, Rb8+ Kd7, Rxf8. */
    val THREE_MOVES = puzzle(
        fen = "r3kr2/pR2n2p/2p1p1p1/2q1P3/2P4Q/8/P4PPP/3R2K1 b q - 1 22",
        moves = "a8d8 d1d8 e8d8 b7b8 d8d7 b8f8",
        id = "00wWX",
        themes = "middlegame",
    )

    /** Lichess 04U7q. White's last move promotes to a queen: d8=Q+. A rook there is not mate. */
    val PROMOTION = puzzle(
        fen = "7k/6p1/3P3p/8/1p6/4KB2/rP4PP/8 b - - 0 34",
        moves = "a2a7 f3c6 a7a6 d6d7 a6c6 d7d8q",
        id = "04U7q",
        themes = "advancedPawn crushing endgame long promotion quietMove",
    )

    /** Lichess 6lWS9. White's first move promotes to a knight with check: e8=N+. */
    val UNDER_PROMOTION = puzzle(
        fen = "7r/pp2P1k1/3p2q1/4p2Q/2B1PrP1/8/PPP4K/6R1 b - - 0 34",
        moves = "f4g4 e7e8n g6e8 g1g4 g7f6 g4g6 f6e7 g6e6 e7d7 c4b5 d7e6 b5e8 h8h5 e8h5",
        id = "6lWS9",
        themes = "advancedPawn crushing deflection endgame exposedKing promotion skewer underPromotion veryLong",
    )

    /** Lichess 0zOSD. White's last move takes en passant: after ...f5, exf6. */
    val EN_PASSANT = puzzle(
        fen = "6k1/2q2pp1/2b1p3/1p2P3/2p1PBQP/6P1/5PBK/r7 b - - 1 29",
        moves = "c7b7 f4h6 f7f5 e5f6",
        id = "0zOSD",
        themes = "advantage enPassant endgame master pin short",
    )

    /** Lichess wXapV. White's first move castles queenside with check. */
    val CASTLING = puzzle(
        fen = "rnbkr3/ppp2ppp/8/4P3/1b2nB2/2N5/PPP1N1PP/R3KB1R b KQ - 2 9",
        moves = "c8g4 e1c1 d8c8 c3e4",
        id = "wXapV",
        themes = "advantage castling discoveredAttack opening short",
    )

    /** Lichess iYZlc. The longest puzzle in the starter set: 34 moves, Black to solve. */
    val LONG = puzzle(
        fen = "8/8/1p2r1p1/1P6/P2R3p/1k1P3P/4K1P1/8 w - - 1 49",
        moves = "d4e4 e6e4 d3e4 b3a4 e2e3 a4b5 e3f4 b5c6 f4g5 c6d7 g5g6 d7e6 g6g5 e6e5 g5g4 e5e4 g2g3 " +
            "b6b5 g3h4 b5b4 h4h5 e4e5 g4g5 e5e6 h5h6 e6f7 h6h7 f7g7 h7h8q g7h8 g5f4 b4b3 f4e4 b3b2",
        id = "iYZlc",
        themes = "advancedPawn crushing endgame master quietMove rookEndgame veryLong",
    )

    /**
     * Made up. After Black's only move, Ka8, White has two mates: Rh8# (stored) and Qc8#. Qa4+ is a
     * check but no mate, because the king goes back to b8.
     */
    val TWO_MATES = puzzle(
        fen = "1k6/8/1K6/8/8/8/2Q5/7R b - - 0 1",
        moves = "b8a8 h1h8",
        id = "twoMates",
        themes = "mate mateIn1 oneMove",
    )

    /**
     * Made up, from the same position: the stored line takes two moves (Rh2, Kb8, Rh8#) although
     * Rh8 and Qc8 mate at once.
     */
    val SLOW_MATE = puzzle(
        fen = "1k6/8/1K6/8/8/8/2Q5/7R b - - 0 1",
        moves = "b8a8 h1h2 a8b8 h2h8",
        id = "slowMate",
        themes = "mate mateIn2 short",
    )
}

/**
 * Reads puzzles from the tab-separated files written by `puzzles/export_puzzles.py`: a header line,
 * then the columns of the starter database's `puzzles` table.
 */
internal object PuzzleTsv {

    private const val COLUMNS = "puzzle_id\tfen\tmoves\trating\trating_deviation\tpopularity\tnb_plays\tthemes\topening_tags\tgame_url"

    /** The puzzles of a file on the test classpath, such as `/puzzles/fixture.tsv`. */
    fun readResource(path: String): List<Puzzle> {
        val stream = checkNotNull(PuzzleTsv::class.java.getResourceAsStream(path)) { "No test resource $path" }
        return stream.bufferedReader(Charsets.UTF_8).use { reader ->
            val puzzles = ArrayList<Puzzle>()
            forEach(reader) { puzzles += it }
            puzzles
        }
    }

    /** Hands each puzzle of [file] to [action] without keeping the file in memory. */
    fun forEach(file: File, action: (Puzzle) -> Unit) {
        file.bufferedReader(Charsets.UTF_8).use { forEach(it, action) }
    }

    private fun forEach(reader: BufferedReader, action: (Puzzle) -> Unit) {
        check(reader.readLine() == COLUMNS) { "Unexpected header line" }
        reader.lineSequence().filter { it.isNotEmpty() }.forEach { action(parse(it)) }
    }

    private fun parse(line: String): Puzzle {
        val fields = line.split('\t')
        check(fields.size == 10) { "Expected 10 columns: $line" }
        return Puzzle(
            id = fields[0],
            fen = fields[1],
            moves = fields[2].split(' '),
            rating = fields[3].toInt(),
            ratingDeviation = fields[4].toInt(),
            popularity = fields[5].toInt(),
            plays = fields[6].toInt(),
            themes = fields[7].split(' ').filter { it.isNotEmpty() },
            openingTags = fields[8].split(' ').filter { it.isNotEmpty() },
            gameUrl = "https://lichess.org/" + fields[9],
        )
    }
}
