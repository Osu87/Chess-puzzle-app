package io.github.osu87.chesspuzzles.core.picker

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.model.PuzzleResult.DRAW
import io.github.osu87.chesspuzzles.core.model.PuzzleResult.LOSS
import io.github.osu87.chesspuzzles.core.model.PuzzleResult.WIN
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class ReviewListTest {

    private fun attempt(
        puzzleId: String,
        at: Long,
        result: PuzzleResult,
        origin: PuzzleOrigin = PuzzleOrigin.RATED,
    ) = PuzzleAttempt(
        puzzleId = puzzleId,
        completedAtEpochMs = at,
        tries = if (result == LOSS) 2 else 1,
        result = result,
        hintUsed = result == DRAW,
        solutionShown = false,
        origin = origin,
        originTag = null,
        puzzleRating = 1500,
        puzzleRatingDeviation = 80,
        themes = emptyList(),
        openingTags = emptyList(),
        playerRatingAfter = 1500.0,
        playerDeviationAfter = 100.0,
        playerVolatilityAfter = 0.06,
    )

    @Test
    fun `an empty history has nothing to review`() {
        assertEquals(emptyList(), reviewList(emptyList()))
    }

    @Test
    fun `a lost puzzle is on the list with when and how often it was failed`() {
        val list = reviewList(listOf(attempt("a", 1000, LOSS)))

        assertEquals(listOf(ReviewEntry("a", lastFailedAtEpochMs = 1000, timesFailed = 1)), list)
    }

    @Test
    fun `puzzles that were never lost are not on the list`() {
        val list = reviewList(listOf(attempt("won", 1000, WIN), attempt("hinted", 2000, DRAW)))

        assertEquals(emptyList(), list)
    }

    @Test
    fun `a later win takes a puzzle off the list`() {
        val list = reviewList(listOf(attempt("a", 1000, LOSS), attempt("a", 2000, WIN)))

        assertEquals(emptyList(), list)
    }

    @Test
    fun `a win before the loss does not keep it off the list`() {
        val list = reviewList(listOf(attempt("a", 1000, WIN), attempt("a", 2000, LOSS)))

        assertEquals(listOf(ReviewEntry("a", 2000, 1)), list)
    }

    @Test
    fun `a later hint solve takes a puzzle off the list by default`() {
        val history = listOf(attempt("a", 1000, LOSS), attempt("a", 2000, DRAW))

        assertEquals(emptyList(), reviewList(history))
    }

    @Test
    fun `a later hint solve changes nothing when only clean solves count`() {
        val history = listOf(attempt("a", 1000, LOSS), attempt("a", 2000, DRAW))

        assertEquals(listOf(ReviewEntry("a", 1000, 1)), reviewList(history, hintSolveClears = false))
        // A hint solve alone still never puts a puzzle on the list.
        assertEquals(emptyList(), reviewList(listOf(attempt("b", 1000, DRAW)), hintSolveClears = false))
    }

    @Test
    fun `losing again after solving puts a puzzle back, counting every loss`() {
        val history = listOf(
            attempt("a", 1000, LOSS),
            attempt("a", 2000, WIN),
            attempt("a", 3000, LOSS),
        )

        assertEquals(listOf(ReviewEntry("a", lastFailedAtEpochMs = 3000, timesFailed = 2)), reviewList(history))
    }

    @Test
    fun `repeated losses keep one entry with the latest time and the count`() {
        val history = listOf(
            attempt("a", 1000, LOSS),
            attempt("a", 2000, LOSS, PuzzleOrigin.REVIEW),
            attempt("a", 3000, LOSS, PuzzleOrigin.REVIEW),
        )

        assertEquals(listOf(ReviewEntry("a", lastFailedAtEpochMs = 3000, timesFailed = 3)), reviewList(history))
    }

    @Test
    fun `review attempts count like any other attempt`() {
        val solvedInReview = listOf(attempt("a", 1000, LOSS), attempt("a", 2000, WIN, PuzzleOrigin.REVIEW))
        val hintedInReview = listOf(attempt("b", 1000, LOSS), attempt("b", 2000, DRAW, PuzzleOrigin.REVIEW))
        val failedInReview = listOf(attempt("c", 1000, LOSS), attempt("c", 2000, LOSS, PuzzleOrigin.REVIEW))

        assertEquals(emptyList(), reviewList(solvedInReview))
        assertEquals(emptyList(), reviewList(hintedInReview))
        assertEquals(listOf(ReviewEntry("c", 2000, 2)), reviewList(failedInReview))
    }

    @Test
    fun `a puzzle failed while practising a theme is on the list too`() {
        val list = reviewList(listOf(attempt("a", 1000, LOSS, PuzzleOrigin.THEME)))

        assertEquals(listOf(ReviewEntry("a", 1000, 1)), list)
    }

    @Test
    fun `the list is ordered by the last failure, oldest first`() {
        val history = listOf(
            attempt("early", 1000, LOSS),
            attempt("middle", 2000, LOSS),
            attempt("late", 3000, LOSS),
            attempt("solved", 3500, LOSS),
            attempt("solved", 3600, WIN),
            // Failing "early" again moves it behind the others.
            attempt("early", 4000, LOSS),
            // Two puzzles failed at the same moment are ordered by id.
            attempt("tie-b", 5000, LOSS),
            attempt("tie-a", 5000, LOSS),
        )

        val expected = listOf(
            ReviewEntry("middle", 2000, 1),
            ReviewEntry("late", 3000, 1),
            ReviewEntry("early", 4000, 2),
            ReviewEntry("tie-a", 5000, 1),
            ReviewEntry("tie-b", 5000, 1),
        )
        assertEquals(expected, reviewList(history))
    }

    @Test
    fun `the order the attempts are given in does not matter`() {
        val history = listOf(
            attempt("a", 1000, LOSS),
            attempt("a", 2000, WIN),
            attempt("b", 3000, LOSS),
            attempt("a", 4000, LOSS),
            attempt("b", 5000, DRAW),
            attempt("c", 6000, LOSS),
            attempt("c", 7000, WIN, PuzzleOrigin.REVIEW),
            attempt("d", 8000, LOSS),
        )
        val expected = listOf(ReviewEntry("a", 4000, 2), ReviewEntry("d", 8000, 1))

        assertEquals(expected, reviewList(history))
        assertEquals(expected, reviewList(history.reversed()))
        repeat(20) { seed -> assertEquals(expected, reviewList(history.shuffled(Random(seed)))) }
    }
}
