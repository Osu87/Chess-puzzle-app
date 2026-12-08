package io.github.osu87.chesspuzzles.core.stats

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.TreeMap

/**
 * How many puzzles the player has done.
 *
 * @property completed All puzzles done so far.
 * @property today Puzzles done on the calendar day that contains "now".
 * @property thisWeek Puzzles done in the week that contains "now".
 * @property thisMonth Puzzles done in the calendar month that contains "now".
 */
data class ActivityCounts(
    val completed: Int,
    val today: Int,
    val thisWeek: Int,
    val thisMonth: Int,
)

/**
 * Puzzles done per day, per week and per month, as tables the app can save.
 *
 * Each table maps a period's key to the number of puzzles done in it, oldest period first. A
 * period without puzzles has no row. The keys are plain text that never depends on the phone's
 * language, and they sort in time order as text:
 *
 * - [daily]: `2026-12-08`
 * - [weekly]: `2026-W50`, week 50 of the week-year 2026. A week belongs to the year that holds
 *   most of its days, so the year can differ from the calendar year around New Year:
 *   Monday 2024-12-30 is in `2025-W01` and Friday 2027-01-01 is in `2026-W53`.
 * - [monthly]: `2026-12`
 */
data class PeriodCounts(
    val daily: Map<String, Int>,
    val weekly: Map<String, Int>,
    val monthly: Map<String, Int>,
)

/** The [PeriodCounts.daily] key of the day that contains [epochMs] in [zone], such as `2026-12-08`. */
fun dayKey(epochMs: Long, zone: ZoneId): String = localDate(epochMs, zone).toString()

/**
 * The [PeriodCounts.weekly] key of the week that contains [epochMs] in [zone], such as `2026-W50`.
 *
 * With [firstDayOfWeek] Monday these are ISO 8601 weeks. With another first day the same rule is
 * used (week 1 is the first week with at least four days in the year), counted from that day, and
 * the keys are not comparable with keys made for a different first day.
 */
fun weekKey(
    epochMs: Long,
    zone: ZoneId,
    firstDayOfWeek: DayOfWeek = StatsDefaults.FIRST_DAY_OF_WEEK,
): String {
    val date = localDate(epochMs, zone)
    val weeks = WeekFields.of(firstDayOfWeek, MIN_DAYS_IN_FIRST_WEEK)
    val year = date.get(weeks.weekBasedYear()).toString().padStart(4, '0')
    val week = date.get(weeks.weekOfWeekBasedYear()).toString().padStart(2, '0')
    return "$year-W$week"
}

/** The [PeriodCounts.monthly] key of the month that contains [epochMs] in [zone], such as `2026-12`. */
fun monthKey(epochMs: Long, zone: ZoneId): String = YearMonth.from(localDate(epochMs, zone)).toString()

/**
 * Counts the puzzles done in each day, week and month.
 *
 * @param attempts The attempt history, in any order.
 * @param zone The time zone that decides where a day ends: normally the phone's.
 * @param firstDayOfWeek The day a week starts on.
 * @param includeReviews Whether review puzzles count.
 */
fun periodCounts(
    attempts: List<PuzzleAttempt>,
    zone: ZoneId,
    firstDayOfWeek: DayOfWeek = StatsDefaults.FIRST_DAY_OF_WEEK,
    includeReviews: Boolean = StatsDefaults.COUNTS_INCLUDE_REVIEWS,
): PeriodCounts {
    val daily = TreeMap<String, Int>()
    val weekly = TreeMap<String, Int>()
    val monthly = TreeMap<String, Int>()
    for (attempt in attempts.counted(includeReviews)) {
        val time = attempt.completedAtEpochMs
        daily.addOne(dayKey(time, zone))
        weekly.addOne(weekKey(time, zone, firstDayOfWeek))
        monthly.addOne(monthKey(time, zone))
    }
    return PeriodCounts(daily, weekly, monthly)
}

private fun MutableMap<String, Int>.addOne(key: String) {
    this[key] = (this[key] ?: 0) + 1
}

/**
 * The number of puzzles completed, and how many of them today, this week and this month.
 *
 * @param attempts The attempt history, in any order.
 * @param zone The time zone that decides where a day ends: normally the phone's.
 * @param nowEpochMs The current time, Unix time in milliseconds. It is a parameter so that this
 *   function never reads the clock.
 * @param firstDayOfWeek The day a week starts on.
 * @param includeReviews Whether review puzzles count.
 */
fun activityCounts(
    attempts: List<PuzzleAttempt>,
    zone: ZoneId,
    nowEpochMs: Long,
    firstDayOfWeek: DayOfWeek = StatsDefaults.FIRST_DAY_OF_WEEK,
    includeReviews: Boolean = StatsDefaults.COUNTS_INCLUDE_REVIEWS,
): ActivityCounts {
    val counts = periodCounts(attempts, zone, firstDayOfWeek, includeReviews)
    return ActivityCounts(
        completed = attempts.counted(includeReviews).size,
        today = counts.daily[dayKey(nowEpochMs, zone)] ?: 0,
        thisWeek = counts.weekly[weekKey(nowEpochMs, zone, firstDayOfWeek)] ?: 0,
        thisMonth = counts.monthly[monthKey(nowEpochMs, zone)] ?: 0,
    )
}

/** ISO 8601: week 1 is the first week with at least four of its days in the new year. */
private const val MIN_DAYS_IN_FIRST_WEEK = 4

private fun localDate(epochMs: Long, zone: ZoneId): LocalDate =
    Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

/** These attempts, without the review puzzles unless [includeReviews]. */
internal fun List<PuzzleAttempt>.counted(includeReviews: Boolean): List<PuzzleAttempt> =
    if (includeReviews) this else filter { it.origin != PuzzleOrigin.REVIEW }
