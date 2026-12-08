package io.github.osu87.chesspuzzles.data.packs

import io.github.osu87.chesspuzzles.core.packs.PackEntry
import io.github.osu87.chesspuzzles.core.packs.PackIndex
import io.github.osu87.chesspuzzles.core.packs.PackStatus
import io.github.osu87.chesspuzzles.core.packs.SUPPORTED_PACK_SCHEMA_VERSION
import io.github.osu87.chesspuzzles.core.packs.packStatuses
import io.github.osu87.chesspuzzles.data.puzzles.CombinedPuzzleDatabase
import io.github.osu87.chesspuzzles.data.puzzles.SqlitePuzzleDatabase
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A pack on the phone, with what the Packs screen shows about it (read from its own `meta` table). */
data class InstalledPackInfo(
    val id: String,
    val name: String,
    val puzzleCount: Int,
    val ratings: IntRange?,
    val sizeBytes: Long,
    val sha256: String,
)

/** Where reading the index stands. */
sealed interface IndexState {
    /** Not asked for yet in this app run. */
    data object NotLoaded : IndexState
    data object Loading : IndexState
    data class Loaded(val index: PackIndex, val url: String) : IndexState
    data class Failed(val problem: PackProblem) : IndexState
}

/** The pack being downloaded: [downloadedBytes] of [totalBytes] (the compressed size). */
data class PackDownload(val id: String, val name: String, val downloadedBytes: Long, val totalBytes: Long)

/** What the Packs screen tells the player after an action. */
sealed interface PackMessage {
    data class Installed(val name: String, val puzzleCount: Int) : PackMessage
    data class Deleted(val name: String) : PackMessage
    data class Cancelled(val name: String) : PackMessage
    data class Failed(val name: String, val problem: PackProblem) : PackMessage
}

/** Everything the Packs screen shows. */
data class PacksState(
    /** The pack index's address, or "" when no pack source has been set up. */
    val sourceUrl: String = "",
    val index: IndexState = IndexState.NotLoaded,
    val installed: List<InstalledPackInfo> = emptyList(),
    val download: PackDownload? = null,
    val message: PackMessage? = null,
) {
    /** One row per pack: the index's packs in its order, then installed packs it doesn't list. */
    val statuses: List<PackStatus>
        get() = packStatuses(
            (index as? IndexState.Loaded)?.index?.packs.orEmpty(),
            installed.map { io.github.osu87.chesspuzzles.core.packs.InstalledPack(it.id, it.sizeBytes, it.sha256) },
        )
}

/**
 * The downloadable puzzle packs: which are installed, the index, downloading, deleting. One per app
 * run (`AppContainer.packs`); its work runs in [scope], so leaving the Packs screen doesn't stop a
 * download (the Cancel button does).
 *
 * The network is used only by [refresh] (the Packs screen calls it when it opens, and on the
 * player's "Try again") and by [download]. Everything else is offline.
 *
 * Installed packs are further sources of [database] ([CombinedPuzzleDatabase]): added as soon as
 * one is installed, removed before its file is deleted. [onPacksChanged] runs after either, so
 * that what was read from the puzzles (the theme and opening list) is read again.
 *
 * @param sourceUrl The index's address now ("" if none is set up), read at each [refresh].
 */
