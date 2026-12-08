package io.github.osu87.chesspuzzles.ui.stats

import io.github.osu87.chesspuzzles.core.stats.RatingPoint
import io.github.osu87.chesspuzzles.data.settings.GraphAxis
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Where the rating graph's points and bottom labels go, by puzzles and by dates. */
class RatingChartAxisTest {

    private val zone = ZoneId.of("Europe/London")
    private val format = DateLabelFormat(Locale.US, dayPattern = "MMM d")

    private fun at(text: String, zone: ZoneId = this.zone): Long =
        LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    /** A rating graph with a puzzle at each of [times], 10 points up each time. */
    private fun chartAt(vararg times: Long): RatingChart =
        RatingCharts.of(listOf(RatingPoint(null, 1500.0)) + times.mapIndexed { i, t -> RatingPoint(t, 1510.0 + 10 * i) })

    private fun assertSensibleDates(chart: RatingChart, maxLabels: Int) {
        val labels = chart.dateLabels(zone, format, maxLabels)
        assertTrue(labels.size in 1..maxLabels, "$labels")
        assertEquals(labels.sortedBy { it.position }, labels)
        assertEquals(labels.map { it.text }.distinct(), labels.map { it.text }, "$labels")
        assertTrue(labels.all { it.position in 0f..1f }, "$labels")
    }

    @Test
    fun `by puzzles every puzzle gets the same room`() {
        val chart = chartAt(at("2026-12-01T10:00"), at("2026-12-01T10:05"), at("2026-12-08T10:00"), at("2026-12-08T10:01"))
        assertEquals(listOf(0f, 0.25f, 0.5f, 0.75f, 1f), chart.points.map { chart.position(it, GraphAxis.Puzzles) })
        assertEquals(listOf("0", "2", "4"), chart.puzzleLabels().map { it.text })
        assertEquals(listOf(0f, 0.5f, 1f), chart.puzzleLabels().map { it.position })
    }

    @Test
    fun `by dates each point sits at the time its puzzle was completed`() {
        val times = longArrayOf(at("2026-12-01T10:00"), at("2026-12-01T10:05"), at("2026-12-05T10:00"), at("2026-12-08T10:00"))
        val chart = chartAt(*times)
        val positions = chart.points.map { chart.position(it, GraphAxis.Dates) }
        // The starting rating sits at the first puzzle's time.
        assertEquals(times.first(), chart.points.first().atEpochMs)
        assertEquals(0f, positions[0])
        assertEquals(0f, positions[1])
        assertEquals(1f, positions.last())
        val span = (times.last() - times.first()).toFloat()
        for (i in times.indices) {
            assertEquals((times[i] - times.first()) / span, positions[i + 1], 1e-6f)
        }
    }

    @Test
    fun `before the first puzzle there are no dates and the start sits in the middle`() {
        val chart = RatingCharts.of(listOf(RatingPoint(null, 1500.0)))
        assertEquals(null, chart.firstAtEpochMs)
        assertEquals(emptyList(), chart.dateLabels(zone, format, 4))
        assertEquals(0.5f, chart.position(chart.points.single(), GraphAxis.Dates))
        assertEquals(0.5f, chart.position(chart.points.single(), GraphAxis.Puzzles))
    }

    @Test
    fun `one puzzle sits in the middle under its day`() {
        val chart = chartAt(at("2026-12-08T21:30"))
        assertEquals(listOf(0.5f, 0.5f), chart.points.map { chart.position(it, GraphAxis.Dates) })
        assertEquals(listOf(AxisLabel(0.5f, "Dec 8")), chart.dateLabels(zone, format, 4))
    }

    @Test
    fun `puzzles all on one day get one label for that day`() {
        val chart = chartAt(at("2026-12-08T09:00"), at("2026-12-08T13:00"), at("2026-12-08T17:00"))
        assertEquals(listOf(0f, 0f, 0.5f, 1f), chart.points.map { chart.position(it, GraphAxis.Dates) })
        assertEquals(listOf(AxisLabel(0.5f, "Dec 8")), chart.dateLabels(zone, format, 4))
    }

    @Test
    fun `a few days are labelled by day at midnight`() {
        val chart = chartAt(at("2026-12-06T12:00"), at("2026-12-08T12:00"))
        val labels = chart.dateLabels(zone, format, 4)
        assertEquals(listOf("Dec 7", "Dec 8"), labels.map { it.text })
        assertEquals(listOf(0.25f, 0.75f), labels.map { it.position })
    }

