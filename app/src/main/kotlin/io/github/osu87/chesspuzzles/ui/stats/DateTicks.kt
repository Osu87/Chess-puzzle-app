package io.github.osu87.chesspuzzles.ui.stats

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** How much of a date a label shows. */
enum class DateUnit {
    /** A day of a month, for example "8 Dec". */
    DAY,

    /** A month of a year, for example "Dec 2026". */
    MONTH,

    /** A year, for example "2026". */
    YEAR,
}

/**
 * One date label on the rating graph's date axis: the start of [date] in the phone's time zone,
 * at [atEpochMs], shown as a [unit]. [middle] marks the single label of a graph whose puzzles were
 * all done on one day: it goes in the middle, not at that day's midnight (which is off the axis).
 */
data class DateTick(val atEpochMs: Long, val date: LocalDate, val unit: DateUnit, val middle: Boolean = false)

/**
 * Writes [DateTick]s with a date pattern per [DateUnit], in [locale]. The app passes the phone's
 * own patterns (`DateFormat.getBestDateTimePattern`), so the labels follow the phone's language.
 */
class DateLabelFormat(
    locale: Locale,
    dayPattern: String = "d MMM",
    monthPattern: String = "MMM yyyy",
    yearPattern: String = "yyyy",
) {
    private val day = DateTimeFormatter.ofPattern(dayPattern, locale)
    private val month = DateTimeFormatter.ofPattern(monthPattern, locale)
    private val year = DateTimeFormatter.ofPattern(yearPattern, locale)

    fun format(tick: DateTick): String = when (tick.unit) {
        DateUnit.DAY -> day
        DateUnit.MONTH -> month
        DateUnit.YEAR -> year
    }.format(tick.date)

    /** One label of each kind, for measuring how wide the labels can get. */
    fun samples(): List<String> {
        val date = LocalDate.of(2026, 9, 28)
        return DateUnit.entries.map { format(DateTick(0, date, it)) }
    }
}

/** Picks round dates to label on a date axis. */
object DateTicks {

    /** A spacing of the labels: every [count] days, Mondays, months or years. */
    private sealed class Step(val unit: DateUnit) {
        abstract fun dates(from: LocalDate, to: LocalDate): Sequence<LocalDate>

        class Days(private val count: Int) : Step(DateUnit.DAY) {
            override fun dates(from: LocalDate, to: LocalDate) =
                generateSequence(from) { it.plusDays(1) }
                    .takeWhile { !it.isAfter(to) }
                    .filter { Math.floorMod(it.toEpochDay(), count.toLong()) == 0L }
        }

        class Weeks(private val count: Int) : Step(DateUnit.DAY) {
            override fun dates(from: LocalDate, to: LocalDate) =
                generateSequence(from.with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))) { it.plusWeeks(1) }
                    .takeWhile { !it.isAfter(to) }
                    // 1970-01-05 was a Monday: count weeks from it so alternate Mondays stay put.
                    .filter { Math.floorMod((it.toEpochDay() - 4) / 7, count.toLong()) == 0L }
        }

        class Months(private val count: Int) : Step(DateUnit.MONTH) {
            override fun dates(from: LocalDate, to: LocalDate) =
                generateSequence(from.withDayOfMonth(1).let { if (it.isBefore(from)) it.plusMonths(1) else it }) { it.plusMonths(1) }
                    .takeWhile { !it.isAfter(to) }
                    .filter { (it.monthValue - 1) % count == 0 }
        }

        class Years(private val count: Int) : Step(DateUnit.YEAR) {
            override fun dates(from: LocalDate, to: LocalDate) =
                generateSequence(from.withDayOfYear(1).let { if (it.isBefore(from)) it.plusYears(1) else it }) { it.plusYears(1) }
                    .takeWhile { !it.isAfter(to) }
                    .filter { Math.floorMod(it.year, count) == 0 }
        }
    }

    /** Finest first. */
    private val STEPS: List<Step> = listOf(
        Step.Days(1), Step.Days(2), Step.Days(3), Step.Weeks(1), Step.Weeks(2),
        Step.Months(1), Step.Months(2), Step.Months(3), Step.Months(6),
        Step.Years(1), Step.Years(2), Step.Years(5), Step.Years(10), Step.Years(25), Step.Years(50), Step.Years(100),
    )

    /**
     * The labels for an axis from [startMs] to [endMs] in [zone]: the finest spacing that gives
     * between 1 and [maxLabels] round dates whose midnight lies on the axis. When every time is on
     * one day there is no midnight on the axis: one label for that day, in the middle.
     */
    fun of(startMs: Long, endMs: Long, zone: ZoneId, maxLabels: Int): List<DateTick> {
        require(endMs >= startMs) { "endMs $endMs is before startMs $startMs" }
        val limit = maxLabels.coerceAtLeast(1)
        val from = Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate()
        val to = Instant.ofEpochMilli(endMs).atZone(zone).toLocalDate()
        fun ticks(step: Step) = step.dates(from, to)
            .map { DateTick(it.atStartOfDay(zone).toInstant().toEpochMilli(), it, step.unit) }
            .filter { it.atEpochMs in startMs..endMs }
        var tooFine: Step? = null
        for (step in STEPS) {
            // One more than the limit is enough to know a spacing is too fine.
            val some = ticks(step).take(limit + 1).toList()
            if (some.size in 1..limit) return some
            if (some.size > limit) tooFine = step
        }
        if (tooFine != null) {
            // No round spacing fits (an odd span): keep every few of the last that had too many.
            val all = ticks(tooFine).toList()
            val every = (all.size + limit - 1) / limit
            return all.filterIndexed { index, _ -> index % every == 0 }
        }
        return listOf(DateTick((startMs + endMs) / 2, from, DateUnit.DAY, middle = true))
    }
}

/** Keeps labels along an axis from overlapping. */
object AxisLabelFit {

    /**
     * Which labels to draw, left to right: each is centred on its x in [centres] and moved inside
     * [min]..[max], and is kept only if it starts at least [gap] after the last kept one ends.
     * Returns the indices kept.
     */
    fun keepApart(centres: List<Float>, widths: List<Float>, gap: Float, min: Float, max: Float): List<Int> {
        require(centres.size == widths.size)
        val kept = ArrayList<Int>()
        var lastEnd = Float.NEGATIVE_INFINITY
        for (index in centres.indices.sortedBy { centres[it] }) {
            val left = leftOf(centres[index], widths[index], min, max)
            if (left >= lastEnd + gap) {
                kept.add(index)
                lastEnd = left + widths[index]
            }
        }
        return kept
    }

    /** The left edge of a label [width] wide centred on [centre], moved inside [min]..[max]. */
    fun leftOf(centre: Float, width: Float, min: Float, max: Float): Float =
        (centre - width / 2).coerceAtMost(max - width).coerceAtLeast(min)
}
