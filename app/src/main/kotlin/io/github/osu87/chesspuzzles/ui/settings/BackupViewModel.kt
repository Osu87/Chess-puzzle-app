package io.github.osu87.chesspuzzles.ui.settings

import androidx.lifecycle.ViewModel
import io.github.osu87.chesspuzzles.core.backup.ProgressExport
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.data.backup.LoadFailure
import io.github.osu87.chesspuzzles.data.backup.LoadResult
import io.github.osu87.chesspuzzles.data.backup.ProgressBackups
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The progress in a file the player picked, waiting for them to say yes before it replaces theirs. */
data class ImportQuestion(
    val export: ProgressExport,
    /** The safety copy of an earlier import, rather than a file the player picked. */
    val fromSafetyCopy: Boolean,
    val currentRating: PlayerRating,
    val currentPuzzles: Int,
)

/** What the backup part of Settings tells the player after an action. */
sealed interface BackupMessage {
    data class Exported(val puzzles: Int) : BackupMessage
    data class ExportFailed(val problem: String) : BackupMessage
    data class Imported(val puzzles: Int, val rating: PlayerRating) : BackupMessage

    /** The file was not loaded; the progress is untouched. */
    data class LoadFailed(val failure: LoadFailure) : BackupMessage

    /** Replacing failed; the progress is as it was (nothing is changed before the safety copy is written). */
    data class ImportFailed(val problem: String) : BackupMessage
}

data class BackupUiState(
    val busy: Boolean = false,
    val question: ImportQuestion? = null,
    val message: BackupMessage? = null,
    val hasSafetyCopy: Boolean = false,
)

/**
 * Runs export and import for the Settings screen. The file picker gives the streams; this reads
 * and writes them through [ProgressBackups]. An import is read first and only replaces the
 * progress once the player confirms ([confirmImport]).
 *
 * @param workScope where writes run: the app's scope, so leaving Settings doesn't cut one short.
 */
class BackupViewModel(
    private val backups: ProgressBackups,
    private val workScope: CoroutineScope,
) : ViewModel() {

    private val _state = MutableStateFlow(BackupUiState(hasSafetyCopy = backups.hasSafetyCopy()))
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    /** Writes the progress to the stream [open] gives (null: the file couldn't be opened). */
    fun export(open: suspend () -> OutputStream?) = launchWork(BackupMessage::ExportFailed) {
        val output = open() ?: throw IOException("the file could not be opened")
        val written = output.use { backups.export(it) }
        _state.update { it.copy(busy = false, message = BackupMessage.Exported(written.attempts.size)) }
    }

    /** Reads the file [open] gives, and asks the player before it replaces anything. */
    fun load(open: suspend () -> InputStream?) = launchWork({ BackupMessage.LoadFailed(LoadFailure.Unreadable(it)) }) {
        val input = open() ?: throw IOException("the file could not be opened")
        ask(input.use { backups.read(it) }, fromSafetyCopy = false)
    }

    /** Reads the safety copy of the last import, and asks the player before putting it back. */
    fun loadSafetyCopy() = launchWork({ BackupMessage.LoadFailed(LoadFailure.Unreadable(it)) }) {
        ask(backups.readSafetyCopy(), fromSafetyCopy = true)
    }

    private suspend fun ask(result: LoadResult, fromSafetyCopy: Boolean) {
        when (result) {
            is LoadResult.Failed -> _state.update { it.copy(busy = false, message = BackupMessage.LoadFailed(result.failure)) }
            is LoadResult.Loaded -> {
                val current = backups.currentExport()
                _state.update {
                    it.copy(
                        busy = false,
                        question = ImportQuestion(result.export, fromSafetyCopy, current.playerRating, current.attempts.size),
                    )
                }
            }
        }
    }

    /** The player said yes: replaces the progress with the file's. */
    fun confirmImport() {
        val question = _state.value.question ?: return
        _state.update { it.copy(question = null) }
        launchWork(BackupMessage::ImportFailed) {
            backups.replaceWith(question.export)
            _state.update {
                it.copy(
                    busy = false,
                    message = BackupMessage.Imported(question.export.attempts.size, question.export.playerRating),
                    hasSafetyCopy = backups.hasSafetyCopy(),
                )
            }
        }
    }

    /** The player said no: nothing changes. */
    fun cancelImport() = _state.update { it.copy(question = null) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    /**
     * Runs [block] on [workScope] while showing that something is going on; ignored while busy.
     * If it fails, [failed] makes the message from what went wrong.
     */
    private fun launchWork(failed: (String) -> BackupMessage, block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        workScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                _state.update { it.copy(busy = false) }
                throw e
            } catch (e: Exception) {
                val problem = e.message ?: e.javaClass.simpleName
                _state.update { it.copy(busy = false, message = failed(problem), hasSafetyCopy = backups.hasSafetyCopy()) }
            }
        }
    }
}
