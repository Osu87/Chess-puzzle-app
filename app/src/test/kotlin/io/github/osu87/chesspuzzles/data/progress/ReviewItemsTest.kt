package io.github.osu87.chesspuzzles.data.progress

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import kotlin.test.Test
import kotlin.test.assertEquals

class ReviewItemsTest {

    private fun attempt(id: String, at: Long, result: PuzzleResult, rating: Int = 1500, origin: PuzzleOrigin = PuzzleOrigin.RATED) =
        PuzzleAttempt(
            puzzleId = id, completedAtEpochMs = at, tries = 1, result = result, hintUsed = result == PuzzleResult.DRAW,
            solutionShown = false, origin = origin, originTag = null, puzzleRating = rating, puzzleRatingDeviation = 80,
            themes = emptyList(), openingTags = emptyList(), playerRatingAfter = 1500.0, playerDeviationAfter = 300.0,
            playerVolatilityAfter = 0.06,
        )

    @Test
    fun failedPuzzlesOldestFirstWithTheirRating() {
        val items = ReviewItems.from(
            listOf(
                attempt("b", 200, PuzzleResult.LOSS, rating = 1720),
                attempt("a", 100, PuzzleResult.LOSS, rating = 1310),
                attempt("c", 150, PuzzleResult.WIN),
            ),
        )
        assertEquals(listOf(ReviewItem("a", 100, 1, 1310), ReviewItem("b", 200, 1, 1720)), items)
    }

    @Test
    fun oneCorrectSolveInReviewTakesItOffAndFailingAgainKeepsIt() {
        val history = listOf(
            attempt("a", 100, PuzzleResult.LOSS),
            attempt("b", 110, PuzzleResult.LOSS),
            attempt("a", 200, PuzzleResult.WIN, origin = PuzzleOrigin.REVIEW),
            attempt("b", 210, PuzzleResult.LOSS, origin = PuzzleOrigin.REVIEW),
        )
        assertEquals(listOf(ReviewItem("b", 210, 2, 1500)), ReviewItems.from(history))
    }

    @Test
    fun aHintSolveTakesItOffByDefault() {
        val history = listOf(attempt("a", 100, PuzzleResult.LOSS), attempt("a", 200, PuzzleResult.DRAW, origin = PuzzleOrigin.REVIEW))
        assertEquals(emptyList(), ReviewItems.from(history))
        assertEquals(listOf("a"), ReviewItems.from(history, hintSolveClears = false).map { it.puzzleId })
    }
}
