package io.github.osu87.chesspuzzles

import android.app.Application
import android.content.Context
import android.os.storage.StorageManager
import androidx.datastore.preferences.preferencesDataStore
import io.github.osu87.chesspuzzles.data.backup.ProgressBackups
import io.github.osu87.chesspuzzles.data.engine.AnalysisEngine
import io.github.osu87.chesspuzzles.data.engine.StockfishEngine
import io.github.osu87.chesspuzzles.data.engine.StockfishProcessFactory
import io.github.osu87.chesspuzzles.data.progress.MadeUpHistory
import io.github.osu87.chesspuzzles.data.progress.ProgressDatabase
import io.github.osu87.chesspuzzles.data.progress.ProgressRepository
import io.github.osu87.chesspuzzles.core.packs.SUPPORTED_PACK_SCHEMA_VERSION
import io.github.osu87.chesspuzzles.data.packs.PackDownloads
import io.github.osu87.chesspuzzles.data.packs.PackFiles
import io.github.osu87.chesspuzzles.data.packs.PackManager
import io.github.osu87.chesspuzzles.data.packs.PackSource
import io.github.osu87.chesspuzzles.data.packs.UrlConnectionHttp
import io.github.osu87.chesspuzzles.data.puzzles.CombinedPuzzleDatabase
import io.github.osu87.chesspuzzles.data.puzzles.PracticeTag
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleDatabaseProvider
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleSupplier
import io.github.osu87.chesspuzzles.data.puzzles.RatedPuzzleSupplier
import io.github.osu87.chesspuzzles.data.puzzles.ReviewPuzzleSupplier
import io.github.osu87.chesspuzzles.data.puzzles.SqlitePuzzleDatabase
import io.github.osu87.chesspuzzles.data.puzzles.StarterDatabaseInstaller
import io.github.osu87.chesspuzzles.data.settings.SettingsRepository
import io.github.osu87.chesspuzzles.ui.board.BoardThemes
import io.github.osu87.chesspuzzles.ui.board.PieceSetCatalog
import io.github.osu87.chesspuzzles.ui.practice.PracticeCatalogue
import io.github.osu87.chesspuzzles.ui.practice.PracticeCatalogueLoader
import io.github.osu87.chesspuzzles.ui.puzzle.LookBackSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.ZoneId
import kotlin.random.Random

private val Context.settingsStore by preferencesDataStore(name = "settings")

/** Debug builds only: the test address of a pack index. Not in Auto Backup (see backup_rules.xml). */
private val Context.packSourceStore by preferencesDataStore(name = "pack_source")

/**
 * The app's long-lived objects, made once per process. No DI framework: screens take what they
 * need from here (see `ChessPuzzlesApp.container`).
 */
class AppContainer(context: Context) {

    private val app = context.applicationContext

    /** Lives as long as the process: for work that must not stop when a screen goes away. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsRepository(
        store = app.settingsStore,
        boardThemeIds = BoardThemes.ids,
        pieceSetIds = PieceSetCatalog.SHIPPED_IDS.toSet(),
    )

    /** The starter set and the installed puzzle packs, as one database (see [puzzleDatabase]). */
    val puzzleSources = CombinedPuzzleDatabase()

    /** Where the pack index is: built in (the app repo's `packs` branch), or a debug test address. */
    val packSource = PackSource(
        builtIn = BuildConfig.PACK_INDEX_URL,
        store = if (BuildConfig.DEBUG) app.packSourceStore else null,
    )

    private val packFiles = PackFiles.inNoBackupDir(app.noBackupFilesDir)

    /**
     * The downloadable puzzle packs. The only part of the app that uses the network, and only when
     * the player opens the Packs screen, asks it to look again, or downloads a pack.
     */
    val packs: PackManager = PackManager(
        files = packFiles,
        downloads = PackDownloads(
            files = packFiles,
            // Release builds: https only (the network security config says the same). Debug builds
            // may also use http, for a test server on the PC.
            http = UrlConnectionHttp(
                allowCleartext = BuildConfig.DEBUG,
                userAgent = "ChessPuzzles/${BuildConfig.VERSION_NAME} (Android)",
            ),
            checkPack = { file, entry -> SqlitePuzzleDatabase.openPack(file, entry.id, SUPPORTED_PACK_SCHEMA_VERSION).close() },
            freeSpace = ::allocatableBytes,
        ),
        database = puzzleSources,
        scope = appScope,
        sourceUrl = packSource::current,
        onPacksChanged = { practiceCatalogue.invalidate() },
    )

