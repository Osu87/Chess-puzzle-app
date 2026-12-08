package io.github.osu87.chesspuzzles.core.stats

import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import java.time.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals

class ActivityTest {

    /**
     * A made-up history, with times on the clock in Stockholm. It has a week that crosses into a
     * new month (Monday 30 November to Sunday 6 December 2026 is week 49), a week that crosses into
     * a new year (Monday 28 December 2026 to Sunday 3 January 2027 is week 53 of 2026), and a day
     * whose week-year is ahead of its calendar year (Monday 30 December 2024 is in 2025-W01).
     */
    private val history = listOf(
        "2024-12-30T09:00", // Monday     2025-W01
        "2026-11-29T20:15", // Sunday     2026-W48
        "2026-11-30T08:00", // Monday     2026-W49
        "2026-11-30T21:30", // Monday     2026-W49
        "2026-12-01T07:45", // Tuesday    2026-W49, a new month
        "2026-12-06T23:59", // Sunday     2026-W49
        "2026-12-07T00:00", // Monday     2026-W50
        "2026-12-27T12:00", // Sunday     2026-W52
        "2026-12-28T12:00", // Monday     2026-W53
        "2026-12-31T23:59", // Thursday   2026-W53
        "2027-01-01T00:00", // Friday     2026-W53, a new year
        "2027-01-01T18:00", // Friday     2026-W53
        "2027-01-03T10:00", // Sunday     2026-W53
        "2027-01-04T10:00", // Monday     2027-W01
    ).map { attempt(at = localTime(it)) }

    @Test
    fun `keys for a day, a week and a month`() {
        val time = localTime("2026-12-08T10:00")

        assertEquals("2026-12-08", dayKey(time, STOCKHOLM))
        assertEquals("2026-W50", weekKey(time, STOCKHOLM))
        assertEquals("2026-12", monthKey(time, STOCKHOLM))
    }

    @Test
    fun `week numbers and months below 10 are written with two digits`() {
        val time = localTime("2026-02-03T10:00")

        assertEquals("2026-02-03", dayKey(time, STOCKHOLM))
        assertEquals("2026-W06", weekKey(time, STOCKHOLM))
        assertEquals("2026-02", monthKey(time, STOCKHOLM))
    }

    @Test
    fun `a week belongs to the year that holds most of its days`() {
        fun week(date: String) = weekKey(localTime("${date}T12:00"), STOCKHOLM)

        // 2024 ends on a Tuesday: its last two days are in week 1 of 2025.
        assertEquals("2024-W52", week("2024-12-29"))
        assertEquals("2025-W01", week("2024-12-30"))
        assertEquals("2025-W01", week("2024-12-31"))
        assertEquals("2025-W01", week("2025-01-01"))
        // 2026 has 53 weeks, and the first three days of 2027 are still in the last of them.
        assertEquals("2026-W52", week("2026-12-27"))
        assertEquals("2026-W53", week("2026-12-28"))
        assertEquals("2026-W53", week("2026-12-31"))
        assertEquals("2026-W53", week("2027-01-01"))
        assertEquals("2026-W53", week("2027-01-03"))
        assertEquals("2027-W01", week("2027-01-04"))
        // The same at the start of 2021.
        assertEquals("2020-W53", week("2021-01-03"))
        assertEquals("2021-W01", week("2021-01-04"))
    }

    @Test
    fun `a week that crosses into a new month keeps one week key and gets two month keys`() {
        val monday = localTime("2026-11-30T08:00")
        val tuesday = localTime("2026-12-01T07:45")

        assertEquals(weekKey(monday, STOCKHOLM), weekKey(tuesday, STOCKHOLM))
        assertEquals("2026-11", monthKey(monday, STOCKHOLM))
        assertEquals("2026-12", monthKey(tuesday, STOCKHOLM))
    }

    @Test
    fun `weeks start on Monday unless another first day is given`() {
        val saturday = localTime("2026-12-05T12:00")
        val sunday = localTime("2026-12-06T12:00")
        val monday = localTime("2026-12-07T12:00")

        assertEquals("2026-W49", weekKey(saturday, STOCKHOLM))
        assertEquals("2026-W49", weekKey(sunday, STOCKHOLM))
        assertEquals("2026-W50", weekKey(monday, STOCKHOLM))

        assertEquals("2026-W48", weekKey(saturday, STOCKHOLM, DayOfWeek.SUNDAY))
        assertEquals("2026-W49", weekKey(sunday, STOCKHOLM, DayOfWeek.SUNDAY))
        assertEquals("2026-W49", weekKey(monday, STOCKHOLM, DayOfWeek.SUNDAY))
    }

