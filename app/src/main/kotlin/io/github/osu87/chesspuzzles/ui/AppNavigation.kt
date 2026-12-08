package io.github.osu87.chesspuzzles.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.osu87.chesspuzzles.BuildConfig
import io.github.osu87.chesspuzzles.appContainer
import io.github.osu87.chesspuzzles.data.settings.SettingsRepository
import io.github.osu87.chesspuzzles.ui.home.HomeScreen
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleScreen
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleViewModel
import io.github.osu87.chesspuzzles.ui.settings.SettingsScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The app's screens, as Navigation Compose routes. */
object Routes {
    @Serializable
    data object Home

    @Serializable
    data object Puzzle

    @Serializable
    data object Settings

    /** Debug builds only. */
    @Serializable
    data object BoardDemo
}

/** The whole app: Home, Puzzle and Settings, and in debug builds the board demo. */
@Composable
fun ChessPuzzlesAppUi() {
    val container = LocalContext.current.appContainer
    val navController = rememberNavController()
    val settings by container.settings.settings.collectAsStateWithLifecycle(SettingsRepository.DEFAULTS)

    NavHost(navController = navController, startDestination = Routes.Home) {
        composable<Routes.Home> {
            val status by container.puzzleDatabase.status.collectAsStateWithLifecycle()
            val rating by container.progress.rating.collectAsStateWithLifecycle(initialValue = null)
            HomeScreen(
                databaseStatus = status,
                rating = rating,
                onPlay = { navController.navigate(Routes.Puzzle) { launchSingleTop = true } },
                onSettings = { navController.navigate(Routes.Settings) { launchSingleTop = true } },
                onRetry = container.puzzleDatabase::start,
            )
        }
        composable<Routes.Puzzle> {
            val viewModel = viewModel {
                PuzzleViewModel(
                    supplier = container.puzzleSupplier,
                    recorder = container.progress,
                    recordScope = container.appScope,
                )
            }
            PuzzleScreen(viewModel, settings)
        }
        composable<Routes.Settings> {
            SettingsScreen(
                settings = settings,
                onShowCoordinates = { show -> container.appScope.launch { container.settings.setShowCoordinates(show) } },
                onAnimatePieces = { animate -> container.appScope.launch { container.settings.setAnimatePieces(animate) } },
                onBoardDemo = if (BuildConfig.DEBUG) {
                    { navController.navigate(Routes.BoardDemo) { launchSingleTop = true } }
                } else {
                    null
                },
            )
        }
        if (BuildConfig.DEBUG) {
            composable<Routes.BoardDemo> { BoardDemoScreen() }
        }
    }
}
