package io.github.osu87.chesspuzzles.ui.puzzle

/**
 * How long the puzzle screen waits between steps. Taken from Lichess's puzzle page
 * (`ui/puzzle/src/ctrl.ts`, checked 2026-12-08), with its default animation duration of 250 ms.
 *
 * @property firstMoveMillis From opening the puzzle to the opponent's first move. Lichess: 500 ms.
 * @property replyMillis From a correct move to the opponent's reply. Lichess: 1.5 × the animation
 *   duration, 375 ms.
 * @property wrongMoveMillis How long a wrong move stays on the board before it is taken back.
 *   Lichess: 300 ms.
 * @property solutionMoveMillis The pause before each move of "show solution". Lichess jumps
 *   straight to the end instead, so this is the app's own choice: long enough to follow each move.
 */
data class PuzzleTimings(
    val firstMoveMillis: Long,
    val replyMillis: Long,
    val wrongMoveMillis: Long,
    val solutionMoveMillis: Long = SOLUTION_MOVE_MILLIS,
) {
    companion object {
        const val FIRST_MOVE_MILLIS = 500L
        const val REPLY_MILLIS = 375L
        const val WRONG_MOVE_MILLIS = 300L
        const val SOLUTION_MOVE_MILLIS = 800L

        /** The app's timings. */
        val Default = PuzzleTimings(FIRST_MOVE_MILLIS, REPLY_MILLIS, WRONG_MOVE_MILLIS, SOLUTION_MOVE_MILLIS)
    }
}
