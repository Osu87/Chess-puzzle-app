package io.github.osu87.chesspuzzles.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.core.stats.StatsDefaults
import io.github.osu87.chesspuzzles.data.settings.GraphAxis
import io.github.osu87.chesspuzzles.ui.RatingText
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Test tags of the statistics screen's parts. */
object StatsTestTags {
    const val Screen = "stats-screen"
    const val Empty = "stats-empty"
    const val Graph = "stats-graph"
    const val GraphCaption = "stats-graph-caption"
    fun graphAxis(axis: GraphAxis) = "stats-graph-axis-${axis.key}"
    const val Rating = "stats-rating"
    const val Completed = "stats-completed"
    const val Today = "stats-today"
    const val ThisWeek = "stats-this-week"
    const val ThisMonth = "stats-this-month"
    const val CurrentStreak = "stats-current-streak"
    const val LongestStreak = "stats-longest-streak"
    const val AverageTries = "stats-average-tries"
    const val Themes = "stats-themes"
    const val ThemesNone = "stats-themes-none"
    const val ShowAllThemes = "stats-show-all-themes"
    const val History = "stats-history"
}

/**
 * The statistics: the rating graph, puzzles done (in all, today, this week, this month), streaks
 * and tries per puzzle, the strongest and weakest themes with the full list a tap away, and the
 * recent days, weeks and months from the saved counts. A new player sees a short welcome instead.
 *
 * @param onPlay Starts a rated puzzle, from the empty state.
 * @param graphAxis What runs along the bottom of the rating graph; [onGraphAxis] saves a new choice.
 */
@Composable
fun StatsScreen(
    state: StatsUiState,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    graphAxis: GraphAxis = GraphAxis.Puzzles,
    onGraphAxis: (GraphAxis) -> Unit = {},
) {
    Scaffold(modifier = modifier.fillMaxSize().testTag(StatsTestTags.Screen)) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.stats_title), style = MaterialTheme.typography.headlineSmall)
            when (state) {
                StatsUiState.Loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                is StatsUiState.Ready -> if (state.summary.isEmpty) EmptyState(onPlay) else Summary(state.summary, graphAxis, onGraphAxis)
            }
        }
    }
}

@Composable
private fun EmptyState(onPlay: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp).testTag(StatsTestTags.Empty),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("♞", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.stats_empty_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.stats_empty),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onPlay) { Text(stringResource(R.string.stats_empty_play)) }
    }
}

