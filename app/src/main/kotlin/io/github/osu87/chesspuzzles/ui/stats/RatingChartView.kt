package io.github.osu87.chesspuzzles.ui.stats

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.osu87.chesspuzzles.R
import kotlin.math.roundToInt

/**
 * Draws [chart] with Compose Canvas: grid lines with rating labels on the left, puzzle counts
 * below, and the rating as a line (a dot while there is only one point). Colours come from the
 * Material theme, so it works in light and dark.
 */
@Composable
fun RatingChartView(chart: RatingChart, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val first = chart.points.firstOrNull()?.rating?.roundToInt() ?: chart.low
    val last = chart.points.lastOrNull()?.rating?.roundToInt() ?: chart.low
    val description = pluralStringResource(R.plurals.stats_graph_description, chart.lastPuzzle, chart.lastPuzzle, first, last)
    val ratingLabels = remember(chart, labelStyle) { chart.ratingTicks.map { measurer.measure(it.toString(), labelStyle) } }
    val puzzleLabels = remember(chart, labelStyle) { chart.puzzleTicks.map { measurer.measure(it.toString(), labelStyle) } }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(220.dp)
            .testTag(StatsTestTags.Graph)
            .semantics { contentDescription = description },
    ) {
        val gap = 6.dp.toPx()
        val left = (ratingLabels.maxOfOrNull { it.size.width } ?: 0) + gap
        val bottomLabelHeight = puzzleLabels.maxOfOrNull { it.size.height } ?: 0
        val top = (ratingLabels.firstOrNull()?.size?.height ?: 0) / 2f
        val plotBottom = size.height - bottomLabelHeight - gap
        val right = size.width - (puzzleLabels.lastOrNull()?.size?.width ?: 0) / 2f
        val plotWidth = (right - left).coerceAtLeast(1f)
        val plotHeight = (plotBottom - top).coerceAtLeast(1f)
        val span = (chart.high - chart.low).coerceAtLeast(1)

        fun x(puzzles: Int): Float =
            if (chart.lastPuzzle == 0) left + plotWidth / 2 else left + plotWidth * puzzles / chart.lastPuzzle

        fun y(rating: Double): Float = plotBottom - plotHeight * ((rating - chart.low) / span).toFloat()

        chart.ratingTicks.forEachIndexed { index, tick ->
            val lineY = y(tick.toDouble())
            drawLine(gridColor, Offset(left, lineY), Offset(right, lineY), strokeWidth = 1.dp.toPx())
            val label = ratingLabels[index]
            drawText(label, topLeft = Offset(left - gap - label.size.width, lineY - label.size.height / 2f))
        }
        chart.puzzleTicks.forEachIndexed { index, tick ->
            val label = puzzleLabels[index]
            val labelX = (x(tick) - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
            drawText(label, topLeft = Offset(labelX, plotBottom + gap))
        }

        val points = chart.points
        when (points.size) {
            0 -> Unit
            1 -> drawCircle(lineColor, radius = 4.dp.toPx(), center = Offset(x(points[0].puzzles), y(points[0].rating)))
            else -> {
                val path = Path()
                points.forEachIndexed { index, point ->
                    if (index == 0) path.moveTo(x(point.puzzles), y(point.rating)) else path.lineTo(x(point.puzzles), y(point.rating))
                }
                drawPath(path, lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                val end = points.last()
                drawCircle(lineColor, radius = 3.5.dp.toPx(), center = Offset(x(end.puzzles), y(end.rating)))
            }
        }
    }
}
