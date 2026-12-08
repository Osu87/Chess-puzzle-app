package io.github.osu87.chesspuzzles.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.osu87.chesspuzzles.BuildConfig
import io.github.osu87.chesspuzzles.appContainer
import io.github.osu87.chesspuzzles.data.puzzles.PracticeTag
import io.github.osu87.chesspuzzles.data.puzzles.TagKind
import io.github.osu87.chesspuzzles.data.settings.SettingsRepository
import io.github.osu87.chesspuzzles.ui.analysis.AnalysisScreen
import io.github.osu87.chesspuzzles.ui.analysis.AnalysisViewModel
import io.github.osu87.chesspuzzles.ui.home.HomeScreen
import io.github.osu87.chesspuzzles.ui.practice.PracticeScreen
import io.github.osu87.chesspuzzles.ui.practice.PracticeViewModel
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleMode
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleScreen
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleViewModel
import io.github.osu87.chesspuzzles.ui.review.ReviewListScreen
import io.github.osu87.chesspuzzles.ui.settings.SettingsScreen
import io.github.osu87.chesspuzzles.ui.stats.StatsScreen
import io.github.osu87.chesspuzzles.ui.stats.StatsViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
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

    /** The theme and opening list. */
    @Serializable
    data object Practice

    /** Puzzles with one tag. [kind] is a [TagKind.code]; [label] is the tag's name to show. */
    @Serializable
    data class PracticePuzzles(val kind: String, val tag: String, val label: String)

    /** The review list. */
    @Serializable
    data object ReviewList

    /** Review puzzles, oldest first, or the puzzle [startWith] first. */
    @Serializable
    data class ReviewPuzzles(val startWith: String? = null)

    /** The statistics. */
    @Serializable
    data object Statistics

    /** The analysis board of the finished puzzle [puzzleId]. */
    @Serializable
    data class Analysis(val puzzleId: String)

    /** Debug builds only. */
    @Serializable
    data object BoardDemo
}

/**
 * The whole app: Home, rated puzzles, the theme and opening list and its puzzles, the review list
 * and its puzzles, the analysis board of a finished puzzle, the statistics, Settings, and in debug
 * builds the board demo. While reviews are switched off
 * the review destinations close themselves, so none can be shown.
 */