    @Test
    fun `the day changes at midnight in the given time zone`() {
        val lateEvening = instant("2026-12-08T23:30:00Z")

        assertEquals("2026-12-08", dayKey(lateEvening, UTC))
        assertEquals("2026-12-09", dayKey(lateEvening, STOCKHOLM)) // 00:30 on the 9th
        assertEquals("2026-12-08", dayKey(lateEvening, NEW_YORK)) // 18:30 on the 8th
        assertEquals("2026-12-09", dayKey(lateEvening, AUCKLAND)) // 12:30 on the 9th

        val midnight = localTime("2026-12-08T00:00")
        assertEquals("2026-12-08", dayKey(midnight, STOCKHOLM))
        assertEquals("2026-12-07", dayKey(midnight - 1, STOCKHOLM))
    }

    @Test
    fun `the week, the month and the year change at midnight in the given time zone`() {
        val sundayNightUtc = instant("2026-12-06T23:30:00Z")
        assertEquals("2026-W49", weekKey(sundayNightUtc, UTC))
        assertEquals("2026-W50", weekKey(sundayNightUtc, STOCKHOLM)) // already Monday

        val newYearsEveUtc = instant("2026-12-31T23:30:00Z")
        assertEquals("2026-12", monthKey(newYearsEveUtc, UTC))
        assertEquals("2027-01", monthKey(newYearsEveUtc, STOCKHOLM))
        assertEquals("2026-12-31", dayKey(newYearsEveUtc, UTC))
        assertEquals("2027-01-01", dayKey(newYearsEveUtc, STOCKHOLM))
        assertEquals("2026-W53", weekKey(newYearsEveUtc, UTC))
        assertEquals("2026-W53", weekKey(newYearsEveUtc, STOCKHOLM))

        val endOfNovemberNewYork = instant("2026-12-01T04:59:59Z") // 23:59:59 on 30 November
        assertEquals("2026-11", monthKey(endOfNovemberNewYork, NEW_YORK))
        assertEquals("2026-12", monthKey(endOfNovemberNewYork + 1000, NEW_YORK))
    }

    @Test
    fun `days are right around a change to and from summer time`() {
        // Stockholm goes from UTC+1 to UTC+2 on 29 March 2026, so that day is 23 hours long.
        assertEquals("2026-03-28", dayKey(instant("2026-03-28T22:59:59Z"), STOCKHOLM))
        assertEquals("2026-03-29", dayKey(instant("2026-03-28T23:00:00Z"), STOCKHOLM))
        assertEquals("2026-03-29", dayKey(instant("2026-03-29T21:59:59Z"), STOCKHOLM))
        assertEquals("2026-03-30", dayKey(instant("2026-03-29T22:00:00Z"), STOCKHOLM))
        // And back on 25 October 2026, a day of 25 hours.
        assertEquals("2026-10-24", dayKey(instant("2026-10-24T21:59:59Z"), STOCKHOLM))
        assertEquals("2026-10-25", dayKey(instant("2026-10-24T22:00:00Z"), STOCKHOLM))
        assertEquals("2026-10-25", dayKey(instant("2026-10-25T22:59:59Z"), STOCKHOLM))
        assertEquals("2026-10-26", dayKey(instant("2026-10-25T23:00:00Z"), STOCKHOLM))
    }

    @Test
    fun `the daily, weekly and monthly tables of a made-up history`() {
        val counts = periodCounts(history, STOCKHOLM)

        val daily = mapOf(
            "2024-12-30" to 1,
            "2026-11-29" to 1,
            "2026-11-30" to 2,
            "2026-12-01" to 1,
            "2026-12-06" to 1,
            "2026-12-07" to 1,
            "2026-12-27" to 1,
            "2026-12-28" to 1,
            "2026-12-31" to 1,
            "2027-01-01" to 2,
            "2027-01-03" to 1,
            "2027-01-04" to 1,
        )
        val weekly = mapOf(
            "2025-W01" to 1,
            "2026-W48" to 1,
            "2026-W49" to 4,
            "2026-W50" to 1,
            "2026-W52" to 1,
            "2026-W53" to 5,
            "2027-W01" to 1,
        )
        val monthly = mapOf("2024-12" to 1, "2026-11" to 3, "2026-12" to 6, "2027-01" to 4)
        assertEquals(daily, counts.daily)
        assertEquals(weekly, counts.weekly)
        assertEquals(monthly, counts.monthly)
        // Oldest first.
        assertEquals(daily.keys.toList(), counts.daily.keys.toList())
        assertEquals(weekly.keys.toList(), counts.weekly.keys.toList())
        assertEquals(monthly.keys.toList(), counts.monthly.keys.toList())
    }