@Composable
private fun Summary(summary: StatsSummary, graphAxis: GraphAxis, onGraphAxis: (GraphAxis) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Section(stringResource(R.string.stats_rating)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                RatingText.of(summary.rating),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag(StatsTestTags.Rating),
            )
            summary.highestRating?.let {
                Text(
                    stringResource(R.string.stats_highest, RatingText.points(it)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
        }
        GraphAxisPicker(graphAxis, onGraphAxis)
        RatingChartView(summary.chart, graphAxis)
        Text(
            stringResource(
                when (graphAxis) {
                    GraphAxis.Puzzles -> R.string.stats_graph_caption
                    GraphAxis.Dates -> R.string.stats_graph_caption_dates
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(StatsTestTags.GraphCaption),
        )
    }

    Section(stringResource(R.string.stats_activity)) {
        Row(Modifier.fillMaxWidth()) {
            Figure(stringResource(R.string.stats_completed), summary.activity.completed.toString(), StatsTestTags.Completed)
            Figure(stringResource(R.string.stats_today), summary.activity.today.toString(), StatsTestTags.Today)
            Figure(stringResource(R.string.stats_this_week), summary.activity.thisWeek.toString(), StatsTestTags.ThisWeek)
            Figure(stringResource(R.string.stats_this_month), summary.activity.thisMonth.toString(), StatsTestTags.ThisMonth)
        }
    }

    Section(stringResource(R.string.stats_streaks)) {
        Row(Modifier.fillMaxWidth()) {
            Figure(stringResource(R.string.stats_current_streak), summary.streaks.current.toString(), StatsTestTags.CurrentStreak)
            Figure(stringResource(R.string.stats_longest_streak), summary.streaks.longest.toString(), StatsTestTags.LongestStreak)
            Figure(
                stringResource(R.string.stats_average_tries),
                summary.averageTries?.let { String.format(locale, "%.2f", it) } ?: stringResource(R.string.stats_no_value),
                StatsTestTags.AverageTries,
            )
        }
        Explanation(stringResource(R.string.stats_streak_explanation))
    }

    Section(stringResource(R.string.stats_themes), Modifier.testTag(StatsTestTags.Themes)) {
        val minimum = StatsDefaults.MIN_ATTEMPTS_PER_TAG
        if (summary.themes.isEmpty()) {
            Text(
                pluralStringResource(R.plurals.stats_themes_none, minimum, minimum),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag(StatsTestTags.ThemesNone),
            )
        } else {
            var showAll by rememberSaveable { mutableStateOf(false) }
            Explanation(pluralStringResource(R.plurals.stats_themes_explanation, minimum, minimum))
            ThemeList(stringResource(R.string.stats_strongest), summary.strongest)
            if (summary.weakest.isNotEmpty()) ThemeList(stringResource(R.string.stats_weakest), summary.weakest)
            if (showAll) ThemeList(stringResource(R.string.stats_all_themes), summary.themes)
            TextButton(onClick = { showAll = !showAll }, modifier = Modifier.testTag(StatsTestTags.ShowAllThemes)) {
                Text(
                    if (showAll) {
                        stringResource(R.string.stats_hide_all_themes)
                    } else {
                        pluralStringResource(R.plurals.stats_show_all_themes, summary.themes.size, summary.themes.size)
                    },
                )
            }
        }
    }

    Section(stringResource(R.string.stats_history), Modifier.testTag(StatsTestTags.History)) {
        Explanation(stringResource(R.string.stats_last_days))
        DayBars(summary.lastDays)
        val weekFormat = remember(locale) { DateTimeFormatter.ofPattern("d MMM", locale) }
        val monthFormat = remember(locale) { DateTimeFormatter.ofPattern("MMMM yyyy", locale) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            PeriodTable(
                stringResource(R.string.stats_weeks),
                summary.lastWeeks.map { stringResource(R.string.stats_week_of, weekFormat.format(it.start)) to it.puzzles },
                Modifier.weight(1f),
            )
            PeriodTable(
                stringResource(R.string.stats_months),
                summary.lastMonths.map { monthFormat.format(it.start) to it.puzzles },
                Modifier.weight(1f),
            )
        }
    }
}

/** Puzzles or dates along the bottom of the rating graph. */
@Composable
private fun GraphAxisPicker(selected: GraphAxis, onPick: (GraphAxis) -> Unit) {
    val axes = listOf(
        GraphAxis.Puzzles to R.string.stats_graph_axis_puzzles,
        GraphAxis.Dates to R.string.stats_graph_axis_dates,
    )
    SingleChoiceSegmentedButtonRow(Modifier.padding(top = 8.dp)) {
        for ((index, entry) in axes.withIndex()) {
            val (axis, label) = entry
            SegmentedButton(
                selected = axis == selected,
                onClick = { onPick(axis) },
                shape = SegmentedButtonDefaults.itemShape(index, axes.size),
                modifier = Modifier.testTag(StatsTestTags.graphAxis(axis)),
            ) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun Section(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Explanation(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Figure(label: String, value: String, tag: String) {
    Column(
        Modifier.weight(1f).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag(tag),
        )
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ThemeList(title: String, themes: List<ThemeRate>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        for (theme in themes) ThemeRow(theme)
    }
}

@Composable
private fun ThemeRow(theme: ThemeRate) {
    val success = theme.success
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(theme.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.stats_theme_rate, (success.rate * 100).roundToInt(), success.wins, success.attempts),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(3.dp)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(success.rate.toFloat())
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
private fun DayBars(days: List<PeriodBar>) {
    val most = (days.maxOfOrNull { it.puzzles } ?: 0).coerceAtLeast(1)
    val barHeight = 72.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        for (day in days) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (day.puzzles > 0) day.puzzles.toString() else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Box(Modifier.height(barHeight).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(if (day.puzzles == 0) 2.dp else barHeight * (day.puzzles.toFloat() / most))
                            .background(
                                if (day.puzzles == 0) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.primary,
                                RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp),
                            ),
                    )
                }
                Text(day.start.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PeriodTable(title: String, rows: List<Pair<String, Int>>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        for ((label, puzzles) in rows) {
            Row(Modifier.fillMaxWidth()) {
                Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(puzzles.toString(), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
