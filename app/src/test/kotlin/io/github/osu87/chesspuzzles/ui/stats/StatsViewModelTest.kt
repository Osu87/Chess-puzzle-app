package io.github.osu87.chesspuzzles.ui.stats

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.core.stats.PeriodCounts
import io.github.osu87.chesspuzzles.core.stats.SuccessOrder
import io.github.osu87.chesspuzzles.core.stats.TagKind
import io.github.osu87.chesspuzzles.core.stats.activityCounts
import io.github.osu87.chesspuzzles.core.stats.averageTries
import io.github.osu87.chesspuzzles.core.stats.ratingGraph
import io.github.osu87.chesspuzzles.core.stats.streaks
import io.github.osu87.chesspuzzles.core.stats.successRates
import io.github.osu87.chesspuzzles.data.progress.CountsBasis
import io.github.osu87.chesspuzzles.data.progress.STOCKHOLM
import io.github.osu87.chesspuzzles.data.progress.SavedCounts
import io.github.osu87.chesspuzzles.data.progress.localTime
import io.github.osu87.chesspuzzles.data.progress.madeUpAttempt
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

/**
 * A made-up history through [StatsViewModel]: every number on the screen comes from the right
 * `core.stats` function with the right defaults, and follows new attempts.
 *
 * "Now" is Saturday 2 January 2027, 15:00 in Stockholm, inside week 2026-W53 (Monday 28 December
 * to Sunday 3 January), which crosses into the new year.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModelTest {

    private val now = localTime("2027-01-02T15:00")
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    /**
     * 31 rated puzzles every 4 hours from Sunday 27 December 2026 09:00 to 1 January 09:00, cycling
     * fork / pin / skewer; one endgame loss in November; three review wins of pin puzzles, one on
     * 1 January and two today.
     */
    private val history: List<PuzzleAttempt> = buildList {
        add(madeUpAttempt(localTime("2026-11-15T12:00"), PuzzleResult.LOSS, themes = listOf("endgame"), ratingAfter = 1480.0))
        val fork = "WWWWWWDWWWLW"
        val pin = "WLLWDLWLLL"
        val skewer = "WWWWWWWWW"
        val sequence = ArrayList<Pair<String, Char>>()
        for (i in 0 until 12) {
            if (i < fork.length) sequence.add("fork" to fork[i])
            if (i < pin.length) sequence.add("pin" to pin[i])
            if (i < skewer.length) sequence.add("skewer" to skewer[i])
        }
        var rating = 1480.0
        val start = localTime("2026-12-27T09:00")
        sequence.forEachIndexed { i, (theme, code) ->
            val result = when (code) {
                'W' -> PuzzleResult.WIN
                'D' -> PuzzleResult.DRAW
                else -> PuzzleResult.LOSS
            }
            rating += when (result) {
                PuzzleResult.WIN -> 6.0
                PuzzleResult.DRAW -> 1.0
                PuzzleResult.LOSS -> -9.0
            }
            add(madeUpAttempt(start + i * 4 * 3_600_000L, result, themes = listOf(theme, "middlegame"), ratingAfter = rating))
        }
        for (time in listOf("2027-01-01T20:00", "2027-01-02T10:00", "2027-01-02T11:00")) {
            add(madeUpAttempt(localTime(time), PuzzleResult.WIN, PuzzleOrigin.REVIEW, themes = listOf("pin"), ratingAfter = rating))
        }
    }.shuffled(kotlin.random.Random(7))

    private val rating = PlayerRating(1541.0, 90.0, 0.06)

    private class Fixture(
        val attempts: MutableStateFlow<List<PuzzleAttempt>>,
        val saved: MutableStateFlow<PeriodCounts>,
        val viewModel: StatsViewModel,
        var refreshes: Int,
    )

    private fun TestScope.fixture(attempts: List<PuzzleAttempt>): Fixture {
        val attemptFlow = MutableStateFlow(attempts)
        val saved = MutableStateFlow(SavedCounts.rebuild(attempts, CountsBasis(STOCKHOLM)))
        lateinit var fixture: Fixture
        val viewModel = StatsViewModel(
            attempts = attemptFlow,
            savedCounts = saved,
            rating = MutableStateFlow(rating),
            refreshCounts = { fixture.refreshes++ },
            zone = { STOCKHOLM },
            now = { now },
            computeOn = dispatcher,
        )
        fixture = Fixture(attemptFlow, saved, viewModel, 0)
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()
        return fixture
    }

    private fun Fixture.summary(): StatsSummary = assertIs<StatsUiState.Ready>(viewModel.state.value).summary

    @Test
    fun everyNumberComesFromTheCoreFunctionsWithTheirDefaults() = runTest(dispatcher) {
        val f = fixture(history)
        val summary = f.summary()
        assertEquals(1, f.refreshes)

        assertEquals(activityCounts(history, STOCKHOLM, now), summary.activity)
        assertEquals(streaks(history), summary.streaks)
        assertEquals(averageTries(history), summary.averageTries)
        assertEquals(RatingCharts.of(ratingGraph(history)), summary.chart)
        assertEquals(successRates(history, TagKind.THEMES, SuccessOrder.STRONGEST_FIRST), summary.themes.map { it.success })
        assertEquals(rating, summary.rating)
    }

    @Test
    fun theNumbersMatchTheHistoryWorkedOutByHand() = runTest(dispatcher) {
        val summary = fixture(history).summary()

        // 31 rated + 1 in November + 3 reviews; reviews count as puzzles done.
        assertEquals(35, summary.activity.completed)
        assertEquals(2, summary.activity.today)
        // Four on Sunday 27 December fall in week 52; the other 27 rated and all 3 reviews in week 53.
        assertEquals(30, summary.activity.thisWeek)
        // 1 January: rated at 01:00, 05:00 and 09:00, and the 3 reviews.
        assertEquals(6, summary.activity.thisMonth)

        // Only themes with at least 10 puzzles, reviews left out: pin is 3 of 10, not 6 of 13.
        val byTag = summary.themes.associate { it.success.tag to it.success }
        assertEquals(setOf("middlegame", "fork", "pin"), byTag.keys)
        assertEquals(3, byTag.getValue("pin").wins)
        assertEquals(10, byTag.getValue("pin").attempts)
        assertEquals(10, byTag.getValue("fork").wins)
        assertEquals(12, byTag.getValue("fork").attempts)
        assertEquals(listOf("Fork"), summary.strongest.map { it.name }.take(1))
        assertEquals(listOf("Pin"), summary.weakest.map { it.name })
        assertTrue(summary.strongest.none { it in summary.weakest })

        // Reviews are left out of the average tries: with them it would be lower.
        assertNotEquals(averageTries(history, includeReviews = true), summary.averageTries)

        // The graph: the starting point and one per non-review puzzle.
        assertEquals(32, summary.chart.lastPuzzle)
        assertEquals(1480.0 + 22 * 6.0 + 2 * 1.0 - 7 * 9.0, summary.chart.points.last().rating)
        assertEquals(history.filter { it.origin != PuzzleOrigin.REVIEW }.maxOf { it.playerRatingAfter }, summary.highestRating)
    }

    @Test
    fun theRecentHistoryComesFromTheSavedCounts() = runTest(dispatcher) {
        val summary = fixture(history).summary()
        assertEquals(StatsSummary.DAYS_SHOWN, summary.lastDays.size)
        assertEquals(PeriodBar(LocalDate.of(2027, 1, 2), 2), summary.lastDays.last())
        assertEquals(LocalDate.of(2026, 12, 20), summary.lastDays.first().start)
        assertEquals(listOf(30, 4, 0, 0), summary.lastWeeks.map { it.puzzles })
        assertEquals(LocalDate.of(2026, 12, 28), summary.lastWeeks.first().start)
        assertEquals(listOf(6, 28, 1, 0, 0, 0), summary.lastMonths.map { it.puzzles })
        assertEquals(LocalDate.of(2026, 12, 1), summary.lastMonths[1].start)
    }

    @Test
    fun aNewPlayerSeesTheEmptyState() = runTest(dispatcher) {
        val summary = fixture(emptyList()).summary()
        assertTrue(summary.isEmpty)
        assertEquals(emptyList(), summary.themes)
        assertEquals(null, summary.averageTries)
        assertEquals(null, summary.highestRating)
    }

    @Test
    fun aNewPuzzleUpdatesTheScreen() = runTest(dispatcher) {
        val f = fixture(history)
        val before = f.summary()
        val solved = madeUpAttempt(localTime("2027-01-02T14:30"), PuzzleResult.WIN, themes = listOf("fork"), ratingAfter = 1600.0)
        val after = history + solved
        f.attempts.value = after
        f.saved.value = SavedCounts.rebuild(after, CountsBasis(STOCKHOLM))
        advanceUntilIdle()
        val summary = f.summary()
        assertEquals(before.activity.today + 1, summary.activity.today)
        assertEquals(before.activity.completed + 1, summary.activity.completed)
        assertEquals(streaks(after), summary.streaks)
        assertEquals(before.chart.lastPuzzle + 1, summary.chart.lastPuzzle)
        assertEquals(1600.0, summary.highestRating)
        assertEquals(3, summary.lastDays.last().puzzles)
    }
}