@Composable
fun ChessPuzzlesAppUi() {
    val container = LocalContext.current.appContainer
    val navController = rememberNavController()
    val settings by container.settings.settings.collectAsStateWithLifecycle(SettingsRepository.DEFAULTS)

    val openAnalysis: (String) -> Unit = { id -> navController.navigate(Routes.Analysis(id)) { launchSingleTop = true } }

    NavHost(navController = navController, startDestination = Routes.Home) {
        composable<Routes.Home> {
            val status by container.puzzleDatabase.status.collectAsStateWithLifecycle()
            val rating by container.progress.rating.collectAsStateWithLifecycle(initialValue = null)
            // Null until the real setting is read, so the review button never flashes up while off.
            val reviewCountFlow = remember {
                combine(container.settings.settings, container.progress.reviewItems) { current, items ->
                    if (current.reviewsEnabled) items.size else null
                }
            }
            val reviewCount by reviewCountFlow.collectAsStateWithLifecycle(initialValue = null)
            HomeScreen(
                databaseStatus = status,
                rating = rating,
                reviewCount = reviewCount,
                onPlay = { navController.navigate(Routes.Puzzle) { launchSingleTop = true } },
                onPractice = { navController.navigate(Routes.Practice) { launchSingleTop = true } },
                onReview = { navController.navigate(Routes.ReviewList) { launchSingleTop = true } },
                onStatistics = { navController.navigate(Routes.Statistics) { launchSingleTop = true } },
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
            PuzzleScreen(viewModel, settings, onBack = { navController.popBackStack() }, onAnalyse = openAnalysis)
        }
        composable<Routes.Practice> {
            val viewModel = viewModel { PracticeViewModel(container.practiceCatalogue::catalogue) }
            PracticeScreen(
                viewModel = viewModel,
                onChoose = { choice ->
                    navController.navigate(Routes.PracticePuzzles(choice.tag.kind.code, choice.tag.name, choice.name)) {
                        launchSingleTop = true
                    }
                },
            )
        }
        composable<Routes.PracticePuzzles> { entry ->
            val route = entry.toRoute<Routes.PracticePuzzles>()
            val kind = TagKind.of(route.kind)
            if (kind == null) {
                LaunchedEffect(Unit) { navController.popBackStack() }
                return@composable
            }
            val mode = PuzzleMode.Practice(PracticeTag(kind, route.tag), route.label)
            val viewModel = viewModel {
                PuzzleViewModel(
                    supplier = container.practiceSupplier(mode.tag),
                    recorder = container.progress,
                    recordScope = container.appScope,
                    origin = mode.origin,
                    originTag = mode.originTag,
                )
            }
            PuzzleScreen(viewModel, settings, mode = mode, onBack = { navController.popBackStack() }, onAnalyse = openAnalysis)
        }
        composable<Routes.ReviewList> {
            val reviewsEnabled = rememberReviewsEnabled(container.settings) { navController.popBackStack() }
            val items by container.progress.reviewItems.collectAsStateWithLifecycle(initialValue = null)
            if (reviewsEnabled == true) {
                ReviewListScreen(
                    items = items,
                    onStart = { navController.navigate(Routes.ReviewPuzzles()) { launchSingleTop = true } },
                    onOpen = { item -> navController.navigate(Routes.ReviewPuzzles(item.puzzleId)) { launchSingleTop = true } },
                )
            }
        }
        composable<Routes.ReviewPuzzles> { entry ->
            val route = entry.toRoute<Routes.ReviewPuzzles>()
            val reviewsEnabled = rememberReviewsEnabled(container.settings) { navController.popBackStack() }
            val viewModel = viewModel {
                PuzzleViewModel(
                    supplier = container.reviewSupplier(route.startWith),
                    recorder = container.progress,
                    recordScope = container.appScope,
                    origin = PuzzleMode.Review.origin,
                )
            }
            if (reviewsEnabled == true) {
                PuzzleScreen(
                    viewModel,
                    settings,
                    mode = PuzzleMode.Review,
                    onBack = { navController.popBackStack() },
                    onAnalyse = openAnalysis,
                )
            }
        }
        composable<Routes.Statistics> {
            val viewModel = viewModel {
                StatsViewModel(
                    attempts = container.progress.attempts,
                    savedCounts = container.progress.periodCounts,
                    rating = container.progress.rating,
                    refreshCounts = container.progress::refreshCounts,
                )
            }
            val state by viewModel.state.collectAsStateWithLifecycle()
            StatsScreen(
                state = state,
                onPlay = {
                    navController.navigate(Routes.Puzzle) {
                        popUpTo(Routes.Home)
                        launchSingleTop = true
                    }
                },
            )
        }
        composable<Routes.Analysis> { entry ->
            val route = entry.toRoute<Routes.Analysis>()
            val viewModel = viewModel {
                AnalysisViewModel(
                    loadPuzzle = { container.puzzleDatabase.database().puzzle(route.puzzleId) },
                    engine = container.newEngine(),
                )
            }
            AnalysisScreen(viewModel, settings, onBack = { navController.popBackStack() })
        }
        composable<Routes.Settings> {
            SettingsScreen(
                settings = settings,
                onShowCoordinates = { show -> container.appScope.launch { container.settings.setShowCoordinates(show) } },
                onAnimatePieces = { animate -> container.appScope.launch { container.settings.setAnimatePieces(animate) } },
                onReviewsEnabled = { enabled -> container.appScope.launch { container.settings.setReviewsEnabled(enabled) } },
                onBoardDemo = if (BuildConfig.DEBUG) {
                    { navController.navigate(Routes.BoardDemo) { launchSingleTop = true } }
                } else {
                    null
                },
                onSeedHistory = if (BuildConfig.DEBUG) {
                    container::replaceWithMadeUpHistory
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

/**
 * Whether reviews are switched on: null until the setting is read. When it is off, [onOff] runs
 * (the review destinations use it to close themselves).
 */
@Composable
private fun rememberReviewsEnabled(settings: SettingsRepository, onOff: () -> Unit): Boolean? {
    val flow = remember(settings) { settings.settings.map { it.reviewsEnabled } }
    val enabled by flow.collectAsStateWithLifecycle(initialValue = null)
    val currentOnOff by rememberUpdatedState(onOff)
    LaunchedEffect(enabled) { if (enabled == false) currentOnOff() }
    return enabled
}
