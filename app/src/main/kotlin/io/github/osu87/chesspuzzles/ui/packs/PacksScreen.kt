package io.github.osu87.chesspuzzles.ui.packs

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.core.packs.PackEntry
import io.github.osu87.chesspuzzles.core.packs.PackState
import io.github.osu87.chesspuzzles.data.packs.IndexState
import io.github.osu87.chesspuzzles.data.packs.InstalledPackInfo
import io.github.osu87.chesspuzzles.data.packs.PackDownload
import io.github.osu87.chesspuzzles.data.packs.PackMessage
import io.github.osu87.chesspuzzles.data.packs.PackProblem
import io.github.osu87.chesspuzzles.data.packs.PacksState

/** Test tags of the Packs screen's parts. */
object PacksTestTags {
    const val Screen = "packs-screen"
    const val NoSource = "packs-no-source"
    const val Loading = "packs-loading"
    const val IndexProblem = "packs-index-problem"
    const val Retry = "packs-retry"
    const val NoneOffered = "packs-none-offered"
    const val Progress = "packs-progress"
    const val Cancel = "packs-cancel"
    const val DeleteConfirm = "packs-delete-confirm"
    const val Message = "packs-message"
    const val MessageOk = "packs-message-ok"
    const val DebugAddress = "packs-debug-address"
    const val DebugSave = "packs-debug-save"
    fun row(id: String) = "packs-row-$id"
    fun status(id: String) = "packs-status-$id"
    fun download(id: String) = "packs-download-$id"
    fun delete(id: String) = "packs-delete-$id"
}

/** One row of the screen: what is known about a pack, from the index, the phone, or both. */
private data class PackRow(
    val id: String,
    val state: PackState,
    val listed: PackEntry?,
    val installed: InstalledPackInfo?,
) {
    val name: String get() = listed?.name ?: installed?.name ?: id
}

/**
 * The rows to show. While the index isn't loaded (no source, offline, an error) the installed
 * packs are still listed as installed, so they can be deleted.
 */
private fun rows(state: PacksState): List<PackRow> {
    val installedById = state.installed.associateBy { it.id }
    return if (state.index is IndexState.Loaded) {
        state.statuses.map { PackRow(it.id, it.state, it.listed, installedById[it.id]) }
    } else {
        state.installed.map { PackRow(it.id, PackState.INSTALLED, null, it) }
    }
}

/**
 * Settings > Puzzle packs: the packs the pack source offers and those on the phone, each with
 * its size, number of puzzles, rating range and status; downloading (with progress and Cancel),
 * updating and deleting. The pack source is set at build time; until the owner sets one up the
 * screen says so. Debug builds have a field for a test address.
 *
 * @param debugAddress The debug builds' test address and a way to save it, or null (release builds).
 */
@Composable
fun PacksScreen(
    state: PacksState,
    onRetry: () -> Unit,
    onDownload: (PackEntry) -> Unit,
    onCancel: () -> Unit,
    onDelete: (String) -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier,
    debugAddress: String? = null,
    onSaveDebugAddress: ((String) -> Unit)? = null,
) {
    var deleting by remember { mutableStateOf<PackRow?>(null) }
    Scaffold(modifier = modifier.fillMaxSize().testTag(PacksTestTags.Screen)) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.packs_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.packs_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SourceStatus(state, onRetry)
            for (row in rows(state)) {
                PackCard(
                    row = row,
                    download = state.download,
                    onDownload = onDownload,
                    onCancel = onCancel,
                    onDelete = { deleting = row },
                )
            }
            if (onSaveDebugAddress != null) DebugSource(debugAddress.orEmpty(), onSaveDebugAddress)
        }
    }
    deleting?.let { row ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.packs_delete_title, row.name)) },
            text = { Text(stringResource(R.string.packs_delete_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = null
                        onDelete(row.id)
                    },
                    modifier = Modifier.testTag(PacksTestTags.DeleteConfirm),
                ) { Text(stringResource(R.string.packs_delete_go)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.packs_cancel)) } },
        )
    }
    state.message?.let { MessageDialog(it, onDismissMessage) }
}

@Composable
private fun SourceStatus(state: PacksState, onRetry: () -> Unit) {
    when {
        state.sourceUrl.isEmpty() -> Text(
            stringResource(R.string.packs_no_source),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag(PacksTestTags.NoSource),
        )

        else -> when (val index = state.index) {
            IndexState.NotLoaded, IndexState.Loading -> Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testTag(PacksTestTags.Loading),
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.packs_loading), style = MaterialTheme.typography.bodyLarge)
            }

            is IndexState.Failed -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.packs_index_failed, problemText(index.problem)),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag(PacksTestTags.IndexProblem),
                )
                OutlinedButton(onClick = onRetry, modifier = Modifier.testTag(PacksTestTags.Retry)) {
                    Text(stringResource(R.string.packs_retry))
                }
            }

            is IndexState.Loaded -> if (index.index.packs.isEmpty()) {
                Text(stringResource(R.string.packs_none_offered), modifier = Modifier.testTag(PacksTestTags.NoneOffered))
            }
        }
    }
}

