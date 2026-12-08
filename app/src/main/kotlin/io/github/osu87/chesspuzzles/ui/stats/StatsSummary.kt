package io.github.osu87.chesspuzzles.ui.stats

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.core.stats.ActivityCounts
import io.github.osu87.chesspuzzles.core.stats.PeriodCounts
import io.github.osu87.chesspuzzles.core.stats.StatsDefaults
import io.github.osu87.chesspuzzles.core.stats.Streaks
import io.github.osu87.chesspuzzles.core.stats.SuccessOrder
import io.github.osu87.chesspuzzles.core.stats.TagKind
import io.github.osu87.chesspuzzles.core.stats.TagSuccess
import io.github.osu87.chesspuzzles.core.stats.activityCounts
import io.github.osu87.chesspuzzles.core.stats.averageTries
import io.github.osu87.chesspuzzles.core.stats.monthKey
import io.github.osu87.chesspuzzles.core.stats.ratingGraph
import io.github.osu87.chesspuzzles.core.stats.streaks
import io.github.osu87.chesspuzzles.core.stats.successRates
import io.github.osu87.chesspuzzles.core.stats.weekKey
import io.github.osu87.chesspuzzles.core.themes.ThemeCatalogue
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** A theme's success rate with the name to show. */
data class ThemeRate(val name: String, val success: TagSuccess)

/** One period of the saved counts: [start] is its first day. */
data class PeriodBar(val start: LocalDate, val puzzles: Int)

/**
 * Everything the statistics screen shows, computed from the attempts by the `core.stats`
 * functions with their [StatsDefaults], plus the saved counts for the recent-history part.
 *
 * @property chart The rating graph (reviews left out; they never change the rating).
 * @property highestRating The highest rating after any puzzle, or null before the first.
 * @property themes Every theme with at least [StatsDefaults.MIN_ATTEMPTS_PER_TAG] puzzles,
 *   strongest first.
 * @property strongest The best few of [themes]; [weakest] the worst few, worst first. They never
 *   share a theme.
 * @property lastDays The last [DAYS_SHOWN] days, oldest first, from the saved daily counts.
 * @property lastWeeks The last [WEEKS_SHOWN] weeks, newest first, from the saved weekly counts.
 * @property lastMonths The last [MONTHS_SHOWN] months, newest first, from the saved monthly counts.
 */
data class StatsSummary(
    val activity: ActivityCounts,
    val streaks: Streaks,
    val averageTries: Double?,
    val rating: PlayerRating,
    val highestRating: Double?,
    val chart: RatingChart,
    val themes: List<ThemeRate>,
    val strongest: List<ThemeRate>,
    val weakest: List<ThemeRate>,
    val lastDays: List<PeriodBar>,
    val lastWeeks: List<PeriodBar>,
    val lastMonths: List<PeriodBar>,
) {
    /** A new player: nothing done yet. */
    val isEmpty: Boolean get() = activity.completed == 0

    companion object {
        const val DAYS_SHOWN = 14
        const val WEEKS_SHOWN = 4
        const val MONTHS_SHOWN = 6

        /** How many themes each of [strongest] and [weakest] shows at most. */
        const val THEMES_EACH_WAY = 3

        /**
         * The summary of [attempts] (any order) for a player now rated [rating], at [nowEpochMs] in
         * [zone]. Heavy for a long history: call it off the main thread.
         */
        fun of(
            attempts: List<PuzzleAttempt>,
            saved: PeriodCounts,
            rating: PlayerRating,
            zone: ZoneId,
            nowEpochMs: Long,
        ): StatsSummary {
            val graph = ratingGraph(attempts)
            val themes = successRates(attempts, TagKind.THEMES, SuccessOrder.STRONGEST_FIRST)
                .map { ThemeRate(ThemeCatalogue.theme(it.tag).name, it) }
            val strongestCount = minOf(THEMES_EACH_WAY, (themes.size + 1) / 2)
            val weakestCount = minOf(THEMES_EACH_WAY, themes.size / 2)
            val today = Instant.ofEpochMilli(nowEpochMs).atZone(zone).toLocalDate()
            return StatsSummary(
                activity = activityCounts(attempts, zone, nowEpochMs),
                streaks = streaks(attempts),
                averageTries = averageTries(attempts),
                rating = rating,
                highestRating = graph.drop(1).maxOfOrNull { it.rating },
                chart = RatingCharts.of(graph),
                themes = themes,
                strongest = themes.take(strongestCount),
                weakest = themes.asReversed().take(weakestCount),
                lastDays = (DAYS_SHOWN - 1 downTo 0).map { back ->
                    val day = today.minusDays(back.toLong())
                    PeriodBar(day, saved.daily[day.toString()] ?: 0)
                },
                lastWeeks = (0 until WEEKS_SHOWN).map { back ->
                    val start = today.with(TemporalAdjusters.previousOrSame(StatsDefaults.FIRST_DAY_OF_WEEK))
                        .minusWeeks(back.toLong())
                    PeriodBar(start, saved.weekly[weekKey(noonOf(start, zone), zone)] ?: 0)
                },
                lastMonths = (0 until MONTHS_SHOWN).map { back ->
                    val month = YearMonth.from(today).minusMonths(back.toLong())
                    val start = month.atDay(1)
                    PeriodBar(start, saved.monthly[monthKey(noonOf(start, zone), zone)] ?: 0)
                },
            )
        }

        /** Noon of [day]: safely inside it whatever daylight saving does. */
        private fun noonOf(day: LocalDate, zone: ZoneId): Long =
            day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    }
}
