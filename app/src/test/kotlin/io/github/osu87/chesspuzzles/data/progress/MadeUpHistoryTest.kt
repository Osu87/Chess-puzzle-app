package io.github.osu87.chesspuzzles.data.progress

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.rating.Glicko2
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MadeUpHistoryTest {

    private var next = 0

    private fun puzzle(rating: Int) = Puzzle(
        id = "p${next++}", fen = "1k6/8/1K6/8/8/8/2Q5/7R b - - 0 1", moves = listOf("b8a8", "h1h8"),
        rating = rating, ratingDeviation = 80, popularity = 90, plays = 100,
        themes = listOf(listOf("fork", "endgame", "pin", "mateIn2")[next % 4], "short"), openingTags = emptyList(), gameUrl = "",
    )

    @Test
    fun theHistoryIsInOrderEndsByNowAndExplainsTheRating() {
        val end = localTime("2026-12-08T18:00")
        val history = MadeUpHistory.generate(400, 120, end, STOCKHOLM, Random(1)) { puzzle(it + 20) }
        val attempts = history.attempts
        assertTrue(attempts.size in 250..550, "${attempts.size}")
        assertEquals(attempts.sortedBy { it.completedAtEpochMs }, attempts)
        assertTrue(attempts.last().completedAtEpochMs <= end)
        assertTrue(attempts.first().completedAtEpochMs >= localTime("2026-08-10T00:00"))
        assertEquals(3, attempts.count { it.completedAtEpochMs >= localTime("2026-12-08T00:00") })
        assertTrue(attempts.count { it.origin == PuzzleOrigin.REVIEW } > 10)
        assertTrue(attempts.count { it.origin == PuzzleOrigin.THEME } > 10)

        var rating = PlayerRating.NEW_PLAYER
        for (attempt in attempts) {
            if (attempt.origin != PuzzleOrigin.REVIEW) {
                rating = Glicko2.afterPuzzle(rating, attempt.puzzleRating, attempt.puzzleRatingDeviation, attempt.result)
            }
            assertEquals(rating.rating, attempt.playerRatingAfter)
        }
        assertEquals(rating, history.rating)
    }
}