    /** The bytes Android can make free in [directory]'s storage, cached files of other apps included. */
    private fun allocatableBytes(directory: File): Long {
        val storage = app.getSystemService(StorageManager::class.java)
        return try {
            storage.getAllocatableBytes(storage.getUuidForPath(directory))
        } catch (e: IOException) {
            directory.usableSpace
        }
    }

    /**
     * The puzzles: the starter database, copied out of the assets on the first launch, and every
     * installed pack ([puzzleSources]).
     */
    val puzzleDatabase = PuzzleDatabaseProvider(appScope, Dispatchers.IO) {
        val installer = StarterDatabaseInstaller.forApp(app)
        installer.install()
        puzzleSources.setStarter(SqlitePuzzleDatabase.open(installer.databaseFile))
        packs.openInstalled()
        puzzleSources
    }.also { it.start() }

    /** The player's rating and attempts, in the normal database folder (backed up). */
    val progress = ProgressRepository(ProgressDatabase.open(app))

    /** Export and import of the progress, with the safety copy in the app's private files. */
    val backups = ProgressBackups(
        progress = progress,
        settings = settings,
        safetyCopy = ProgressBackups.safetyCopyIn(app.filesDir),
        appVersion = BuildConfig.VERSION_NAME,
    )

    /**
     * Every puzzle handed out in this app run, by rated play and practice alike, so that one
     * skipped before its result was known doesn't come back in either.
     */
    private val shownThisRun = HashSet<String>()

    /**
     * Earlier puzzles for "Previous puzzle": the attempt history, and the puzzles from the starter
     * set and the packs on the phone (null for one whose pack is gone).
     */
    val lookBack = LookBackSource(progress) { id -> puzzleDatabase.database().puzzle(id) }

    /** Unseen puzzles near the player's rating. */
    val puzzleSupplier: PuzzleSupplier = RatedPuzzleSupplier(
        database = { puzzleDatabase.database() },
        progress = progress,
        shownThisRun = shownThisRun,
    )

    /** Unseen puzzles with [tag], near the player's rating. */
    fun practiceSupplier(tag: PracticeTag): PuzzleSupplier = RatedPuzzleSupplier(
        database = { puzzleDatabase.database() },
        progress = progress,
        shownThisRun = shownThisRun,
        tag = tag,
    )

    /** The review list's puzzles, oldest first, or [startWith] first. Nothing while reviews are off. */
    fun reviewSupplier(startWith: String?): PuzzleSupplier = ReviewPuzzleSupplier(
        database = { puzzleDatabase.database() },
        reviewIds = { progress.currentReviewItems().map { it.puzzleId } },
        startWith = startWith,
        enabled = { settings.settings.first().reviewsEnabled },
    )

    /**
     * The themes and openings with their puzzle counts, read once per app run, off the main thread,
     * and again after a pack is installed or deleted.
     */
    val practiceCatalogue: PracticeCatalogueLoader = PracticeCatalogueLoader {
        val database = puzzleDatabase.database()
        withContext(Dispatchers.IO) { PracticeCatalogue(database.tags()) }
    }

    /**
     * A new Stockfish for one analysis screen, not started yet. Its process runs only while the
     * screen is shown; the screen closes it.
     */
    fun newEngine(): AnalysisEngine =
        StockfishEngine(StockfishProcessFactory.inNativeLibraryDir(app.applicationInfo.nativeLibraryDir))

    /**
     * Debug builds only (Settings offers it there): replaces all progress with
     * [MadeUpHistory] built from real starter-set puzzles, ending now.
     */
    suspend fun replaceWithMadeUpHistory() {
        val database = puzzleDatabase.database()
        val history = withContext(Dispatchers.IO) {
            val used = HashSet<String>()
            MadeUpHistory.generate(
                count = 400,
                days = 120,
                endEpochMs = System.currentTimeMillis(),
                zone = ZoneId.systemDefault(),
                random = Random(2026),
            ) { rating ->
                database.randomIds((rating - 150)..(rating + 150), null, 20)
                    .firstOrNull { it !in used }
                    ?.also { used.add(it) }
                    ?.let { database.puzzle(it) }
            }
        }
        progress.replaceAll(history.rating, history.attempts)
    }
}

class ChessPuzzlesApp : Application() {

    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        // Start copying the puzzles at once, while the first screen draws.
        container
    }
}

/** The [AppContainer] of the app this context belongs to. */
val Context.appContainer: AppContainer get() = (applicationContext as ChessPuzzlesApp).container