    @Test
    fun `four months are labelled by month`() {
        val chart = chartAt(at("2026-08-10T12:00"), at("2026-12-08T12:00"))
        assertEquals(listOf("Sep 2026", "Oct 2026", "Nov 2026", "Dec 2026"), chart.dateLabels(zone, format, 4).map { it.text })
        assertEquals(listOf("Sep 2026", "Nov 2026"), chart.dateLabels(zone, format, 2).map { it.text })
    }

    @Test
    fun `weeks are labelled on Mondays`() {
        val ticks = DateTicks.of(at("2026-11-02T12:00"), at("2026-12-08T12:00"), zone, 6)
        assertTrue(ticks.all { it.date.dayOfWeek == java.time.DayOfWeek.MONDAY }, "$ticks")
        assertEquals(DateUnit.DAY, ticks.first().unit)
    }

    @Test
    fun `years are labelled by year`() {
        val ticks = DateTicks.of(at("2019-05-01T12:00"), at("2026-12-08T12:00"), zone, 4)
        assertEquals(listOf(2020, 2022, 2024, 2026), ticks.map { it.date.year })
        assertTrue(ticks.all { it.unit == DateUnit.YEAR && it.date.dayOfYear == 1 })
        assertEquals("2024", format.format(ticks[2]))
    }

    @Test
    fun `labels sit at midnight in the phone's time zone`() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val start = at("2026-12-01T00:00", ZoneId.of("UTC"))
        val end = at("2026-12-03T00:00", ZoneId.of("UTC"))
        val inTokyo = DateTicks.of(start, end, tokyo, 4)
        assertEquals(listOf(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 3)), inTokyo.map { it.date })
        assertEquals(at("2026-12-02T00:00", tokyo), inTokyo.first().atEpochMs)
        // Across the clocks going forward the label is still at midnight.
        val spring = DateTicks.of(at("2026-03-28T12:00"), at("2026-03-30T12:00"), zone, 4)
        assertEquals(listOf(at("2026-03-29T00:00"), at("2026-03-30T00:00")), spring.map { it.atEpochMs })
    }

    @Test
    fun `any span gets between one and the most labels, in order and on the axis`() {
        val random = Random(8)
        val start = at("2020-01-01T00:00")
        repeat(2000) {
            val from = start + random.nextLong(0, 5L * 365 * 86_400_000)
            val length = when (random.nextInt(4)) {
                0 -> random.nextLong(0, 86_400_000)
                1 -> random.nextLong(0, 30L * 86_400_000)
                2 -> random.nextLong(0, 400L * 86_400_000)
                else -> random.nextLong(0, 30L * 365 * 86_400_000)
            }
            val maxLabels = random.nextInt(1, 7)
            assertSensibleDates(chartAt(from, from + length), maxLabels)
            val ticks = DateTicks.of(from, from + length, zone, maxLabels)
            assertTrue(ticks.all { it.middle || it.atEpochMs in from..from + length })
            assertTrue(ticks.all { it.middle || it.atEpochMs == it.date.atStartOfDay(zone).toInstant().toEpochMilli() })
        }
    }

    @Test
    fun `labels that would overlap are left out`() {
        // Three labels 40 wide on a 100 wide axis: the middle one would touch both.
        assertEquals(listOf(0, 2), AxisLabelFit.keepApart(listOf(0f, 50f, 100f), listOf(40f, 40f, 40f), 6f, 0f, 100f))
        assertEquals(listOf(0, 1, 2), AxisLabelFit.keepApart(listOf(0f, 100f, 200f), listOf(40f, 40f, 40f), 6f, 0f, 200f))
        // Labels at the ends are moved inside the axis.
        assertEquals(0f, AxisLabelFit.leftOf(0f, 40f, 0f, 200f))
        assertEquals(160f, AxisLabelFit.leftOf(200f, 40f, 0f, 200f))
        assertEquals(emptyList(), AxisLabelFit.keepApart(emptyList(), emptyList(), 6f, 0f, 100f))
    }

    @Test
    fun `date labels follow the locale`() {
        val tick = DateTick(0, LocalDate.of(2026, 12, 8), DateUnit.DAY)
        assertEquals("8 déc.", DateLabelFormat(Locale.FRANCE, dayPattern = "d MMM").format(tick))
        assertEquals("Dec 8", format.format(tick))
        assertEquals(3, format.samples().size)
        assertTrue(Instant.ofEpochMilli(at("2026-12-08T00:00")).atZone(zone).toLocalDate() == tick.date)
    }
}
