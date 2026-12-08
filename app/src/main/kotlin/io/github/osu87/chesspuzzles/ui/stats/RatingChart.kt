package io.github.osu87.chesspuzzles.ui.stats

import io.github.osu87.chesspuzzles.core.stats.RatingPoint
import io.github.osu87.chesspuzzles.data.settings.GraphAxis
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow

/**
 * One point to draw: the rating after [puzzles] puzzles (0 is the starting rating), reached at
 * [atEpochMs]. The starting rating has no time of its own: it takes the first puzzle's. Null only
 * while there are no puzzles at all.
 */
data class ChartPoint(val puzzles: Int, val rating: Double, val atEpochMs: Long?)

/** A label along the bottom: [position] from 0 (left end of the plot) to 1 (right end). */
data class AxisLabel(val position: Float, val text: String)

/**
 * The rating graph, ready to draw: the points (thinned to at most [RatingCharts.MAX_DRAWN_POINTS])
 * and both axes. The horizontal axis either counts puzzles, so the line never bunches up on busy
 * days, or runs through time ([GraphAxis]): [position] places a point for either.
 *
 * @property lastPuzzle The right end of the puzzle axis: the number of puzzles in the graph.
 * @property low The bottom of the vertical axis, a multiple of the tick step.
 * @property high The top of the vertical axis.
 * @property ratingTicks Where the horizontal grid lines and rating labels go, bottom first.
 * @property puzzleTicks Where the puzzle-count labels go, left first.
 */
data class RatingChart(
    val points: List<ChartPoint>,
    val lastPuzzle: Int,
    val low: Int,
    val high: Int,
    val ratingTicks: List<Int>,
    val puzzleTicks: List<Int>,
) {
    /** When the first puzzle was completed (the left end of the date axis), or null before any. */
    val firstAtEpochMs: Long? get() = points.firstOrNull()?.atEpochMs

    /** When the last puzzle was completed (the right end of the date axis), or null before any. */
    val lastAtEpochMs: Long? get() = points.lastOrNull()?.atEpochMs

    /**
     * Where [point] sits along the bottom, from 0 (left) to 1 (right). With nothing to spread out
     * (one point, or every puzzle at the same moment) the points sit in the middle.
     */
    fun position(point: ChartPoint, axis: GraphAxis): Float = when (axis) {
        GraphAxis.Puzzles -> if (lastPuzzle == 0) 0.5f else point.puzzles.toFloat() / lastPuzzle
        GraphAxis.Dates -> timePosition(point.atEpochMs)
    }

    /** Where the time [atEpochMs] sits along the date axis, from 0 to 1. */
    fun timePosition(atEpochMs: Long?): Float {
        val first = firstAtEpochMs
        val last = lastAtEpochMs
        if (atEpochMs == null || first == null || last == null || last <= first) return 0.5f
        return ((atEpochMs - first).toDouble() / (last - first)).toFloat().coerceIn(0f, 1f)
    }

    /** The puzzle-count labels along the bottom. */
    fun puzzleLabels(): List<AxisLabel> =
        puzzleTicks.map { AxisLabel(position(ChartPoint(it, 0.0, null), GraphAxis.Puzzles), it.toString()) }

    /**
     * The date labels along the bottom: at most [maxLabels] round dates (days, Mondays, first days
     * of months or years) in [zone], written by [format]. Empty before the first puzzle; one label
     * in the middle when every puzzle is on the same day.
     */
    fun dateLabels(zone: java.time.ZoneId, format: DateLabelFormat, maxLabels: Int): List<AxisLabel> {
        val first = firstAtEpochMs ?: return emptyList()
        val last = lastAtEpochMs ?: return emptyList()
        return DateTicks.of(first, last, zone, maxLabels).map { tick ->
            AxisLabel(if (tick.middle) 0.5f else timePosition(tick.atEpochMs), format.format(tick))
        }
    }
}

/** Turns the series from `core.stats.ratingGraph` into a [RatingChart]. */
object RatingCharts {

    /** More points than this can't be told apart on a phone; drawing them only costs time. */
    const val MAX_DRAWN_POINTS = 400

    /** The vertical axis spans at least this many rating points, so small wobbles stay small. */
    const val MIN_RATING_SPAN = 100

