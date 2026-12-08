package io.github.osu87.chesspuzzles.core.stats

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.PlayerRating

/** Which of an attempt's tags [successRates] looks at. */
enum class TagKind {
    /** The puzzle's theme tags (`fork`, `mateIn2`, ...). */
    THEMES,

    /** The puzzle's opening tags: its opening family and its variation, each counted on its own. */
    OPENINGS,
}

/** The order of the list [successRates] returns. */
enum class SuccessOrder {
    /** Highest success rate first: the player's strengths. */
    STRONGEST_FIRST,

    /** Lowest success rate first: the player's weaknesses. */
    WEAKEST_FIRST,
}

/**
 * How the player does on puzzles with one tag.
 *
 * @property attempts How many counted puzzles had this tag. Never 0.
 * @property wins How many of them were solved on the first try without a hint.
 */
data class TagSuccess(
    val tag: String,
    val attempts: Int,
    val wins: Int,
) {
    /** [wins] ÷ [attempts], from 0.0 to 1.0. */
    val rate: Double get() = wins.toDouble() / attempts
}

/**
 * The success rate for every theme (or opening) the player has enough puzzles of.
 *
 * A success is a win: solved on the first try without a hint. A hint solve (a draw) counts as an
 * attempt but not as a success.
 *
 * @param attempts The attempt history, in any order.
 * @param kind Theme tags or opening tags.
 * @param order Strengths first or weaknesses first. Tags with the same rate are ordered by more
 *   attempts first, then by name, in both orders.
 * @param minAttempts A tag with fewer attempts than this is left out.
 * @param includeReviews Whether review puzzles count.
 */
fun successRates(
    attempts: List<PuzzleAttempt>,
    kind: TagKind = TagKind.THEMES,
    order: SuccessOrder = SuccessOrder.STRONGEST_FIRST,
    minAttempts: Int = StatsDefaults.MIN_ATTEMPTS_PER_TAG,
    includeReviews: Boolean = StatsDefaults.SUCCESS_RATES_INCLUDE_REVIEWS,
): List<TagSuccess> {
    require(minAttempts >= 1) { "minAttempts must be at least 1, was $minAttempts" }

    val attemptsPerTag = HashMap<String, Int>()
    val winsPerTag = HashMap<String, Int>()
    for (attempt in attempts.counted(includeReviews)) {
        val tags = when (kind) {
            TagKind.THEMES -> attempt.themes
            TagKind.OPENINGS -> attempt.openingTags
        }
        for (tag in tags.toSet()) {
            attemptsPerTag[tag] = (attemptsPerTag[tag] ?: 0) + 1
            if (attempt.result == PuzzleResult.WIN) winsPerTag[tag] = (winsPerTag[tag] ?: 0) + 1
        }
    }

    val byRate = when (order) {
        SuccessOrder.STRONGEST_FIRST -> compareByDescending<TagSuccess> { it.rate }
        SuccessOrder.WEAKEST_FIRST -> compareBy<TagSuccess> { it.rate }
    }
    return attemptsPerTag
        .filterValues { it >= minAttempts }
        .map { (tag, count) -> TagSuccess(tag, count, winsPerTag[tag] ?: 0) }
        .sortedWith(byRate.thenByDescending { it.attempts }.thenBy { it.tag })
}

/**
 * Runs of puzzles solved in a row.
 *
 * @property current The length of the streak the player is on now: 0 when the latest puzzle was
 *   not a win.
 * @property longest The longest streak so far.
 */
data class Streaks(
    val current: Int,
    val longest: Int,
)

/**
 * The current and the longest streak. A streak is a run of wins, puzzles solved on the first try
 * without a hint, in the order they were completed. A hint solve (a draw) or a loss ends it.
 *
 * Decided: review puzzles don't count either way. They neither add to a streak nor end one.
 *
 * @param attempts The attempt history, in any order.
 */
fun streaks(attempts: List<PuzzleAttempt>): Streaks {
    var current = 0
    var longest = 0
    for (attempt in attempts.sortedBy { it.completedAtEpochMs }) {
        if (attempt.origin == PuzzleOrigin.REVIEW) continue
        current = if (attempt.result == PuzzleResult.WIN) current + 1 else 0
        if (current > longest) longest = current
    }
    return Streaks(current, longest)
}

/**
 * The average number of tries per puzzle (a puzzle's tries are its wrong moves + 1), or `null`
 * when there is no puzzle to average over. Every counted attempt is included, however it ended.
 *
 * @param attempts The attempt history, in any order.
 * @param includeReviews Whether review puzzles count.
 */
fun averageTries(
    attempts: List<PuzzleAttempt>,
    includeReviews: Boolean = StatsDefaults.AVERAGE_TRIES_INCLUDES_REVIEWS,
): Double? {
    val counted = attempts.counted(includeReviews)
    if (counted.isEmpty()) return null
    return counted.sumOf { it.tries.toLong() }.toDouble() / counted.size
}

/**
 * One point of the rating graph.
 *
 * @property atEpochMs When the puzzle that led to this rating was completed, Unix time in
 *   milliseconds. `null` for the first point, the rating the player started with.
 */
data class RatingPoint(
    val atEpochMs: Long?,
    val rating: Double,
)

/**
 * The series for the rating graph: the rating the player started with, then the rating after each
 * puzzle in the order they were completed. It always has at least the first point.
 *
 * @param attempts The attempt history, in any order.
 * @param startingRating The rating before the first puzzle.
 * @param includeReviews Whether review puzzles get a point. They never change the rating, so they
 *   would only repeat the point before them.
 */
fun ratingGraph(
    attempts: List<PuzzleAttempt>,
    startingRating: Double = PlayerRating.NEW_PLAYER.rating,
    includeReviews: Boolean = StatsDefaults.RATING_GRAPH_INCLUDES_REVIEWS,
): List<RatingPoint> {
    val points = ArrayList<RatingPoint>()
    points.add(RatingPoint(atEpochMs = null, rating = startingRating))
    attempts.counted(includeReviews)
        .sortedBy { it.completedAtEpochMs }
        .mapTo(points) { RatingPoint(it.completedAtEpochMs, it.playerRatingAfter) }
    return points
}
