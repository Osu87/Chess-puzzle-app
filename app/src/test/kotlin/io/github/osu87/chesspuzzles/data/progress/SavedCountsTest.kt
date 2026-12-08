package io.github.osu87.chesspuzzles.data.progress

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.stats.PeriodCounts
import io.github.osu87.chesspuzzles.core.stats.periodCounts
import java.time.DayOfWeek
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The saved counts, kept up to date one write at a time the way [ProgressRepository] does, always
 * equal a rebuild from the attempts.
 */
class SavedCountsTest {

    private val basis = CountsBasis(STOCKHOLM)
    private val empty = PeriodCounts(emptyMap(), emptyMap(), emptyMap())

    /** The attempts and the counts kept alongside them, as the repository keeps them. */
    private class Kept(val basis: CountsBasis) {
        val attempts = ArrayList<PuzzleAttempt>()
        var counts = PeriodCounts(emptyMap(), emptyMap(), emptyMap())

        fun record(attempt: PuzzleAttempt) {
            attempts.add(attempt)
            counts = SavedCounts.apply(counts, SavedCounts.changes(null, attempt, basis))
        }

        /** Finishing a loss: the attempt's tries and completion time change. */
        fun finish(index: Int, tries: Int, at: Long) {
            val before = attempts[index]
            val after = AttemptRecording.finished(before, AttemptFinish(tries, before.hintUsed, true, at))
            attempts[index] = after
            counts = SavedCounts.apply(counts, SavedCounts.changes(before, after, basis))
        }

        fun assertMatchesRebuild() {
            assertEquals(SavedCounts.rebuild(attempts, basis), counts)
        }
    }

    @Test
    fun aRebuildIsPeriodCountsWithTheDefaults() {
        val attempts = listOf(
            madeUpAttempt(localTime("2026-12-08T10:00")),
            madeUpAttempt(localTime("2026-12-08T11:00"), origin = PuzzleOrigin.REVIEW),
        )
        val rebuilt = SavedCounts.rebuild(attempts, basis)
        assertEquals(periodCounts(attempts, STOCKHOLM), rebuilt)
        // Proposed defaults: weeks start on Monday and reviews count.
        assertEquals(mapOf("2026-12-08" to 2), rebuilt.daily)
        assertEquals(mapOf("2026-W50" to 2), rebuilt.weekly)
        assertEquals(mapOf("2026-12" to 2), rebuilt.monthly)
    }

    @Test
    fun countsKeptOneWriteAtATimeEqualARebuildAcrossAWeekThatCrossesIntoANewYear() {
        val kept = Kept(basis)
        // Week 2026-W53 runs from Monday 28 December 2026 to Sunday 3 January 2027.
        val times = listOf(
            "2026-12-27T22:00", "2026-12-28T00:30", "2026-12-29T12:00", "2026-12-31T23:58",
            "2027-01-01T00:10", "2027-01-02T15:00", "2027-01-03T23:59", "2027-01-04T00:00",
        )
        for ((i, time) in times.withIndex()) {
            val result = if (i % 3 == 0) PuzzleResult.LOSS else PuzzleResult.WIN
            val origin = if (i == 5) PuzzleOrigin.REVIEW else PuzzleOrigin.RATED
            kept.record(madeUpAttempt(localTime(time), result, origin))
            kept.assertMatchesRebuild()
        }
        assertEquals(mapOf("2026-W52" to 1, "2026-W53" to 6, "2027-W01" to 1), kept.counts.weekly)
        assertEquals(mapOf("2026-12" to 4, "2027-01" to 4), kept.counts.monthly)

        // A loss finished after midnight on New Year's Eve moves to another day and month, same week.
        kept.finish(index = 3, tries = 3, at = localTime("2027-01-01T00:03"))
        kept.assertMatchesRebuild()
        assertEquals(mapOf("2026-12" to 3, "2027-01" to 5), kept.counts.monthly)
        assertEquals(null, kept.counts.daily["2026-12-31"])

        // One finished after midnight on Sunday moves into the next week.
        kept.finish(index = 6, tries = 2, at = localTime("2027-01-04T00:01"))
        kept.assertMatchesRebuild()
        assertEquals(mapOf("2026-W52" to 1, "2026-W53" to 5, "2027-W01" to 2), kept.counts.weekly)

        // Finishing on the same day changes nothing.
        val before = kept.counts
        kept.finish(index = 0, tries = 4, at = localTime("2026-12-27T22:05"))
        assertEquals(before, kept.counts)
        kept.assertMatchesRebuild()
    }

