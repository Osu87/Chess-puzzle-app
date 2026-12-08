package io.github.osu87.chesspuzzles.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.ui.RatingText
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleDatabaseProvider

/** Test tags of the home screen's parts. */
object HomeTestTags {
    const val Play = "home-play"
    const val Settings = "home-settings"
    const val Preparing = "home-preparing"
    const val Rating = "home-rating"
    const val Practice = "home-practice"
    const val Review = "home-review"
    const val Statistics = "home-statistics"
}

/**
 * The first screen: the app's name, the player's rating, and the ways to play: rated puzzles
 * (the main button), themes and openings, and the review of failed puzzles with how many are
 * waiting. While the first launch copies the puzzles it says so instead. Statistics and
 * Settings are always there once [home] is read.
 *
 * Only the app's name is shown until [home] is read (a few milliseconds), and then everything at
 * once: if the rating and the review button arrived one by one, the buttons below them would jump
 * just as the player (or a test) taps one.
 *
 * @param home The rating and review count, or null while they are being read.
 */
@Composable
fun HomeScreen(
    databaseStatus: PuzzleDatabaseProvider.Status,
    home: HomeData?,
    onPlay: () -> Unit,
    onPractice: () -> Unit,
    onReview: () -> Unit,
    onStatistics: () -> Unit,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center,
            )
            if (home == null) return@Column
            val reviewCount = home.reviewCount
            RatingBlock(home.rating)
            val buttonModifier = Modifier.widthIn(max = 320.dp).fillMaxWidth()
            when (databaseStatus) {
                PuzzleDatabaseProvider.Status.Preparing -> Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag(HomeTestTags.Preparing),
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text(stringResource(R.string.home_preparing), style = MaterialTheme.typography.bodyLarge)
                }

                is PuzzleDatabaseProvider.Status.Failed -> {
                    Text(
                        stringResource(R.string.home_prepare_failed),
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButton(onClick = onRetry, modifier = buttonModifier) {
                        Text(stringResource(R.string.home_retry))
                    }
                }

                is PuzzleDatabaseProvider.Status.Ready -> Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Button(
                        onClick = onPlay,
                        modifier = buttonModifier.heightIn(min = 64.dp).testTag(HomeTestTags.Play),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.home_play), style = MaterialTheme.typography.titleLarge)
                            Text(stringResource(R.string.home_play_hint), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    FilledTonalButton(
                        onClick = onPractice,
                        modifier = buttonModifier.heightIn(min = 56.dp).testTag(HomeTestTags.Practice),
                    ) {
                        Text(stringResource(R.string.home_practice), style = MaterialTheme.typography.titleMedium)
                    }
                    if (reviewCount != null) {
                        OutlinedButton(
                            onClick = onReview,
                            modifier = buttonModifier.heightIn(min = 56.dp).testTag(HomeTestTags.Review),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stringResource(R.string.home_review), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (reviewCount == 0) {
                                        stringResource(R.string.home_review_none)
                                    } else {
                                        pluralStringResource(R.plurals.home_review_waiting, reviewCount, reviewCount)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = onStatistics,
                modifier = buttonModifier.heightIn(min = 56.dp).testTag(HomeTestTags.Statistics),
            ) {
                Text(stringResource(R.string.home_statistics), style = MaterialTheme.typography.titleMedium)
            }
            TextButton(onClick = onSettings, modifier = Modifier.testTag(HomeTestTags.Settings)) {
                Text(stringResource(R.string.settings_title))
            }
        }
    }
}

/**
 * What Home shows besides the buttons, read from the progress database and the settings.
 *
 * @property reviewCount How many puzzles wait on the review list, or null to show no review
 *   button at all (reviews are switched off).
 */
data class HomeData(val rating: PlayerRating, val reviewCount: Int?)

@Composable
private fun RatingBlock(rating: PlayerRating) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.testTag(HomeTestTags.Rating).semantics(mergeDescendants = true) {},
    ) {
        Text(
            stringResource(R.string.home_rating_label),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            RatingText.of(rating),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        if (RatingText.isProvisional(rating)) {
            Text(
                stringResource(R.string.home_rating_provisional),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
