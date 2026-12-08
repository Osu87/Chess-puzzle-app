package io.github.osu87.chesspuzzles.ui.review

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.data.progress.ReviewItem
import java.text.DateFormat
import java.util.Date

/** Test tags of the review list's parts. */
object ReviewTestTags {
    const val List = "review-list"
    const val Start = "review-start"
    const val Empty = "review-empty"

    /** The entry of the puzzle with this id. */
    fun entry(puzzleId: String) = "review-entry-$puzzleId"
}

/**
 * The puzzles failed and not solved since, the oldest failure first: when each was failed and its
 * rating. [onStart] reviews them all from the oldest; [onOpen] starts with the one tapped.
 *
 * @param items The list, or null while it is being read.
 * @param missing Ids of puzzles on the list that are not on the phone (their pack was deleted, or
 *   not downloaded again after a restore): shown as such, and can't be opened.
 */
@Composable
fun ReviewListScreen(
    items: List<ReviewItem>?,
    onStart: () -> Unit,
    onOpen: (ReviewItem) -> Unit,
    modifier: Modifier = Modifier,
    missing: Set<String> = emptySet(),
) {
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            Text(
                stringResource(R.string.review_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
            )
            Text(
                stringResource(R.string.review_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            when {
                items == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                items.isEmpty() -> Text(
                    stringResource(R.string.review_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(16.dp).testTag(ReviewTestTags.Empty),
                )

                else -> {
                    Button(
                        onClick = onStart,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag(ReviewTestTags.Start),
                    ) {
                        Text(pluralStringResource(R.plurals.review_start, items.size, items.size))
                    }
                    LazyColumn(Modifier.fillMaxSize().testTag(ReviewTestTags.List)) {
                        items(items, key = { it.puzzleId }) { item ->
                            val absent = item.puzzleId in missing
                            ListItem(
                                headlineContent = {
                                    Text(stringResource(R.string.review_failed_at, format.format(Date(item.lastFailedAtEpochMs))))
                                },
                                supportingContent = {
                                    Column {
                                        Text(
                                            if (item.timesFailed > 1) {
                                                pluralStringResource(R.plurals.review_rating_times, item.timesFailed, item.puzzleRating, item.timesFailed)
                                            } else {
                                                stringResource(R.string.review_rating, item.puzzleRating)
                                            },
                                        )
                                        if (absent) {
                                            Text(stringResource(R.string.review_missing), color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                },
                                modifier = Modifier.clickable(enabled = !absent) { onOpen(item) }.testTag(ReviewTestTags.entry(item.puzzleId)),
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}