    @Test
    fun aWeekKeyCanBelongToTheNextYear() {
        val kept = Kept(basis)
        kept.record(madeUpAttempt(localTime("2024-12-30T12:00")))
        kept.record(madeUpAttempt(localTime("2024-12-29T12:00")))
        kept.assertMatchesRebuild()
        assertEquals(mapOf("2024-W52" to 1, "2025-W01" to 1), kept.counts.weekly)
        assertEquals(mapOf("2024-12" to 2), kept.counts.monthly)
    }

    @Test
    fun manyWritesStillEqualARebuild() {
        val kept = Kept(basis)
        val start = localTime("2026-09-01T00:00")
        for (i in 0 until 500) {
            // Uneven steps of 1 to 13 hours, over months, years' ends not needed: covered above.
            val at = start + i * ((i % 13) + 1) * 3_600_000L / 2
            kept.record(madeUpAttempt(at, if (i % 4 == 0) PuzzleResult.LOSS else PuzzleResult.WIN,
                if (i % 10 == 0) PuzzleOrigin.REVIEW else PuzzleOrigin.RATED))
            if (i % 4 == 0 && i > 0) kept.finish(i - 4, tries = 3, at = kept.attempts[i - 4].completedAtEpochMs + 6 * 3_600_000L)
        }
        kept.assertMatchesRebuild()
        assertEquals(500, kept.counts.monthly.values.sum())
    }

    @Test
    fun withoutReviewsAReviewChangesNothing() {
        val noReviews = CountsBasis(STOCKHOLM, includeReviews = false)
        val review = madeUpAttempt(localTime("2026-12-08T10:00"), origin = PuzzleOrigin.REVIEW)
        assertEquals(emptyList(), SavedCounts.changes(null, review, noReviews))
        assertEquals(3, SavedCounts.changes(null, review, basis).size)
    }

    @Test
    fun aCountThatReachesZeroDisappears() {
        val attempt = madeUpAttempt(localTime("2026-12-08T10:00"))
        val added = SavedCounts.apply(empty, SavedCounts.changes(null, attempt, basis))
        assertEquals(empty, SavedCounts.apply(added, SavedCounts.changes(attempt, null, basis)))
    }

    @Test
    fun rowsRoundTrip() {
        val counts = SavedCounts.rebuild(
            listOf(madeUpAttempt(localTime("2026-12-08T10:00")), madeUpAttempt(localTime("2027-01-01T10:00"))), basis,
        )
        val rows = SavedCounts.rows(counts)
        assertEquals(6, rows.size)
        assertTrue(PeriodCountEntity("week", "2026-W53", 1) in rows)
        assertEquals(counts, SavedCounts.fromRows(rows))
    }

    @Test
    fun aDifferentTimeZoneNeedsARebuild() {
        val auckland = CountsBasis(ZoneId.of("Pacific/Auckland"))
        assertTrue(basis.matches(basis.toEntity()))
        assertFalse(auckland.matches(basis.toEntity()))
        assertFalse(basis.matches(null))
        assertFalse(CountsBasis(STOCKHOLM, firstDayOfWeek = DayOfWeek.SUNDAY).matches(basis.toEntity()))
        // 23:30 in Stockholm on 8 December is already the 9th in Auckland.
        val attempts = listOf(madeUpAttempt(localTime("2026-12-08T23:30")))
        assertNotEquals(SavedCounts.rebuild(attempts, basis), SavedCounts.rebuild(attempts, auckland))
        assertEquals(mapOf("2026-12-09" to 1), SavedCounts.rebuild(attempts, auckland).daily)
    }
}
