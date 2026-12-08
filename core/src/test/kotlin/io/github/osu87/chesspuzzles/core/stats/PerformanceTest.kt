package io.github.osu87.chesspuzzles.core.stats

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin.RATED
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin.REVIEW
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin.THEME
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.model.PuzzleResult.DRAW
import io.github.osu87.chesspuzzles.core.model.PuzzleResult.LOSS
import io.github.osu87.chesspuzzles.core.model.PuzzleResult.WIN
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PerformanceTest {

    private val start = localTime("2026-12-01T10:00")

    /** Attempts one minute apart, in the order given. */
    private fun history(vararg attempts: (Long) -> PuzzleAttempt): List<PuzzleAttempt> =
        attempts.mapIndexed { index, make -> make(start + index * 60_000L) }

    private fun themed(result: PuzzleResult, vararg themes: String): (Long) -> PuzzleAttempt =
        { at -> attempt(at = at, result = result, themes = themes.toList()) }

    /** [count] attempts with the same result and themes. */
    private fun many(count: Int, result: PuzzleResult, vararg themes: String) =
        List(count) { themed(result, *themes) }

    // ---- Success rates ----

    /**
     * A made-up history:
     * - fork: 12 attempts, 9 wins (0.75)
     * - pin: 10 attempts, 2 wins (0.2); 4 of its attempts also have fork
     * - mateIn1: 10 attempts, 10 wins (1.0)
     * - skewer: 9 attempts, 9 wins: one short of being shown
     */
    private val themeHistory = history(
        *many(7, WIN, "fork").toTypedArray(),
        *many(1, LOSS, "fork").toTypedArray(),
        *many(2, WIN, "fork", "pin").toTypedArray(),
        *many(1, DRAW, "fork", "pin").toTypedArray(),
        *many(1, LOSS, "fork", "pin").toTypedArray(),
        *many(2, DRAW, "pin").toTypedArray(),
        *many(4, LOSS, "pin").toTypedArray(),
        *many(10, WIN, "mateIn1").toTypedArray(),
        *many(9, WIN, "skewer").toTypedArray(),
    )

    @Test
    fun `success rate per theme, strongest first`() {
        val rates = successRates(themeHistory)

        assertEquals(
            listOf(TagSuccess("mateIn1", 10, 10), TagSuccess("fork", 12, 9), TagSuccess("pin", 10, 2)),
            rates,
        )
        assertEquals(listOf(1.0, 0.75, 0.2), rates.map { it.rate })
    }

    @Test
    fun `success rate per theme, weakest first`() {
        val rates = successRates(themeHistory, order = SuccessOrder.WEAKEST_FIRST)

        assertEquals(listOf("pin", "fork", "mateIn1"), rates.map { it.tag })
    }

    @Test
    fun `a theme needs 10 attempts to be shown`() {
        assertEquals(false, successRates(themeHistory).any { it.tag == "skewer" })

        val oneMore = themeHistory + attempt(at = start + 3_600_000, result = LOSS, themes = listOf("skewer"))

        assertEquals(TagSuccess("skewer", 10, 9), successRates(oneMore).single { it.tag == "skewer" })
    }

    @Test
    fun `the number of attempts a theme needs can be changed`() {
        assertEquals(
            listOf("mateIn1", "skewer", "fork", "pin"),
            successRates(themeHistory, minAttempts = 9).map { it.tag },
        )
        assertEquals(listOf("fork"), successRates(themeHistory, minAttempts = 11).map { it.tag })
        assertFailsWith<IllegalArgumentException> { successRates(themeHistory, minAttempts = 0) }
    }

    @Test
    fun `a hint solve is an attempt but not a success`() {
        val rates = successRates(history(*many(5, WIN, "fork").toTypedArray(), *many(5, DRAW, "fork").toTypedArray()))

        assertEquals(listOf(TagSuccess("fork", attempts = 10, wins = 5)), rates)
    }

    @Test
    fun `themes with the same rate are ordered by attempts, then by name`() {
        val tied = history(
            *many(5, WIN, "pin").toTypedArray(),
            *many(5, LOSS, "pin").toTypedArray(),
            *many(5, WIN, "fork").toTypedArray(),
            *many(5, LOSS, "fork").toTypedArray(),
            *many(10, WIN, "skewer").toTypedArray(),
            *many(10, LOSS, "skewer").toTypedArray(),
        )

        assertEquals(listOf("skewer", "fork", "pin"), successRates(tied).map { it.tag })
        assertEquals(listOf("skewer", "fork", "pin"), successRates(tied, order = SuccessOrder.WEAKEST_FIRST).map { it.tag })
    }

    @Test
    fun `review puzzles are left out of the success rates unless asked for`() {
        val withReviews = history(*many(10, WIN, "fork").toTypedArray()) +
            List(10) { attempt(at = start + 3_600_000 + it, result = LOSS, origin = REVIEW, themes = listOf("fork")) }

        assertEquals(listOf(TagSuccess("fork", 10, 10)), successRates(withReviews))
        assertEquals(listOf(TagSuccess("fork", 20, 10)), successRates(withReviews, includeReviews = true))
    }

    @Test
    fun `puzzles picked by theme count for the success rates`() {
        val picked = List(10) { attempt(at = start + it, result = WIN, origin = THEME, themes = listOf("fork")) }

        assertEquals(listOf(TagSuccess("fork", 10, 10)), successRates(picked))
    }

    @Test
    fun `the same function gives the success rate per opening`() {
        val sicilian = listOf("Sicilian_Defense", "Sicilian_Defense_Najdorf_Variation")
        val dragon = listOf("Sicilian_Defense", "Sicilian_Defense_Dragon_Variation")
        val french = listOf("French_Defense", "French_Defense_Winawer_Variation")
        fun wins(count: Int, index: Int) = if (index < count) WIN else LOSS
        val openings =
            List(10) { attempt(at = start + it, result = wins(8, it), themes = listOf("fork"), openingTags = sicilian) } +
                List(4) { attempt(at = start + 100 + it, result = LOSS, openingTags = dragon) } +
                List(10) { attempt(at = start + 200 + it, result = wins(3, it), openingTags = french) } +
                List(10) { attempt(at = start + 300 + it, result = WIN) } // no opening tags

        val rates = successRates(openings, kind = TagKind.OPENINGS)

        // The family and the variation are both counted; the Dragon has too few attempts.
        assertEquals(
            listOf(
                TagSuccess("Sicilian_Defense_Najdorf_Variation", 10, 8),
                TagSuccess("Sicilian_Defense", 14, 8),
                TagSuccess("French_Defense", 10, 3),
                TagSuccess("French_Defense_Winawer_Variation", 10, 3),
            ),
            rates,
        )
        assertEquals(listOf(TagSuccess("fork", 10, 8)), successRates(openings, kind = TagKind.THEMES))
    }

    @Test
    fun `no attempts give no success rates`() {
        assertEquals(emptyList(), successRates(emptyList()))
    }

    // ---- Streaks ----

    private fun results(vararg results: PuzzleResult) =
        history(*results.map { result -> { at: Long -> attempt(at = at, result = result) } }.toTypedArray())

    @Test
    fun `longest and current streak of a made-up history`() {
        val streaks = streaks(results(WIN, WIN, LOSS, WIN, WIN, WIN, DRAW, WIN))

        assertEquals(Streaks(current = 1, longest = 3), streaks)
    }

    @Test
    fun `the current streak is 0 right after a loss or a hint solve`() {
        assertEquals(Streaks(current = 0, longest = 2), streaks(results(WIN, WIN, LOSS)))
        assertEquals(Streaks(current = 0, longest = 2), streaks(results(WIN, WIN, DRAW)))
    }

    @Test
    fun `an unbroken run is both the current and the longest streak`() {
        assertEquals(Streaks(current = 4, longest = 4), streaks(results(LOSS, WIN, WIN, WIN, WIN)))
    }

    @Test
    fun `no puzzles and no wins give no streak`() {
        assertEquals(Streaks(0, 0), streaks(emptyList()))
        assertEquals(Streaks(0, 0), streaks(results(LOSS, DRAW, LOSS)))
    }

    @Test
    fun `review puzzles neither add to a streak nor break it`() {
        val history = history(
            { attempt(at = it, result = WIN) },
            { attempt(at = it, result = WIN) },
            { attempt(at = it, result = LOSS, origin = REVIEW) }, // does not break it
            { attempt(at = it, result = WIN, origin = REVIEW) }, // does not add to it
            { attempt(at = it, result = WIN, origin = THEME) }, // theme puzzles count
            { attempt(at = it, result = DRAW, origin = REVIEW) },
        )

        assertEquals(Streaks(current = 3, longest = 3), streaks(history))
    }

    @Test
    fun `only review puzzles give no streak`() {
        val history = List(5) { attempt(at = start + it, result = WIN, origin = REVIEW) }

        assertEquals(Streaks(0, 0), streaks(history))
    }

    @Test
    fun `streaks follow the time of the attempts, not their order in the list`() {
        val history = results(WIN, WIN, LOSS, WIN, WIN, WIN, DRAW, WIN)

        repeat(20) { seed -> assertEquals(Streaks(1, 3), streaks(history.shuffled(Random(seed)))) }
    }

    // ---- Average tries ----

    @Test
    fun `average tries per puzzle`() {
        val history = listOf(1, 1, 3, 2).mapIndexed { index, tries -> attempt(at = start + index, tries = tries) }

        assertEquals(1.75, averageTries(history))
    }

    @Test
    fun `average tries counts every puzzle, however it ended`() {
        val history = listOf(
            attempt(at = start, result = WIN, tries = 1),
            attempt(at = start + 1, result = DRAW, tries = 1),
            attempt(at = start + 2, result = LOSS, tries = 4),
        )

        assertEquals(2.0, averageTries(history))
    }

    @Test
    fun `review puzzles are left out of the average tries unless asked for`() {
        val history = listOf(
            attempt(at = start, tries = 1),
            attempt(at = start + 1, tries = 2),
            attempt(at = start + 2, tries = 6, origin = REVIEW),
        )

        assertEquals(1.5, averageTries(history))
        assertEquals(3.0, averageTries(history, includeReviews = true))
    }

    @Test
    fun `there is no average without puzzles`() {
        assertNull(averageTries(emptyList()))
        assertNull(averageTries(listOf(attempt(at = start, origin = REVIEW))))
    }

    // ---- Rating graph ----

    @Test
    fun `the rating graph starts at the starting rating and has a point per puzzle`() {
        val history = listOf(
            attempt(at = start, ratingAfter = 1675.0),
            attempt(at = start + 1000, ratingAfter = 1590.5),
            attempt(at = start + 2000, ratingAfter = 1640.25, origin = THEME),
        )

        assertEquals(
            listOf(
                RatingPoint(atEpochMs = null, rating = 1500.0),
                RatingPoint(start, 1675.0),
                RatingPoint(start + 1000, 1590.5),
                RatingPoint(start + 2000, 1640.25),
            ),
            ratingGraph(history),
        )
    }

    @Test
    fun `the rating graph is in time order`() {
        val history = listOf(
            attempt(at = start + 2000, ratingAfter = 1640.0),
            attempt(at = start, ratingAfter = 1675.0),
            attempt(at = start + 1000, ratingAfter = 1590.0),
        )

        assertEquals(listOf(1500.0, 1675.0, 1590.0, 1640.0), ratingGraph(history).map { it.rating })
    }

    @Test
    fun `review puzzles get no point on the rating graph unless asked for`() {
        val history = listOf(
            attempt(at = start, ratingAfter = 1675.0),
            attempt(at = start + 1000, ratingAfter = 1675.0, origin = REVIEW),
            attempt(at = start + 2000, ratingAfter = 1700.0),
        )

        assertEquals(listOf(1500.0, 1675.0, 1700.0), ratingGraph(history).map { it.rating })
        assertEquals(listOf(1500.0, 1675.0, 1675.0, 1700.0), ratingGraph(history, includeReviews = true).map { it.rating })
    }

    @Test
    fun `without puzzles the rating graph is just the starting rating`() {
        assertEquals(listOf(RatingPoint(null, 1500.0)), ratingGraph(emptyList()))
        assertEquals(listOf(RatingPoint(null, 1800.0)), ratingGraph(emptyList(), startingRating = 1800.0))
    }
}
