package io.github.osu87.chesspuzzles.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
}

/**
 * The first screen: the app's name, the player's rating and a Play button. While the first launch
 * copies the puzzles it says so instead of Play. Later milestones add themes, review and
 * statistics here.
 *
 * @param rating The player's rating, or null while it is being read.
 */
@Composable
fun HomeScreen(
    databaseStatus: PuzzleDatabaseProvider.Status,
    rating: PlayerRating?,
    onPlay: () -> Unit,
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
            if (rating != null) RatingBlock(rating)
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

                is PuzzleDatabaseProvider.Status.Ready -> Button(
                    onClick = onPlay,
                    modifier = buttonModifier.testTag(HomeTestTags.Play),
                ) {
                    Text(stringResource(R.string.home_play), style = MaterialTheme.typography.titleMedium)
                }
            }
            TextButton(onClick = onSettings, modifier = Modifier.testTag(HomeTestTags.Settings)) {
                Text(stringResource(R.string.settings_title))
            }
        }
    }
}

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
