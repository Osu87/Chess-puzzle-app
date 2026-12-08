package io.github.osu87.chesspuzzles.data.backup

import io.github.osu87.chesspuzzles.core.backup.DecodeResult
import io.github.osu87.chesspuzzles.core.backup.ProgressExport
import io.github.osu87.chesspuzzles.core.backup.ProgressExportFormat
import io.github.osu87.chesspuzzles.data.progress.ProgressRepository
import io.github.osu87.chesspuzzles.data.settings.SettingsRepository
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Why a file could not be loaded. The current progress is left as it was in every case. */
sealed interface LoadFailure {
    /** Not an export file of this app (another JSON file, a photo, an empty file...). */
    data object WrongFormat : LoadFailure

    /** An export file made by a newer version of the app, which this version can't read. */
    data class NewerVersion(val formatVersion: Int) : LoadFailure

    /** An export file of this app, but damaged: [problem] says what is wrong (in English). */
    data class Damaged(val problem: String) : LoadFailure

    /** Larger than any export could be: [ProgressBackups.MAX_FILE_BYTES]. */
    data object TooLarge : LoadFailure

    /** The file could not be opened or read (it was moved, or the storage failed). */
    data class Unreadable(val problem: String) : LoadFailure
}

/** The outcome of reading an export file: the progress in it, or why it can't be used. */
sealed interface LoadResult {
    data class Loaded(val export: ProgressExport) : LoadResult
    data class Failed(val failure: LoadFailure) : LoadResult
}

/**
 * Export and import of the player's progress (v0.7.0), as files in [ProgressExportFormat].
 *
 * Export writes the rating, every attempt and the settings. Import is two steps, so the screen
 * can ask first: [read] a file (never changes anything), then [replaceWith] its progress, which
 * first writes a safety copy of the current progress to [safetyCopy] and then replaces the
 * progress through [ProgressRepository.replaceAll] (one transaction that also rebuilds the saved
 * daily, weekly and monthly counts), and puts back the file's settings.
 *
 * **Proposed**: the safety copy is one file in the app's private storage
 * (`files/backups/before-import.json`), replaced at each import and left out of Auto Backup.
 * Settings offers to put it back ([readSafetyCopy] then [replaceWith]).
 *
 * @param appVersion the version name written into exports
 * @param now the clock, for the export time
 */
class ProgressBackups(
    private val progress: ProgressRepository,
    private val settings: SettingsRepository,
    val safetyCopy: File,
    private val appVersion: String,
    private val now: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    /** The current progress and settings, as an export. */
    suspend fun currentExport(): ProgressExport = ProgressExport(
        exportedAtEpochMs = now(),
        appVersion = appVersion,
        playerRating = progress.currentRating(),
        attempts = progress.allAttempts(),
        settings = settings.toExportMap(),
    )

    /** Writes the current progress to [output] as UTF-8 JSON; returns what was written. */
    suspend fun export(output: OutputStream): ProgressExport {
        val export = currentExport()
        val text = ProgressExportFormat.encode(export)
        withContext(io) {
            output.write(text.toByteArray(Charsets.UTF_8))
            output.flush()
        }
        return export
    }

    /** Reads an export file from [input]. Changes nothing. */
    suspend fun read(input: InputStream): LoadResult = withContext(io) {
        val bytes = try {
            readAtMost(input, MAX_FILE_BYTES) ?: return@withContext LoadResult.Failed(LoadFailure.TooLarge)
        } catch (e: IOException) {
            return@withContext LoadResult.Failed(LoadFailure.Unreadable(e.message ?: e.javaClass.simpleName))
        }
        decode(bytes)
    }

    /** Whether there is a safety copy from an earlier import. */
    fun hasSafetyCopy(): Boolean = safetyCopy.isFile

    /** Reads the safety copy left by the last import. */
    suspend fun readSafetyCopy(): LoadResult = try {
        withContext(io) { safetyCopy.inputStream() }.use { read(it) }
    } catch (e: IOException) {
        LoadResult.Failed(LoadFailure.Unreadable(e.message ?: e.javaClass.simpleName))
    }

    /**
     * Replaces the progress (and the settings) with [export]: first the safety copy of the
     * current progress, then the progress in one transaction, then the settings. If the safety
     * copy or the progress can't be written, this throws and the progress is unchanged.
     */
    suspend fun replaceWith(export: ProgressExport) {
        writeSafetyCopy(ProgressExportFormat.encode(currentExport()))
        // The repository keeps attempts oldest first; a hand-edited file might not be.
        progress.replaceAll(export.playerRating, export.attempts.sortedBy { it.completedAtEpochMs })
        try {
            settings.restoreFromExportMap(export.settings)
        } catch (e: IOException) {
            // The progress is in: a setting that couldn't be written only keeps its current value.
        }
    }

    /** Writes [text] to [safetyCopy] through a temporary file, so a half-written copy never replaces a good one. */
    private suspend fun writeSafetyCopy(text: String) = withContext(io) {
        val folder = safetyCopy.parentFile ?: throw IOException("No folder for $safetyCopy")
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Can't create $folder")
        val temporary = File(folder, safetyCopy.name + ".tmp")
        FileOutputStream(temporary).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!temporary.renameTo(safetyCopy)) {
            temporary.delete()
            throw IOException("Can't write $safetyCopy")
        }
    }

    companion object {
        /** No export is near this: 100,000 attempts take about 50 MB. */
        const val MAX_FILE_BYTES = 64L * 1024 * 1024

        /** Where the app keeps the safety copy, under its private files folder. */
        fun safetyCopyIn(filesDir: File): File = File(filesDir, "backups/before-import.json")

        /** [bytes] decoded as an export file. */
        fun decode(bytes: ByteArray): LoadResult =
            when (val result = ProgressExportFormat.decode(String(bytes, Charsets.UTF_8))) {
                is DecodeResult.Success -> LoadResult.Loaded(result.value)
                is DecodeResult.WrongFormat -> LoadResult.Failed(LoadFailure.WrongFormat)
                is DecodeResult.NewerVersion -> LoadResult.Failed(LoadFailure.NewerVersion(result.formatVersion))
                is DecodeResult.Damaged -> LoadResult.Failed(LoadFailure.Damaged(result.problem))
            }

        /** All of [input], or null if it is longer than [limit] bytes. */
        private fun readAtMost(input: InputStream, limit: Long): ByteArray? {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > limit) return null
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }
}
