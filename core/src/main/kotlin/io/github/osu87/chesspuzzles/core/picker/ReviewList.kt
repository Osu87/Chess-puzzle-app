package io.github.osu87.chesspuzzles.core.picker

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleResult

/**
 * A puzzle waiting on the review list.
 *
 * @property lastFailedAtEpochMs When the player last lost this puzzle, Unix time in milliseconds.
 * @property timesFailed How many times the player has lost this puzzle in total, including losses
 *   from before an earlier solve.
 */
data class ReviewEntry(
    val puzzleId: String,
    val lastFailedAtEpochMs: Long,
    val timesFailed: Int,
)

/** Defaults of [reviewList] that the owner has not ruled on, in one place so they are easy to change. */
object ReviewDefaults {
    /**
     * Proposed: solving a failed puzzle with a hint (a draw) takes it off the review list, like a
     * clean solve does.
     */
    const val HINT_SOLVE_CLEARS = true
}

/**
 * The review list: the puzzles the player has lost and has not solved since.
 *
 * Every attempt counts, whatever its origin, review attempts included:
 * - a loss (a wrong move or "show solution" on the first try) puts the puzzle on the list, or
 *   keeps it there with a new [ReviewEntry.lastFailedAtEpochMs];
 * - a later win takes it off;
 * - a later hint solve (a draw) takes it off too when [hintSolveClears] is true, and otherwise
 *   changes nothing.
 *
 * The app still decides whether to offer reviews at all (the "reviews off" setting): failed
 * puzzles are recorded either way, so this list is complete whenever it is asked for.
 *
 * @param attempts The whole attempt history, in any order.
 * @return The list, the puzzle that was failed longest ago first.
 */
fun reviewList(
    attempts: List<PuzzleAttempt>,
    hintSolveClears: Boolean = ReviewDefaults.HINT_SOLVE_CLEARS,
): List<ReviewEntry> {
    class State(var onList: Boolean = false, var lastFailedAt: Long = 0, var timesFailed: Int = 0)

    val states = LinkedHashMap<String, State>()
    for (attempt in attempts.sortedBy { it.completedAtEpochMs }) {
        val state = states.getOrPut(attempt.puzzleId) { State() }
        when (attempt.result) {
            PuzzleResult.LOSS -> {
                state.onList = true
                state.lastFailedAt = attempt.completedAtEpochMs
                state.timesFailed++
            }
            PuzzleResult.WIN -> state.onList = false
            PuzzleResult.DRAW -> if (hintSolveClears) state.onList = false
        }
    }
    return states
        .filterValues { it.onList }
        .map { (puzzleId, state) -> ReviewEntry(puzzleId, state.lastFailedAt, state.timesFailed) }
        .sortedWith(compareBy<ReviewEntry> { it.lastFailedAtEpochMs }.thenBy { it.puzzleId })
}
