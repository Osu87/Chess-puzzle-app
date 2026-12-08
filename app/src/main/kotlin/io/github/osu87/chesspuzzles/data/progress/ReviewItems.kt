package io.github.osu87.chesspuzzles.data.progress

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.picker.ReviewDefaults
import io.github.osu87.chesspuzzles.core.picker.reviewList

/**
 * One puzzle on the review list, as the list screen shows it.
 *
 * @property lastFailedAtEpochMs When the player last failed it, Unix time in milliseconds.
 * @property timesFailed How many times the player has failed it in all.
 * @property puzzleRating The puzzle's rating, from its latest attempt.
 */
data class ReviewItem(
    val puzzleId: String,
    val lastFailedAtEpochMs: Long,
    val timesFailed: Int,
    val puzzleRating: Int,
)

/** The review list for the screens: [reviewList] plus each puzzle's rating. */
object ReviewItems {

    /** The review list of [attempts] (any order), oldest failure first. */
    fun from(
        attempts: List<PuzzleAttempt>,
        hintSolveClears: Boolean = ReviewDefaults.HINT_SOLVE_CLEARS,
    ): List<ReviewItem> {
        val entries = reviewList(attempts, hintSolveClears)
        if (entries.isEmpty()) return emptyList()
        val ratings = HashMap<String, Int>()
        for (attempt in attempts.sortedBy { it.completedAtEpochMs }) ratings[attempt.puzzleId] = attempt.puzzleRating
        return entries.map { entry ->
            ReviewItem(entry.puzzleId, entry.lastFailedAtEpochMs, entry.timesFailed, ratings.getValue(entry.puzzleId))
        }
    }
}
