package io.github.osu87.chesspuzzles.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.data.settings.Settings

/** Test tags of the settings screen's parts. */
object SettingsTestTags {
    const val Coordinates = "settings-coordinates"
    const val Animations = "settings-animations"
    const val Reviews = "settings-reviews"
    const val BoardDemo = "settings-board-demo"
}

/**
 * The settings. Each change is saved at once and the board follows it.
 *
 * @param onBoardDemo Opens the board demo, or null to leave it out (release builds).
 */
@Composable
fun SettingsScreen(
    settings: Settings,
    onShowCoordinates: (Boolean) -> Unit,
    onAnimatePieces: (Boolean) -> Unit,
    onReviewsEnabled: (Boolean) -> Unit,
    onBoardDemo: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(
                stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(bottom = 16.dp),
            )
            SettingSwitch(
                label = stringResource(R.string.settings_coordinates),
                checked = settings.showCoordinates,
                onChange = onShowCoordinates,
                tag = SettingsTestTags.Coordinates,
            )
            SettingSwitch(
                label = stringResource(R.string.settings_animations),
                checked = settings.animatePieces,
                onChange = onAnimatePieces,
                tag = SettingsTestTags.Animations,
            )
            SettingSwitch(
                label = stringResource(R.string.settings_reviews),
                detail = stringResource(R.string.settings_reviews_detail),
                checked = settings.reviewsEnabled,
                onChange = onReviewsEnabled,
                tag = SettingsTestTags.Reviews,
            )
            if (onBoardDemo != null) {
                OutlinedButton(
                    onClick = onBoardDemo,
                    modifier = Modifier.padding(top = 24.dp).testTag(SettingsTestTags.BoardDemo),
                ) { Text(stringResource(R.string.settings_board_demo)) }
            }
        }
    }
}

@Composable
private fun SettingSwitch(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    tag: String,
    detail: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .testTag(tag)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
