package io.github.osu87.chesspuzzles.ui.settings

import android.annotation.SuppressLint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.core.backup.ProgressExportFormat
import io.github.osu87.chesspuzzles.data.backup.LoadFailure
import io.github.osu87.chesspuzzles.ui.RatingText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Test tags of the backup part of Settings. */
object BackupTestTags {
    const val Export = "backup-export"
    const val Import = "backup-import"
    const val PutBack = "backup-put-back"
    const val Question = "backup-question"
    const val Confirm = "backup-confirm"
    const val Cancel = "backup-cancel"
    const val Message = "backup-message"
    const val MessageOk = "backup-message-ok"
}

/**
 * The backup part of Settings, with the system file picker: "Save progress to a file" (a new
 * JSON document) and "Load progress from a file" (any document; the format is checked on
 * reading). Needs no storage permission.
 */
// Lint can't see that the view model closes each stream it is handed (with use {}).
@SuppressLint("Recycle")
@Composable
fun BackupSection(viewModel: BackupViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val resolver = LocalContext.current.contentResolver
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.export { resolver.openOutputStream(uri, "wt") }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.load { resolver.openInputStream(uri) }
    }
    BackupSectionContent(
        state = state,
        onExport = { save.launch(ProgressExportFormat.suggestedFileName(System.currentTimeMillis())) },
        // Files from cloud storage are often not marked as JSON: offer every file, the reading checks it.
        onImport = { open.launch(arrayOf("*/*")) },
        onPutBack = viewModel::loadSafetyCopy,
        onConfirm = viewModel::confirmImport,
        onCancel = viewModel::cancelImport,
        onDismissMessage = viewModel::dismissMessage,
    )
}

/** [BackupSection] without the file picker, for tests. */
@Composable
fun BackupSectionContent(
    state: BackupUiState,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onPutBack: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.backup_detail),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = onExport,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().testTag(BackupTestTags.Export),
        ) { Text(stringResource(R.string.backup_export)) }
        OutlinedButton(
            onClick = onImport,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().testTag(BackupTestTags.Import),
        ) { Text(stringResource(R.string.backup_import)) }
        if (state.hasSafetyCopy) {
            TextButton(
                onClick = onPutBack,
                enabled = !state.busy,
                modifier = Modifier.testTag(BackupTestTags.PutBack),
            ) { Text(stringResource(R.string.backup_put_back)) }
        }
        if (state.busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.backup_working), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    state.question?.let { question -> ImportQuestionDialog(question, onConfirm, onCancel) }
    state.message?.let { message -> MessageDialog(message, onDismissMessage) }
}

@Composable
private fun ImportQuestionDialog(question: ImportQuestion, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale) }
    val export = question.export
    val saved = dateFormat.format(Instant.ofEpochMilli(export.exportedAtEpochMs).atZone(ZoneId.systemDefault()))
    AlertDialog(
        onDismissRequest = onCancel,
        modifier = Modifier.testTag(BackupTestTags.Question),
        title = {
            Text(stringResource(if (question.fromSafetyCopy) R.string.backup_put_back_title else R.string.backup_import_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(pluralStringResource(R.plurals.backup_import_file, export.attempts.size, export.attempts.size, RatingText.of(export.playerRating), saved))
                Text(
                    pluralStringResource(
                        R.plurals.backup_import_replaces,
                        question.currentPuzzles,
                        RatingText.of(question.currentRating),
                        question.currentPuzzles,
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.error),
                )
                Text(stringResource(R.string.backup_import_safety))
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag(BackupTestTags.Confirm)) {
                Text(stringResource(R.string.backup_import_go))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.testTag(BackupTestTags.Cancel)) {
                Text(stringResource(R.string.backup_cancel))
            }
        },
    )
}

@Composable
private fun MessageDialog(message: BackupMessage, onDismiss: () -> Unit) {
    val title = when (message) {
        is BackupMessage.Exported -> R.string.backup_exported_title
        is BackupMessage.Imported -> R.string.backup_imported_title
        is BackupMessage.ExportFailed -> R.string.backup_export_failed_title
        is BackupMessage.LoadFailed, is BackupMessage.ImportFailed -> R.string.backup_load_failed_title
    }
    val text = when (message) {
        is BackupMessage.Exported -> pluralStringResource(R.plurals.backup_exported, message.puzzles, message.puzzles)
        is BackupMessage.Imported -> pluralStringResource(R.plurals.backup_imported, message.puzzles, message.puzzles, RatingText.of(message.rating))
        is BackupMessage.ExportFailed -> stringResource(R.string.backup_export_failed, message.problem)
        is BackupMessage.ImportFailed -> stringResource(R.string.backup_import_failed, message.problem)
        is BackupMessage.LoadFailed -> when (val failure = message.failure) {
            LoadFailure.WrongFormat -> stringResource(R.string.backup_wrong_format)
            is LoadFailure.NewerVersion -> stringResource(R.string.backup_newer_version)
            is LoadFailure.Damaged -> stringResource(R.string.backup_damaged, failure.problem)
            LoadFailure.TooLarge -> stringResource(R.string.backup_too_large)
            is LoadFailure.Unreadable -> stringResource(R.string.backup_unreadable, failure.problem)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(BackupTestTags.Message),
        title = { Text(stringResource(title)) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag(BackupTestTags.MessageOk)) {
                Text(stringResource(R.string.backup_ok))
            }
        },
    )
}