class PackManager(
    private val files: PackFiles,
    private val downloads: PackDownloads,
    private val database: CombinedPuzzleDatabase,
    private val scope: CoroutineScope,
    private val sourceUrl: suspend () -> String,
    private val onPacksChanged: () -> Unit = {},
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow(PacksState())
    val state: StateFlow<PacksState> = _state.asStateFlow()

    /** Installing, deleting and opening packs, one at a time. */
    private val fileLock = Mutex()
    private var downloadJob: Job? = null

    /**
     * Deletes leftovers of earlier downloads and opens every installed pack as a source of
     * [database]. Called once while the puzzle database is being prepared, off the main thread. A
     * pack file that can't be opened (damaged on the disk) is deleted: it can be downloaded again.
     */
    suspend fun openInstalled() = fileLock.withLock {
        withContext(io) {
            if (downloadJob?.isActive != true) files.clean()
            for (pack in files.installed()) {
                if (pack.id in database.packIds) continue
                try {
                    database.putPack(pack.id, open(pack.file, pack.id))
                } catch (e: Exception) {
                    files.delete(pack.id)
                }
            }
            readInstalled()
        }
    }

    /** Reads the index again (the network), and the source address with it. */
    fun refresh(): Job =
        scope.launch {
            val url = sourceUrl().trim()
            _state.update { it.copy(sourceUrl = url, index = if (url.isEmpty()) IndexState.NotLoaded else IndexState.Loading) }
            if (url.isEmpty()) return@launch
            val result = downloads.fetchIndex(url)
            _state.update {
                if (it.sourceUrl != url) {
                    it // the address changed meanwhile: that refresh will answer
                } else {
                    when (result) {
                        is PackDownloads.IndexResult.Loaded -> it.copy(index = IndexState.Loaded(result.index, url))
                        is PackDownloads.IndexResult.Failed -> it.copy(index = IndexState.Failed(result.problem))
                    }
                }
            }
        }

    /** Downloads and installs [entry] (one download at a time: ignored while another runs). */
    fun download(entry: PackEntry) {
        val loaded = _state.value.index as? IndexState.Loaded ?: return
        if (downloadJob?.isActive == true) return
        val url = entry.fileUrl(loaded.url)
        _state.update { it.copy(download = PackDownload(entry.id, entry.name, 0, entry.compressedSize), message = null) }
        downloadJob = scope.launch {
            val message = try {
                if (url == null) {
                    PackMessage.Failed(entry.name, PackProblem.DamagedIndex("no address for ${entry.file}"))
                } else {
                    when (val result = downloads.install(entry, url) { bytes -> progress(entry.id, bytes) }) {
                        is PackDownloads.InstallResult.Failed -> PackMessage.Failed(entry.name, result.problem)
                        is PackDownloads.InstallResult.Installed -> {
                            use(result.pack)
                            PackMessage.Installed(entry.name, entry.puzzleCount)
                        }
                    }
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(download = null, message = PackMessage.Cancelled(entry.name)) }
                throw e
            } catch (e: Exception) {
                PackMessage.Failed(entry.name, PackProblem.Failed(e.message ?: e.javaClass.simpleName))
            }
            _state.update { it.copy(download = null, message = message) }
        }
    }

    /** Stops the download that is running; its partial file is deleted. */
    fun cancelDownload() {
        downloadJob?.cancel()
    }

    /** Waits for the running download, if any, to end (tests). */
    suspend fun awaitDownload() {
        downloadJob?.join()
    }

    /** Stops offering pack [id]'s puzzles and deletes its file. The player's history is not touched. */
    fun delete(id: String) {
        scope.launch {
            val name = _state.value.installed.firstOrNull { it.id == id }?.name ?: id
            fileLock.withLock {
                withContext(io) {
                    database.removePack(id)
                    files.delete(id)
                    readInstalled()
                }
            }
            onPacksChanged()
            _state.update { it.copy(message = PackMessage.Deleted(name)) }
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    /** Opens a newly installed pack, puts it in place of any older version, and deletes that. */
    private suspend fun use(pack: PackFiles.Installed) {
        fileLock.withLock {
            withContext(io) {
                database.putPack(pack.id, open(pack.file, pack.id))
                for (file in files.directory.listFiles().orEmpty()) {
                    if (file != pack.file && file.name.startsWith("${pack.id}.") && file.name.endsWith(PackFiles.SQLITE_SUFFIX)) file.delete()
                }
                readInstalled()
            }
        }
        onPacksChanged()
    }

    private fun progress(id: String, bytes: Long) = _state.update { state ->
        val download = state.download
        if (download?.id == id) state.copy(download = download.copy(downloadedBytes = bytes)) else state
    }

    /** Reads what is installed (from the databases in use) into the state. Runs on [io]. */
    private fun readInstalled() {
        val installed = files.installed().mapNotNull { pack ->
            val db = runCatching { open(pack.file, pack.id) }.getOrNull() ?: return@mapNotNull null
            db.use {
                InstalledPackInfo(
                    id = pack.id,
                    name = it.meta("pack_name") ?: pack.id,
                    puzzleCount = it.meta("puzzle_count")?.toIntOrNull() ?: 0,
                    ratings = it.ratingBounds(null),
                    sizeBytes = pack.size,
                    sha256 = pack.sha256,
                )
            }
        }
        _state.update { it.copy(installed = installed) }
    }

    private fun open(file: File, id: String) = SqlitePuzzleDatabase.openPack(file, id, SUPPORTED_PACK_SCHEMA_VERSION)
}
