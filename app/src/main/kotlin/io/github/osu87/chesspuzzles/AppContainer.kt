package io.github.osu87.chesspuzzles

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import io.github.osu87.chesspuzzles.data.progress.ProgressDatabase
import io.github.osu87.chesspuzzles.data.progress.ProgressRepository
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleDatabaseProvider
import io.github.osu87.chesspuzzles.data.puzzles.PuzzleSupplier
import io.github.osu87.chesspuzzles.data.puzzles.RatedPuzzleSupplier
import io.github.osu87.chesspuzzles.data.puzzles.SqlitePuzzleDatabase
import io.github.osu87.chesspuzzles.data.puzzles.StarterDatabaseInstaller
import io.github.osu87.chesspuzzles.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private val Context.settingsStore by preferencesDataStore(name = "settings")

/**
 * The app's long-lived objects, made once per process. No DI framework: screens take what they
 * need from here (see `ChessPuzzlesApp.container`).
 */
class AppContainer(context: Context) {

    private val app = context.applicationContext

    /** Lives as long as the process: for work that must not stop when a screen goes away. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsRepository(app.settingsStore)

    /** The starter database, copied out of the assets on the first launch. */
    val puzzleDatabase = PuzzleDatabaseProvider(appScope, Dispatchers.IO) {
        val installer = StarterDatabaseInstaller.forApp(app)
        installer.install()
        SqlitePuzzleDatabase.open(installer.databaseFile)
    }.also { it.start() }

    /** The player's rating and attempts, in the normal database folder (backed up). */
    val progress = ProgressRepository(ProgressDatabase.open(app))

    /** Unseen puzzles near the player's rating. */
    val puzzleSupplier: PuzzleSupplier = RatedPuzzleSupplier(
        database = { puzzleDatabase.database() },
        progress = progress,
    )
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
