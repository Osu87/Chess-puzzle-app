package io.github.osu87.chesspuzzles.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
import io.github.osu87.chesspuzzles.data.settings.SettingChange
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.data.settings.SettingsRepository
import io.github.osu87.chesspuzzles.ui.about.AboutScreen
import io.github.osu87.chesspuzzles.ui.about.LicenseScreen
import io.github.osu87.chesspuzzles.ui.analysis.AnalysisScreen
import io.github.osu87.chesspuzzles.ui.analysis.AnalysisViewModel
import io.github.osu87.chesspuzzles.ui.home.HomeData
import io.github.osu87.chesspuzzles.ui.packs.PacksScreen
import io.github.osu87.chesspuzzles.ui.packs.PacksViewModel
import io.github.osu87.chesspuzzles.ui.home.HomeScreen
import io.github.osu87.chesspuzzles.ui.practice.PracticeScreen
import io.github.osu87.chesspuzzles.ui.practice.PracticeViewModel
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleMode
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleScreen
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleViewModel
import io.github.osu87.chesspuzzles.ui.review.ReviewListScreen
import io.github.osu87.chesspuzzles.ui.feedback.ProvideMoveSounds
import io.github.osu87.chesspuzzles.ui.settings.BackupSection
import io.github.osu87.chesspuzzles.ui.settings.BackupViewModel
import io.github.osu87.chesspuzzles.ui.settings.SettingsScreen
import io.github.osu87.chesspuzzles.ui.settings.boardTheme
import io.github.osu87.chesspuzzles.ui.stats.StatsScreen
import io.github.osu87.chesspuzzles.ui.stats.StatsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    /** The downloadable puzzle packs. */
    @Serializable
    data object Packs

    /** The app's version, credits and licences. */
    @Serializable
    data object About

    /** The full text of the licence in the asset [file] (`licenses/...`). */
    @Serializable
    data class License(val file: String)

    /** Debug builds only. */
    @Serializable
    data object BoardDemo
}

/**
 * The whole app: Home, rated puzzles, the theme and opening list and its puzzles, the review list
 * and its puzzles, the analysis board of a finished puzzle, the statistics, Settings with the
 * puzzle packs, About and the licence texts, and in debug builds the board demo. While reviews are switched off
 * the review destinations close themselves, so none can be shown.
 *
 * @param initialSettings the settings as already read, used until the screens read them themselves
 */
@Composable
fun ChessPuzzlesAppUi(initialSettings: Settings = SettingsRepository.DEFAULTS) {
    val container = LocalContext.current.appContainer
    val navController = rememberNavController()
    // Starts from the settings already read, so no board shows the default look for a frame first.
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialSettings)

    val openAnalysis: (String) -> Unit = { id -> navController.navigate(Routes.Analysis(id)) { launchSingleTop = true } }

    // One sound player for every screen, made only while sounds are on.
    ProvideMoveSounds(enabled = settings.sounds) {
        NavHost(navController = navController, startDestination = Routes.Home) {
            composable<Routes.Home> {
                val status by container.puzzleDatabase.status.collectAsStateWithLifecycle()
                // Null until the rating, the setting and the list are all read, so Home appears in
                // one piece (and the review button never flashes up while reviews are off).
                val homeFlow = remember {
                    combine(container.progress.rating, container.settings.settings, container.progress.reviewItems) {
                            rating, current, items ->
                        HomeData(rating, if (current.reviewsEnabled) items.size else null)
                    }
                }
                val home by homeFlow.collectAsStateWithLifecycle(initialValue = null)
                HomeScreen(
                    databaseStatus = status,
                    home = home,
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
                        playerRating = container.progress.rating,
                        lookBack = container.lookBack,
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
                        playerRating = container.progress.rating,
                        lookBack = container.lookBack,
                        origin = mode.origin,
                        originTag = mode.originTag,
                    )
                }
                PuzzleScreen(viewModel, settings, mode = mode, onBack = { navController.popBackStack() }, onAnalyse = openAnalysis)
            }
            composable<Routes.ReviewList> {
                val reviewsEnabled = rememberReviewsEnabled(container.settings) { navController.popBackStack() }
                val items by container.progress.reviewItems.collectAsStateWithLifecycle(initialValue = null)
                val packsState by container.packs.state.collectAsStateWithLifecycle()
                // Puzzles of a pack that is not on the phone (deleted, or not downloaded again after
                // a restore) stay on the list, marked, and can't be opened until the pack is back.
                val missing by produceState(emptySet<String>(), items, packsState.installed) {
                    val ids = items.orEmpty().map { it.puzzleId }
                    value = if (ids.isEmpty()) {
                        emptySet()
                    } else {
                        val database = container.puzzleDatabase.database()
                        withContext(Dispatchers.IO) { ids.filterTo(HashSet()) { database.puzzle(it) == null } }
                    }
                }
                if (reviewsEnabled == true) {
                    ReviewListScreen(
                        items = items,
                        missing = missing,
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
                        playerRating = container.progress.rating,
                        lookBack = container.lookBack,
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
                    graphAxis = settings.graphAxis,
                    onGraphAxis = { axis ->
                        container.appScope.launch { container.settings.apply(SettingChange.RatingGraphAxis(axis)) }
                    },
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
                val backupViewModel = viewModel { BackupViewModel(container.backups, container.appScope) }
                SettingsScreen(
                    backup = { BackupSection(backupViewModel) },
                    settings = settings,
                    onChange = { change -> container.appScope.launch { container.settings.apply(change) } },
                    onAbout = { navController.navigate(Routes.About) { launchSingleTop = true } },
                    onPacks = { navController.navigate(Routes.Packs) { launchSingleTop = true } },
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
            composable<Routes.Packs> {
                // Opening the screen reads the pack index (the network), once per visit.
                val viewModel = viewModel { PacksViewModel(container.packs) }
                val state by viewModel.state.collectAsStateWithLifecycle()
                val testAddressFlow = container.packSource.testAddress
                val testAddress = testAddressFlow?.collectAsStateWithLifecycle(initialValue = "")
                PacksScreen(
                    state = state,
                    onRetry = viewModel::refresh,
                    onDownload = viewModel::download,
                    onCancel = viewModel::cancel,
                    onDelete = viewModel::delete,
                    onDismissMessage = viewModel::dismissMessage,
                    debugAddress = testAddress?.value,
                    onSaveDebugAddress = if (testAddressFlow != null) {
                        { address ->
                            container.appScope.launch {
                                container.packSource.setTestAddress(address)
                                container.packs.refresh()
                            }
                        }
                    } else {
                        null
                    },
                )
            }
            composable<Routes.About> {
                AboutScreen(
                    versionName = BuildConfig.VERSION_NAME,
                    onLicense = { file -> navController.navigate(Routes.License(file)) { launchSingleTop = true } },
                )
            }
            composable<Routes.License> { entry ->
                LicenseScreen(entry.toRoute<Routes.License>().file)
            }
            if (BuildConfig.DEBUG) {
                composable<Routes.BoardDemo> { BoardDemoScreen(theme = settings.boardTheme()) }
            }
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
