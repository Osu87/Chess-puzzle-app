package io.github.osu87.chesspuzzles.ui.stats

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.data.settings.GraphAxis
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Draws [chart] with Compose Canvas: grid lines with rating labels on the left, puzzle counts or
 * dates below ([axis]), and the rating as a line (a dot while there is only one point). Dates are
 * written in the phone's language and time zone ([zone]), with as many labels as fit without
 * overlapping. Colours come from the Material theme, so it works in light and dark.
 */
@Composable
fun RatingChartView(
    chart: RatingChart,
    axis: GraphAxis,
    modifier: Modifier = Modifier,
    zone: ZoneId = remember { ZoneId.systemDefault() },
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val locale = LocalConfiguration.current.locales[0]
    val density = LocalDensity.current
    val first = chart.points.firstOrNull()?.rating?.roundToInt() ?: chart.low
    val last = chart.points.lastOrNull()?.rating?.roundToInt() ?: chart.low
    val description = pluralStringResource(R.plurals.stats_graph_description, chart.lastPuzzle, chart.lastPuzzle, first, last)
    val ratingLabels = remember(chart, labelStyle) { chart.ratingTicks.map { measurer.measure(it.toString(), labelStyle) } }
    val dateFormat = remember(locale) {
        DateLabelFormat(
            locale,
            dayPattern = DateFormat.getBestDateTimePattern(locale, "dMMM"),
            monthPattern = DateFormat.getBestDateTimePattern(locale, "MMMyyyy"),
            yearPattern = DateFormat.getBestDateTimePattern(locale, "yyyy"),
        )
    }

    val axisDescription = when (axis) {
        GraphAxis.Puzzles -> stringResource(R.string.stats_graph_axis_puzzles_description)
        GraphAxis.Dates -> {
            val from = chart.firstAtEpochMs
            val to = chart.lastAtEpochMs
            if (from == null || to == null) {
                stringResource(R.string.stats_graph_axis_dates_description_none)
            } else {
                val day = { ms: Long -> dateFormat.format(DateTick(ms, Instant.ofEpochMilli(ms).atZone(zone).toLocalDate(), DateUnit.DAY)) }
                stringResource(R.string.stats_graph_axis_dates_description, day(from), day(to))
            }
        }
    }
    // The right end of the plot leaves room for half a label, the same in both views.
    val rightMargin = remember(labelStyle) { measurer.measure("0000", labelStyle).size.width / 2f }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(220.dp)
            .testTag(StatsTestTags.Graph)
            .semantics {
                contentDescription = description
                stateDescription = axisDescription
            },
    ) {
        val gapPx = with(density) { 6.dp.toPx() }
        val widthPx = with(density) { maxWidth.toPx() }
        val left = (ratingLabels.maxOfOrNull { it.size.width } ?: 0) + gapPx
        val bottomLabels = remember(chart, axis, labelStyle, widthPx, dateFormat, zone) {
            val labels = when (axis) {
                GraphAxis.Puzzles -> chart.puzzleLabels()
                GraphAxis.Dates -> {
                    // As many dates as fit with room to spare: the widest kind of label sets it.
                    val widest = dateFormat.samples().maxOf { measurer.measure(it, labelStyle).size.width }
                    val maxLabels = ((widthPx - left) / (widest * 1.6f)).toInt().coerceIn(1, 6)
                    chart.dateLabels(zone, dateFormat, maxLabels)
                }
            }
            labels.map { it to measurer.measure(it.text, labelStyle) }
        }

        Canvas(Modifier.fillMaxWidth().height(220.dp)) {
            val gap = gapPx
            val bottomLabelHeight = bottomLabels.maxOfOrNull { it.second.size.height }
                ?: measurer.measure("0", labelStyle).size.height
            val top = (ratingLabels.firstOrNull()?.size?.height ?: 0) / 2f
            val plotBottom = size.height - bottomLabelHeight - gap
            val right = size.width - rightMargin
            val plotWidth = (right - left).coerceAtLeast(1f)
            val plotHeight = (plotBottom - top).coerceAtLeast(1f)
            val span = (chart.high - chart.low).coerceAtLeast(1)

            fun x(position: Float): Float = left + plotWidth * position
            fun y(rating: Double): Float = plotBottom - plotHeight * ((rating - chart.low) / span).toFloat()

            chart.ratingTicks.forEachIndexed { index, tick ->
                val lineY = y(tick.toDouble())
                drawLine(gridColor, Offset(left, lineY), Offset(right, lineY), strokeWidth = 1.dp.toPx())
                val label = ratingLabels[index]
                drawText(label, topLeft = Offset(left - gap - label.size.width, lineY - label.size.height / 2f))
            }
            val centres = bottomLabels.map { x(it.first.position) }
            val widths = bottomLabels.map { it.second.size.width.toFloat() }
            for (index in AxisLabelFit.keepApart(centres, widths, gap, 0f, size.width)) {
                val labelX = AxisLabelFit.leftOf(centres[index], widths[index], 0f, size.width)
                drawText(bottomLabels[index].second, topLeft = Offset(labelX, plotBottom + gap))
            }

            val points = chart.points
            fun at(point: ChartPoint) = Offset(x(chart.position(point, axis)), y(point.rating))
            when (points.size) {
                0 -> Unit
                1 -> drawCircle(lineColor, radius = 4.dp.toPx(), center = at(points[0]))
                else -> {
                    val path = Path()
                    points.forEachIndexed { index, point ->
                        val offset = at(point)
                        if (index == 0) path.moveTo(offset.x, offset.y) else path.lineTo(offset.x, offset.y)
                    }
                    drawPath(path, lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(lineColor, radius = 3.5.dp.toPx(), center = at(points.last()))
                }
            }
        }
    }
}
