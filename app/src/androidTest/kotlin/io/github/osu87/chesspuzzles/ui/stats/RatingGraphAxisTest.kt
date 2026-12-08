package io.github.osu87.chesspuzzles.ui.stats

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.stats.PeriodCounts
import io.github.osu87.chesspuzzles.data.progress.MadeUpHistory
import io.github.osu87.chesspuzzles.data.settings.GraphAxis
import io.github.osu87.chesspuzzles.data.settings.SettingChange
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.data.settings.SettingsRepository
import io.github.osu87.chesspuzzles.ui.board.BoardThemes
import io.github.osu87.chesspuzzles.ui.board.PieceSetCatalog
import io.github.osu87.chesspuzzles.ui.theme.ChessPuzzlesTheme
import java.io.File
import java.time.ZoneId
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The rating graph's choice of puzzles or dates: it redraws at once and is remembered. */
@RunWith(AndroidJUnit4::class)
class RatingGraphAxisTest {

    @get:Rule
    val rule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val file = File(context.filesDir, "datastore/rating-graph-axis-test.preferences_pb")
    private val scopes = ArrayList<CoroutineScope>()

    @Before
    fun startClean() {
        file.delete()
    }

    @After
    fun closeAndDelete() {
        closeStores()
        file.delete()
    }

    private fun closeStores() {
        scopes.forEach { it.cancel() }
        scopes.clear()
        // Only one DataStore may be open on a file: let the last one close before the next.
        Thread.sleep(100)
    }

    private fun repository(): SettingsRepository {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scopes += scope
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        return SettingsRepository(store, BoardThemes.ids, PieceSetCatalog.SHIPPED_IDS.toSet())
    }

    /** Four months of made-up puzzles, with busy and quiet days. */
    private fun summary(): StatsSummary {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        var next = 0
        val history = MadeUpHistory.generate(count = 300, days = 120, endEpochMs = now, zone = zone, random = Random(7)) { rating ->
            Puzzle("p${next++}", "8/8/8/8/8/8/8/8 w - - 0 1", listOf("a2a3", "a7a6"), rating, 80, 90, 1000, listOf("fork"), emptyList(), "")
        }
        return StatsSummary.of(history.attempts, PeriodCounts(emptyMap(), emptyMap(), emptyMap()), history.rating, zone, now)
    }

    private fun show(repository: SettingsRepository, summary: StatsSummary) {
        rule.setContent {
            val settings by repository.settings.collectAsState(Settings())
            val scope = rememberCoroutineScope()
            ChessPuzzlesTheme {
                StatsScreen(
                    state = StatsUiState.Ready(summary),
                    onPlay = {},
                    graphAxis = settings.graphAxis,
                    onGraphAxis = { axis -> scope.launch { repository.apply(SettingChange.RatingGraphAxis(axis)) } },
                )
            }
        }
    }

    private fun axisDescription(): String =
        rule.onNodeWithTag(StatsTestTags.Graph).fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    private fun graphPicture(): Bitmap = rule.onNodeWithTag(StatsTestTags.Graph).captureToImage().asAndroidBitmap()

    private fun Bitmap.samePixels(other: Bitmap): Boolean {
        if (width != other.width || height != other.height) return false
        val a = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
        val b = IntArray(width * height).also { other.getPixels(it, 0, width, 0, 0, width, height) }
        return a.contentEquals(b)
    }

    @Test
    fun switchingRedrawsTheGraphAndTheChoiceIsRemembered() {
        val repository = repository()
        show(repository, summary())
        rule.onNodeWithTag(StatsTestTags.Graph).performScrollTo()
        rule.waitForIdle()
        assertEquals("Along the bottom: puzzles done", axisDescription())
        val byPuzzles = graphPicture()

        rule.onNodeWithTag(StatsTestTags.graphAxis(GraphAxis.Dates)).performClick()
        rule.waitUntil(5_000) { axisDescription().startsWith("Along the bottom: dates, from ") }
        rule.waitForIdle()
        val byDates = graphPicture()
        assertFalse(byPuzzles.samePixels(byDates), "the graph was not redrawn")
        rule.onNodeWithTag(StatsTestTags.GraphCaption).assertExists()
        val caption = rule.onNodeWithTag(StatsTestTags.GraphCaption).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
        assertTrue("dates along the bottom" in caption, caption)

        // Back to puzzles draws the first picture again.
        rule.onNodeWithTag(StatsTestTags.graphAxis(GraphAxis.Puzzles)).performClick()
        rule.waitUntil(5_000) { axisDescription() == "Along the bottom: puzzles done" }
        rule.waitForIdle()
        assertTrue(byPuzzles.samePixels(graphPicture()))

        rule.onNodeWithTag(StatsTestTags.graphAxis(GraphAxis.Dates)).performClick()
        rule.waitUntil(5_000) { axisDescription().startsWith("Along the bottom: dates") }
        closeStores()
        assertEquals(GraphAxis.Dates, runBlocking { repository().settings.first().graphAxis })
    }

    @Test
    fun aSavedChoiceOfDatesIsShownStraightAway() {
        runBlocking { repository().setGraphAxis(GraphAxis.Dates) }
        closeStores()
        show(repository(), summary())
        rule.onNodeWithTag(StatsTestTags.Graph).performScrollTo()
        rule.waitUntil(5_000) { axisDescription().startsWith("Along the bottom: dates, from ") }
    }
}
