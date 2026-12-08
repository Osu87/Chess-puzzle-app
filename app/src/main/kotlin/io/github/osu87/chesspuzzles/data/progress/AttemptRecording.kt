package io.github.osu87.chesspuzzles.data.progress

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.Glicko2
import io.github.osu87.chesspuzzles.core.rating.PlayerRating

/**
 * The moment a puzzle's result became known, as the puzzle screen reports it: everything needed to
 * write the attempt and change the rating.
 *
 * @property tries Wrong moves + 1 so far.
 * @property atEpochMs When the result became known. For a win or a draw that is when the puzzle was
 *   solved; for a loss it is updated when the player finishes ([AttemptFinish]).
 * @property originTag The theme or opening practised, when [origin] is [PuzzleOrigin.THEME].
 */
data class DecidedResult(
    val puzzle: Puzzle,
    val result: PuzzleResult,
    val tries: Int,
    val hintUsed: Boolean,
    val solutionShown: Boolean,
    val origin: PuzzleOrigin,
    val originTag: String?,
    val atEpochMs: Long,
)

/**
 * A puzzle whose result was recorded earlier (a loss) has now been finished: these replace what the
 * attempt row said. The rating is not touched.
 */
data class AttemptFinish(
    val tries: Int,
    val hintUsed: Boolean,
    val solutionShown: Boolean,
    val completedAtEpochMs: Long,
)

/**
 * What recording a result did.
 *
 * @property attemptId The attempt row, for [AttemptRecorder.finishAttempt].
 */
data class RecordedResult(
    val attemptId: Long,
    val ratingBefore: PlayerRating,
    val ratingAfter: PlayerRating,
)

/** Writes puzzle results. Implemented by [ProgressRepository]; tests use a fake. */
interface AttemptRecorder {

    /**
     * Writes the attempt and the new rating together, in one transaction. Call it once per puzzle,
     * when the result becomes known.
     */
    suspend fun recordResult(decided: DecidedResult): RecordedResult

    /** Updates the attempt row [attemptId] once the player has finished the puzzle after a loss. */
    suspend fun finishAttempt(attemptId: Long, finish: AttemptFinish)
}

/** The pure part of recording: the new rating and the attempt it goes with. */
object AttemptRecording {

    /**
     * The rating after [decided]: a Glicko-2 update against the puzzle, except for a review puzzle,
     * which leaves the rating as it was.
     */
    fun ratingAfter(before: PlayerRating, decided: DecidedResult): PlayerRating =
        if (decided.origin == PuzzleOrigin.REVIEW) {
            before
        } else {
            Glicko2.afterPuzzle(before, decided.puzzle.rating, decided.puzzle.ratingDeviation, decided.result)
        }

    /** The attempt to store for [decided], with the player's rating [after] it. */
    fun attempt(decided: DecidedResult, after: PlayerRating): PuzzleAttempt = PuzzleAttempt(
        puzzleId = decided.puzzle.id,
        completedAtEpochMs = decided.atEpochMs,
        tries = decided.tries,
        result = decided.result,
        hintUsed = decided.hintUsed,
        solutionShown = decided.solutionShown,
        origin = decided.origin,
        originTag = decided.originTag.takeIf { decided.origin == PuzzleOrigin.THEME },
        puzzleRating = decided.puzzle.rating,
        puzzleRatingDeviation = decided.puzzle.ratingDeviation,
        themes = decided.puzzle.themes,
        openingTags = decided.puzzle.openingTags,
        playerRatingAfter = after.rating,
        playerDeviationAfter = after.deviation,
        playerVolatilityAfter = after.volatility,
    )

    /** [attempt] with what [finish] says. */
    fun finished(attempt: PuzzleAttempt, finish: AttemptFinish): PuzzleAttempt = attempt.copy(
        tries = finish.tries,
        hintUsed = finish.hintUsed,
        solutionShown = finish.solutionShown,
        completedAtEpochMs = finish.completedAtEpochMs,
    )
}
