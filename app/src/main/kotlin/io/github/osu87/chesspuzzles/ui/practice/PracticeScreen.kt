package io.github.osu87.chesspuzzles.ui.practice

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.data.puzzles.TagKind
import java.text.NumberFormat

/** Test tags of the practice screen's parts. */
object PracticeTestTags {
    const val Search = "practice-search"
    const val ThemesTab = "practice-tab-themes"
    const val OpeningsTab = "practice-tab-openings"
    const val List = "practice-list"
    const val Loading = "practice-loading"
    const val NoResults = "practice-no-results"

    /** The row with this [PracticeRow.key]. */
    fun row(key: String) = "practice-row-$key"

    /** The button that opens or closes the family with this tag. */
    fun expand(familyTag: String) = "practice-expand-$familyTag"
}

/**
 * Practise by theme or opening: a search box over both, and below it either the search results or
 * two tabs, themes in their groups and openings by family (a family opens to show its variations).
 * Every row shows its puzzle count; choosing one calls [onChoose].
 */
@Composable
fun PracticeScreen(
    viewModel: PracticeViewModel,
    onChoose: (PracticeChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // One scroll position per list, so switching tabs doesn't lose either.
    val themeList = rememberLazyListState()
    val openingList = rememberLazyListState()
    val searchList = rememberLazyListState()

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            Text(
                stringResource(R.string.practice_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
            )
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                label = { Text(stringResource(R.string.practice_search)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                trailingIcon = if (state.query.isNotEmpty()) {
                    {
                        TextButton(onClick = { viewModel.setQuery("") }) {
                            Text(stringResource(R.string.practice_search_clear))
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag(PracticeTestTags.Search),
            )
            if (!state.searching) {
                PrimaryTabRow(selectedTabIndex = state.tab.ordinal) {
                    Tab(
                        selected = state.tab == PracticeTab.THEMES,
                        onClick = { viewModel.selectTab(PracticeTab.THEMES) },
                        text = { Text(stringResource(R.string.practice_tab_themes)) },
                        modifier = Modifier.testTag(PracticeTestTags.ThemesTab),
                    )
                    Tab(
                        selected = state.tab == PracticeTab.OPENINGS,
                        onClick = { viewModel.selectTab(PracticeTab.OPENINGS) },
                        text = { Text(stringResource(R.string.practice_tab_openings)) },
                        modifier = Modifier.testTag(PracticeTestTags.OpeningsTab),
                    )
                }
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.testTag(PracticeTestTags.Loading))
                }

                state.failed -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.practice_failed), color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = viewModel::retry) { Text(stringResource(R.string.home_retry)) }
                }

                state.searching && state.rows.isEmpty() -> Text(
                    stringResource(R.string.practice_no_results, state.query.trim()),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(24.dp).testTag(PracticeTestTags.NoResults),
                )

                else -> {
                    val listState = when {
                        state.searching -> searchList
                        state.tab == PracticeTab.THEMES -> themeList
                        else -> openingList
                    }
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().testTag(PracticeTestTags.List)) {
                        items(state.rows, key = { it.key }, contentType = { it::class }) { row ->
                            PracticeRowItem(row, onChoose, viewModel::toggleFamily)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PracticeRowItem(row: PracticeRow, onChoose: (PracticeChoice) -> Unit, onToggle: (String) -> Unit) {
    when (row) {
        is PracticeRow.GroupHeader -> Text(
            row.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)
                .semantics { heading() }
                .testTag(PracticeTestTags.row(row.key)),
        )

        is PracticeRow.ThemeRow -> ListItem(
            headlineContent = { Text(row.choice.name) },
            supportingContent = if (row.description.isNotEmpty()) {
                { Text(row.description) }
            } else {
                null
            },
            trailingContent = { PuzzleCount(row.choice.puzzleCount) },
            modifier = Modifier.clickable { onChoose(row.choice) }.testTag(PracticeTestTags.row(row.key)),
        )

        is PracticeRow.FamilyRow -> Column {
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                ListItem(
                    headlineContent = { Text(row.choice.name, style = MaterialTheme.typography.titleMedium) },
                    supportingContent = { PuzzleCount(row.choice.puzzleCount) },
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onChoose(row.choice) }
                        .testTag(PracticeTestTags.row(row.key)),
                )
                if (row.variationCount > 0) {
                    TextButton(
                        onClick = { onToggle(row.choice.tag.name) },
                        modifier = Modifier.padding(end = 8.dp).testTag(PracticeTestTags.expand(row.choice.tag.name)),
                    ) {
                        Text(
                            if (row.expanded) {
                                stringResource(R.string.practice_hide_variations)
                            } else {
                                pluralStringResource(R.plurals.practice_show_variations, row.variationCount, row.variationCount)
                            },
                        )
                    }
                }
            }
        }

        is PracticeRow.VariationRow -> ListItem(
            headlineContent = { Text(row.choice.shortName) },
            trailingContent = { PuzzleCount(row.choice.puzzleCount) },
            modifier = Modifier
                .clickable { onChoose(row.choice) }
                .padding(start = 24.dp)
                .testTag(PracticeTestTags.row(row.key)),
        )

        is PracticeRow.HitRow -> ListItem(
            headlineContent = { Text(row.choice.name) },
            supportingContent = {
                Text(
                    stringResource(
                        if (row.choice.tag.kind == TagKind.THEME) R.string.practice_kind_theme else R.string.practice_kind_opening,
                    ),
                )
            },
            trailingContent = { PuzzleCount(row.choice.puzzleCount) },
            modifier = Modifier.clickable { onChoose(row.choice) }.testTag(PracticeTestTags.row(row.key)),
        )
    }
}

@Composable
private fun PuzzleCount(count: Int) {
    Text(
        pluralStringResource(R.plurals.puzzle_count, count, NumberFormat.getIntegerInstance().format(count)),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
