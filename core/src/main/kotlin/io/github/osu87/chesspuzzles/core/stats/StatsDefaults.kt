package io.github.osu87.chesspuzzles.core.stats

import java.time.DayOfWeek

/**
 * The choices behind the statistics, in one place so they are easy to change. Each is the default
 * of a parameter of the functions in this package, so a caller can also override it per call.
 *
 * "Decided" values are the owner's (see TODO.md). "Proposed" values are defaults the owner has not
 * confirmed.
 *
 * One rule has no switch because it is decided: streaks ignore review puzzles entirely (see
 * [streaks]).
 */
object StatsDefaults {
    /** Proposed: weeks are ISO weeks, which start on Monday. */
    val FIRST_DAY_OF_WEEK: DayOfWeek = DayOfWeek.MONDAY

    /** Decided: a theme's success rate is only shown once it has at least 10 attempts. */
    const val MIN_ATTEMPTS_PER_TAG = 10

    /** Proposed: review puzzles count as puzzles done (in total and per day, week and month). */
    const val COUNTS_INCLUDE_REVIEWS = true

    /** Proposed: review puzzles are left out of the success rates. */
    const val SUCCESS_RATES_INCLUDE_REVIEWS = false

    /** Proposed: review puzzles are left out of the average number of tries. */
    const val AVERAGE_TRIES_INCLUDES_REVIEWS = false

    /** Proposed: review puzzles are left out of the rating graph (they never change the rating). */
    const val RATING_GRAPH_INCLUDES_REVIEWS = false
}
