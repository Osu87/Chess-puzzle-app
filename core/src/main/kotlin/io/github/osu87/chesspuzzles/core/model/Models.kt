package io.github.osu87.chesspuzzles.core.model

/**
 * A puzzle as stored in the puzzle database (see CLAUDE.md, "Puzzle data").
 *
 * @property id Lichess puzzle id.
 * @property fen The position **before** the opponent's first move.
 * @property moves UCI moves. `moves[0]` is the opponent's and leads to the position the solver
 *   sees; after that the solver and the opponent alternate, and the solver makes the last move.
 * @property openingTags Empty, or the opening family followed by one variation.
 * @property gameUrl Full URL of the source game.
 */
data class Puzzle(
    val id: String,
    val fen: String,
    val moves: List<String>,
    val rating: Int,
    val ratingDeviation: Int,
    val popularity: Int,
    val plays: Int,
    val themes: List<String>,
    val openingTags: List<String>,
    val gameUrl: String,
)

/**
 * How a puzzle went, for the rating. Only the first try counts: a wrong move or "show solution" is
 * a loss, otherwise a hint makes it a draw, otherwise it is a win.
 *
 * @property score The Glicko-2 score of the result.
 */
enum class PuzzleResult(val score: Double) {
    WIN(1.0),
    DRAW(0.5),
    LOSS(0.0),
}

/** How a puzzle was picked. Review puzzles never change the player's rating. */
enum class PuzzleOrigin {
    /** A normal puzzle near the player's rating. */
    RATED,

    /** Picked by theme or opening; counts for rating like a normal puzzle. */
    THEME,

    /** A puzzle the player failed earlier, offered again. */
    REVIEW,
}

/**
 * One finished puzzle, as kept in the progress database. Statistics are computed from a list of
 * these, so everything they need is copied here and the puzzle database is not consulted.
 *
 * @property completedAtEpochMs When the puzzle was finished, Unix time in milliseconds.
 * @property tries Wrong moves + 1.
 * @property originTag The theme or opening being practised when [origin] is [PuzzleOrigin.THEME].
 * @property playerRatingAfter The player's rating after this puzzle. For a review puzzle it equals
 *   the rating before, because reviews don't change it.
 */
data class PuzzleAttempt(
    val puzzleId: String,
    val completedAtEpochMs: Long,
    val tries: Int,
    val result: PuzzleResult,
    val hintUsed: Boolean,
    val solutionShown: Boolean,
    val origin: PuzzleOrigin,
    val originTag: String?,
    val puzzleRating: Int,
    val puzzleRatingDeviation: Int,
    val themes: List<String>,
    val openingTags: List<String>,
    val playerRatingAfter: Double,
    val playerDeviationAfter: Double,
    val playerVolatilityAfter: Double,
)