    fun of(graph: List<RatingPoint>, maxPoints: Int = MAX_DRAWN_POINTS): RatingChart {
        // The starting rating has no time: it sits at the first puzzle's.
        val firstTime = graph.getOrNull(1)?.atEpochMs
        val points = graph.mapIndexed { index, point -> ChartPoint(index, point.rating, point.atEpochMs ?: firstTime) }
        val lastPuzzle = max(0, points.size - 1)
        val (low, high, step) = ratingAxis(points.minOfOrNull { it.rating }, points.maxOfOrNull { it.rating })
        return RatingChart(
            points = thin(points, maxPoints),
            lastPuzzle = lastPuzzle,
            low = low,
            high = high,
            ratingTicks = (low..high step step).toList(),
            puzzleTicks = puzzleTicks(lastPuzzle),
        )
    }

    /**
     * At most about [maxPoints] of [points], in order, keeping the first and the last and the
     * highest and lowest of each stretch, so peaks and dips stay visible.
     */
    fun thin(points: List<ChartPoint>, maxPoints: Int = MAX_DRAWN_POINTS): List<ChartPoint> {
        require(maxPoints >= 4) { "maxPoints must be at least 4, was $maxPoints" }
        if (points.size <= maxPoints) return points
        val buckets = (maxPoints - 2) / 2
        val inner = points.subList(1, points.size - 1)
        val kept = ArrayList<ChartPoint>(maxPoints)
        kept.add(points.first())
        for (bucket in 0 until buckets) {
            val from = bucket * inner.size / buckets
            val to = (bucket + 1) * inner.size / buckets
            if (from >= to) continue
            val slice = inner.subList(from, to)
            val lowest = slice.minBy { it.rating }
            val highest = slice.maxBy { it.rating }
            if (lowest === highest) {
                kept.add(lowest)
            } else if (lowest.puzzles < highest.puzzles) {
                kept.add(lowest); kept.add(highest)
            } else {
                kept.add(highest); kept.add(lowest)
            }
        }
        kept.add(points.last())
        return kept
    }

    /**
     * The vertical axis for ratings from [min] to [max]: (low, high, step), with low and high on
     * multiples of a round step (10, 20, 25, 50, 100, ...) and at least [MIN_RATING_SPAN] apart.
     */
    fun ratingAxis(min: Double?, max: Double?): Triple<Int, Int, Int> {
        var bottom = min ?: 1500.0
        var top = max ?: bottom
        if (top - bottom < MIN_RATING_SPAN) {
            val middle = (top + bottom) / 2
            bottom = middle - MIN_RATING_SPAN / 2.0
            top = middle + MIN_RATING_SPAN / 2.0
        }
        val step = niceStep((top - bottom) / 4)
        val low = (floor(bottom / step) * step).toInt()
        val high = (ceil(top / step) * step).toInt()
        return Triple(low, high, step)
    }

    /** Puzzle counts to label, from 0 to [lastPuzzle] in round steps. */
    fun puzzleTicks(lastPuzzle: Int): List<Int> {
        if (lastPuzzle <= 0) return listOf(0)
        val step = max(1, niceStep(lastPuzzle / 3.0))
        val ticks = (0..lastPuzzle step step).toMutableList()
        // The last label shows the total, unless a round one is already close to it.
        if (lastPuzzle - ticks.last() > step / 2) ticks.add(lastPuzzle) else ticks[ticks.lastIndex] = lastPuzzle
        if (ticks.size >= 2 && ticks[ticks.lastIndex] == ticks[ticks.lastIndex - 1]) ticks.removeAt(ticks.lastIndex)
        return ticks
    }

    /** The smallest of 1, 2, 2.5, 5 × 10ⁿ that is at least [rough], as a whole number ≥ 1. */
    fun niceStep(rough: Double): Int {
        if (rough <= 1) return 1
        var magnitude = 10.0.pow(floor(kotlin.math.log10(rough)))
        while (true) {
            for (factor in doubleArrayOf(1.0, 2.0, 2.5, 5.0)) {
                val step = factor * magnitude
                if (step >= rough && step == floor(step)) return step.toInt()
            }
            magnitude *= 10
        }
    }
}