@Composable
private fun PackCard(
    row: PackRow,
    download: PackDownload?,
    onDownload: (PackEntry) -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    Card(Modifier.fillMaxWidth().testTag(PacksTestTags.row(row.id))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(row.name, style = MaterialTheme.typography.titleMedium)
            row.listed?.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val count = row.listed?.puzzleCount ?: row.installed?.puzzleCount ?: 0
            val low = row.listed?.minRating ?: row.installed?.ratings?.first
            val high = row.listed?.maxRating ?: row.installed?.ratings?.last
            Text(
                buildString {
                    append(pluralStringResource(R.plurals.packs_puzzles, count, count))
                    if (low != null && high != null) append(" · ").append(stringResource(R.string.packs_ratings, low, high))
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                when {
                    row.listed != null -> stringResource(
                        R.string.packs_sizes,
                        size(row.listed.compressedSize),
                        size(row.installed?.sizeBytes ?: row.listed.uncompressedSize),
                    )
                    else -> stringResource(R.string.packs_size_on_phone, size(row.installed?.sizeBytes ?: 0))
                },
                style = MaterialTheme.typography.bodyMedium,
            )

            val mine = download?.id == row.id
            if (mine && download != null) {
                val fraction = if (download.totalBytes > 0) (download.downloadedBytes.toFloat() / download.totalBytes).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().testTag(PacksTestTags.Progress))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(R.string.packs_downloading, size(download.downloadedBytes), size(download.totalBytes)),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = onCancel, modifier = Modifier.testTag(PacksTestTags.Cancel)) {
                        Text(stringResource(R.string.packs_cancel))
                    }
                }
                return@Column
            }

            Text(
                stringResource(
                    when (row.state) {
                        PackState.AVAILABLE -> R.string.packs_state_available
                        PackState.INSTALLED -> R.string.packs_state_installed
                        PackState.UPDATE_AVAILABLE -> R.string.packs_state_update
                        PackState.NEEDS_NEWER_APP -> R.string.packs_state_newer_app
                        PackState.NO_LONGER_LISTED -> R.string.packs_state_no_longer_listed
                    },
                ),
                style = MaterialTheme.typography.labelLarge,
                color = if (row.state == PackState.NEEDS_NEWER_APP) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag(PacksTestTags.status(row.id)),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val entry = row.listed
                if (entry != null && (row.state == PackState.AVAILABLE || row.state == PackState.UPDATE_AVAILABLE)) {
                    Button(
                        onClick = { onDownload(entry) },
                        enabled = download == null,
                        modifier = Modifier.testTag(PacksTestTags.download(row.id)),
                    ) {
                        Text(stringResource(if (row.state == PackState.AVAILABLE) R.string.packs_download else R.string.packs_update))
                    }
                }
                if (row.installed != null) {
                    OutlinedButton(onClick = onDelete, modifier = Modifier.testTag(PacksTestTags.delete(row.id))) {
                        Text(stringResource(R.string.packs_delete))
                    }
                }
            }
        }
    }
}

/** Debug builds only: the address of a test pack index, used instead of the built-in one. */
@Composable
private fun DebugSource(saved: String, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(saved) }
    LaunchedEffect(saved) { text = saved }
    val focus = LocalFocusManager.current
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.packs_debug_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.packs_debug_detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth().testTag(PacksTestTags.DebugAddress),
        )
        OutlinedButton(
            onClick = {
                focus.clearFocus()
                onSave(text.trim())
            },
            modifier = Modifier.testTag(PacksTestTags.DebugSave),
        ) {
            Text(stringResource(R.string.packs_debug_save))
        }
    }
}

@Composable
private fun MessageDialog(message: PackMessage, onDismiss: () -> Unit) {
    val (title, text) = when (message) {
        is PackMessage.Installed -> stringResource(R.string.packs_installed_title) to
            pluralStringResource(R.plurals.packs_installed, message.puzzleCount, message.name, message.puzzleCount)
        is PackMessage.Deleted -> stringResource(R.string.packs_deleted_title) to stringResource(R.string.packs_deleted, message.name)
        is PackMessage.Cancelled -> stringResource(R.string.packs_cancelled_title) to stringResource(R.string.packs_cancelled, message.name)
        is PackMessage.Failed -> stringResource(R.string.packs_failed_title, message.name) to
            stringResource(R.string.packs_failed, problemText(message.problem))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(PacksTestTags.Message),
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag(PacksTestTags.MessageOk)) { Text(stringResource(R.string.packs_ok)) }
        },
    )
}

/** What went wrong, in a sentence. */
@Composable
fun problemText(problem: PackProblem): String {
    val context = LocalContext.current
    return when (problem) {
        PackProblem.NoConnection -> stringResource(R.string.packs_problem_no_connection)
        is PackProblem.Unreachable -> if (problem.httpCode != null) {
            stringResource(R.string.packs_problem_http, problem.httpCode)
        } else {
            stringResource(R.string.packs_problem_unreachable)
        }
        is PackProblem.DamagedIndex -> stringResource(R.string.packs_problem_damaged_index)
        PackProblem.IndexNeedsNewerApp -> stringResource(R.string.packs_problem_index_newer_app)
        PackProblem.PackNeedsNewerApp -> stringResource(R.string.packs_problem_pack_newer_app)
        is PackProblem.NotEnoughSpace -> if (problem.neededBytes > 0) {
            stringResource(
                R.string.packs_problem_space,
                Formatter.formatShortFileSize(context, problem.neededBytes),
                Formatter.formatShortFileSize(context, problem.freeBytes),
            )
        } else {
            stringResource(R.string.packs_problem_space_unknown)
        }
        PackProblem.ChecksumMismatch -> stringResource(R.string.packs_problem_checksum)
        is PackProblem.Damaged -> stringResource(R.string.packs_problem_damaged, problem.detail)
        is PackProblem.Failed -> stringResource(R.string.packs_problem_failed, problem.detail)
    }
}
