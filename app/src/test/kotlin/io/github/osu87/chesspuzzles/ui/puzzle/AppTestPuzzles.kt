package io.github.osu87.chesspuzzles.ui.puzzle

import io.github.osu87.chesspuzzles.core.model.Puzzle

/** Puzzles for the app's tests, copied from :core's TestPuzzles. */
internal object AppTestPuzzles {

    private fun puzzle(id: String, fen: String, moves: String, rating: Int = 1500) = Puzzle(
        id = id,
        fen = fen,
        moves = moves.split(' '),
        rating = rating,
        ratingDeviation = 80,
        popularity = 90,
        plays = 1000,
        themes = emptyList(),
        openingTags = emptyList(),
        gameUrl = "https://lichess.org/$id",
    )

    /** Lichess 01O3y. Black plays Kg5; White mates in two: Rh5+ gxh5, Qg7#. */
    val MATE_IN_TWO = puzzle("01O3y", "8/1Q5p/3q1ppk/2p1p3/4P1P1/1PP2PK1/r2r4/7R b - - 13 44", "h6g5 h1h5 g6h5 b7g7", 1523)

    /** Made up. After Black's Ka8, White has two mates: Rh8# (stored) and Qc8#. */
    val TWO_MATES = puzzle("twoMates", "1k6/8/1K6/8/8/8/2Q5/7R b - - 0 1", "b8a8 h1h8")

    /** Lichess 04U7q. White's last move promotes to a queen: d8=Q+. A rook there is not mate. */
    val PROMOTION = puzzle("04U7q", "7k/6p1/3P3p/8/1p6/4KB2/rP4PP/8 b - - 0 34", "a2a7 f3c6 a7a6 d6d7 a6c6 d7d8q")

    /** Lichess 2A636. White plays dxe6; Black solves with Qxf2+ in one move. */
    val BLACK_SOLVES = puzzle("2A636", "rnb1k2r/pp3pp1/2p1p3/3P4/2PP2n1/2N2Nq1/PP4B1/R1BQR1K1 w kq - 1 13", "d5e6 g3f2", 1400)
}