    @Test
    fun `the tables do not depend on the order of the history`() {
        assertEquals(periodCounts(history, STOCKHOLM), periodCounts(history.reversed(), STOCKHOLM))
    }

    @Test
    fun `the same history gives other tables in another time zone`() {
        // In UTC the puzzle done at 00:00 on New Year's Day in Stockholm was done at 23:00 on New
        // Year's Eve, and the one done at 00:00 on Monday 7 December at 23:00 on Sunday.
        val counts = periodCounts(history, UTC)

        assertEquals(2, counts.daily["2026-12-31"])
        assertEquals(1, counts.daily["2027-01-01"])
        assertEquals(7, counts.monthly["2026-12"])
        assertEquals(3, counts.monthly["2027-01"])
        assertEquals(5, counts.weekly["2026-W49"])
        assertEquals(null, counts.weekly["2026-W50"])
        assertEquals(5, counts.weekly["2026-W53"])
    }

    @Test
    fun `completed, today, this week and this month`() {
        val now = localTime("2027-01-01T12:00")

        val counts = activityCounts(history, STOCKHOLM, now)

        // Today has the puzzle from just after midnight and the one from 18:00.
        assertEquals(ActivityCounts(completed = 14, today = 2, thisWeek = 5, thisMonth = 4), counts)
    }

    @Test
    fun `today, this week and this month follow the time zone`() {
        val now = localTime("2027-01-01T12:00")

        val counts = activityCounts(history, UTC, now)

        assertEquals(ActivityCounts(completed = 14, today = 1, thisWeek = 5, thisMonth = 3), counts)
    }

    @Test
    fun `the counts roll over at midnight`() {
        val mondayMidnight = localTime("2027-01-04T00:00")

        val before = activityCounts(history, STOCKHOLM, mondayMidnight - 1)
        val after = activityCounts(history, STOCKHOLM, mondayMidnight)

        assertEquals(ActivityCounts(completed = 14, today = 1, thisWeek = 5, thisMonth = 4), before)
        assertEquals(ActivityCounts(completed = 14, today = 1, thisWeek = 1, thisMonth = 4), after)
    }

    @Test
    fun `a day, week and month without puzzles count zero`() {
        val now = localTime("2026-06-15T12:00")

        val counts = activityCounts(history, STOCKHOLM, now)

        assertEquals(ActivityCounts(completed = 14, today = 0, thisWeek = 0, thisMonth = 0), counts)
    }

    @Test
    fun `an empty history gives zeros and empty tables`() {
        val now = localTime("2026-12-08T10:00")

        assertEquals(ActivityCounts(0, 0, 0, 0), activityCounts(emptyList(), STOCKHOLM, now))
        assertEquals(PeriodCounts(emptyMap(), emptyMap(), emptyMap()), periodCounts(emptyList(), STOCKHOLM))
    }

    @Test
    fun `review puzzles count as puzzles done unless they are left out`() {
        val now = localTime("2026-12-08T20:00")
        val withReviews = listOf(
            attempt(at = localTime("2026-12-08T09:00")),
            attempt(at = localTime("2026-12-08T09:05"), origin = PuzzleOrigin.THEME),
            attempt(at = localTime("2026-12-08T09:10"), origin = PuzzleOrigin.REVIEW),
            attempt(at = localTime("2026-12-07T09:00"), origin = PuzzleOrigin.REVIEW),
            attempt(at = localTime("2026-11-07T09:00"), origin = PuzzleOrigin.REVIEW),
        )

        assertEquals(
            ActivityCounts(completed = 5, today = 3, thisWeek = 4, thisMonth = 4),
            activityCounts(withReviews, STOCKHOLM, now),
        )
        assertEquals(
            ActivityCounts(completed = 2, today = 2, thisWeek = 2, thisMonth = 2),
            activityCounts(withReviews, STOCKHOLM, now, includeReviews = false),
        )
        assertEquals(mapOf("2026-11" to 1, "2026-12" to 4), periodCounts(withReviews, STOCKHOLM).monthly)
        assertEquals(mapOf("2026-12" to 2), periodCounts(withReviews, STOCKHOLM, includeReviews = false).monthly)
    }

    @Test
    fun `this week follows the first day of the week`() {
        val sundayAndMonday = listOf(
            attempt(at = localTime("2026-12-06T12:00")), // Sunday
            attempt(at = localTime("2026-12-07T12:00")), // Monday
        )
        val mondayEvening = localTime("2026-12-07T20:00")

        assertEquals(1, activityCounts(sundayAndMonday, STOCKHOLM, mondayEvening).thisWeek)
        assertEquals(2, activityCounts(sundayAndMonday, STOCKHOLM, mondayEvening, DayOfWeek.SUNDAY).thisWeek)
    }
}
