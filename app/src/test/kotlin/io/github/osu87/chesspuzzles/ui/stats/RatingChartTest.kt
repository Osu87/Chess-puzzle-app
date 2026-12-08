package io.github.osu87.chesspuzzles.ui.stats

import io.github.osu87.chesspuzzles.core.stats.RatingPoint
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RatingChartTest {

    private fun graph(vararg ratings: Double) = ratings.mapIndexed { i, r -> RatingPoint(if (i == 0) null else i * 1000L, r) }

    /** The point [graph] gives after [puzzles] puzzles: the start takes the first puzzle's time. */
    private fun point(puzzles: Int, rating: Double) = ChartPoint(puzzles, rating, maxOf(1, puzzles) * 1000L)

    private fun assertSensible(chart: RatingChart) {
        assertTrue(chart.high - chart.low >= RatingCharts.MIN_RATING_SPAN, "$chart")
        assertTrue(chart.points.all { it.rating >= chart.low && it.rating <= chart.high }, "$chart")
        assertEquals(chart.low, chart.ratingTicks.first())
        assertEquals(chart.high, chart.ratingTicks.last())
        assertTrue(chart.ratingTicks.size in 3..7, "${chart.ratingTicks}")
        assertEquals(0, chart.puzzleTicks.first())
        assertEquals(chart.lastPuzzle, chart.puzzleTicks.last())
        assertEquals(chart.puzzleTicks.sorted().distinct(), chart.puzzleTicks)
    }

    @Test
    fun noPointsStillGivesAnAxis() {
        val chart = RatingCharts.of(emptyList())
        assertEquals(emptyList(), chart.points)
        assertEquals(0, chart.lastPuzzle)
        assertSensible(chart)
    }

    @Test
    fun onePointIsCentredInAHundredPointRange() {
        val chart = RatingCharts.of(graph(1500.0))
        assertEquals(listOf(ChartPoint(0, 1500.0, null)), chart.points)
        assertEquals(listOf(0), chart.puzzleTicks)
        assertEquals(1450, chart.low)
        assertEquals(1550, chart.high)
        assertSensible(chart)
    }

    @Test
    fun twoPoints() {
        val chart = RatingCharts.of(graph(1500.0, 1689.4))
        assertEquals(2, chart.points.size)
        assertEquals(listOf(0, 1), chart.puzzleTicks)
        assertSensible(chart)
        assertEquals(1500, chart.low)
        assertEquals(1700, chart.high)
    }

    @Test
    fun severalThousandPointsAreThinnedButKeepTheEndsAndExtremes() {
        val ratings = DoubleArray(5000) { 1500 + 300 * sin(it / 300.0) + (it % 7) }
        ratings[2345] = 2100.0 // a spike
        ratings[3456] = 1000.0 // a dip
        val chart = RatingCharts.of(graph(*ratings))
        assertTrue(chart.points.size <= RatingCharts.MAX_DRAWN_POINTS, "${chart.points.size}")
        assertEquals(point(0, ratings.first()), chart.points.first())
        assertEquals(point(4999, ratings.last()), chart.points.last())
        assertTrue(point(2345, 2100.0) in chart.points)
        assertTrue(point(3456, 1000.0) in chart.points)
        assertEquals(chart.points.sortedBy { it.puzzles }, chart.points)
        assertEquals(4999, chart.lastPuzzle)
        assertEquals(1000, chart.low)
        assertTrue(chart.high >= 2100)
        assertSensible(chart)
    }

    @Test
    fun stepsAreRound() {
        assertEquals(1, RatingCharts.niceStep(0.3))
        assertEquals(25, RatingCharts.niceStep(21.0))
        assertEquals(50, RatingCharts.niceStep(47.5))
        assertEquals(100, RatingCharts.niceStep(51.0))
        assertEquals(500, RatingCharts.niceStep(260.0))
        assertEquals(5, RatingCharts.niceStep(2.4))
        assertEquals(listOf(0, 100, 210), RatingCharts.puzzleTicks(210))
        assertEquals(listOf(0, 200, 312), RatingCharts.puzzleTicks(312))
        for (last in 1..3000) assertEquals(last, RatingCharts.puzzleTicks(last).last())
    }
}
