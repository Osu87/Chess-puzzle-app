package io.github.osu87.chesspuzzles.data.progress

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.appContainer
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.Glicko2
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The progress database with real Room and SQLite files. On the emulator. */
@RunWith(AndroidJUnit4::class)
class ProgressDatabaseTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "progress-test.db"
    private lateinit var database: ProgressDatabase
    private lateinit var repository: ProgressRepository
    private val stockholm: ZoneId = ZoneId.of("Europe/Stockholm")
    private var zone: ZoneId = stockholm

    @Before
    fun open() {
        context.deleteDatabase(name)
        reopen(first = true)
    }

    @After
    fun close() {
        database.close()
        context.deleteDatabase(name)
    }

    private fun reopen(first: Boolean = false) {
        if (!first) database.close()
        database = ProgressDatabase.open(context, name)
        repository = ProgressRepository(database) { zone }
    }

    private fun puzzle(id: String, rating: Int = 1500) = Puzzle(
        id = id, fen = "1k6/8/1K6/8/8/8/2Q5/7R b - - 0 1", moves = listOf("b8a8", "h1h8"), rating = rating,
        ratingDeviation = 80, popularity = 90, plays = 100, themes = listOf("mate", "mateIn1"),
        openingTags = emptyList(), gameUrl = "",
    )

    private fun decided(
        id: String,
        result: PuzzleResult,
        at: Long,
        origin: PuzzleOrigin = PuzzleOrigin.RATED,
        rating: Int = 1500,
    ) = DecidedResult(puzzle(id, rating), result, tries = if (result == PuzzleResult.LOSS) 2 else 1,
        hintUsed = result == PuzzleResult.DRAW, solutionShown = false, origin = origin,
        originTag = if (origin == PuzzleOrigin.THEME) "mate" else null, atEpochMs = at)

    @Test
    fun aNewPlayerIs1500With350And006() = runBlocking {
        assertEquals(PlayerRating(1500.0, 350.0, 0.06), repository.currentRating())
        assertEquals(PlayerRating.NEW_PLAYER, repository.rating.first())
        assertEquals(emptyList(), repository.allAttempts())
        assertEquals(emptySet(), repository.seenPuzzleIds())
    }

    @Test
    fun theHistoryReadsBackwardsByCompletionTimeAndCanLeaveOneOut() = runBlocking {
        val a = repository.recordResult(decided("aaaaa", PuzzleResult.LOSS, at = 1_000))
        repository.recordResult(decided("bbbbb", PuzzleResult.WIN, at = 2_000))
        val c = repository.recordResult(decided("ccccc", PuzzleResult.WIN, at = 2_000))
        // Finishing "aaaaa" later moves it to the newest.
        repository.finishAttempt(a.attemptId, AttemptFinish(tries = 2, hintUsed = false, solutionShown = true, completedAtEpochMs = 3_000))
        val before = repository.allAttempts()

        assertEquals(listOf("aaaaa", "ccccc", "bbbbb", null), (0..3).map { repository.attemptBack(it, null)?.puzzleId })
        assertEquals(true, repository.attemptBack(0, null)?.solutionShown)
        assertEquals(listOf("ccccc", "bbbbb", null), (0..2).map { repository.attemptBack(it, a.attemptId)?.puzzleId })
        assertEquals(listOf("aaaaa", "bbbbb"), (0..1).map { repository.attemptBack(it, c.attemptId)?.puzzleId })
        assertEquals(null, repository.attemptBack(-1, null))
        assertEquals(before, repository.allAttempts(), "reading changes nothing")
    }

    @Test
    fun theRatingAndAttemptsSurviveClosingAndReopening() = runBlocking {
        val first = repository.recordResult(decided("aaaaa", PuzzleResult.WIN, at = 1_000))
        val second = repository.recordResult(decided("bbbbb", PuzzleResult.LOSS, at = 2_000, rating = 1700))
        repository.finishAttempt(second.attemptId, AttemptFinish(tries = 3, hintUsed = true, solutionShown = true, completedAtEpochMs = 2_500))
        repository.recordResult(decided("ccccc", PuzzleResult.DRAW, at = 3_000, origin = PuzzleOrigin.THEME))
        val before = repository.allAttempts()
        val rating = repository.currentRating()

        reopen()

        assertEquals(rating, repository.currentRating())
        assertEquals(rating, repository.rating.first())
        val attempts = repository.allAttempts()
        assertEquals(before, attempts)
        assertEquals(listOf("aaaaa", "bbbbb", "ccccc"), attempts.map { it.puzzleId })
        assertEquals(listOf(1_000L, 2_500L, 3_000L), attempts.map { it.completedAtEpochMs })
        assertEquals(listOf(PuzzleResult.WIN, PuzzleResult.LOSS, PuzzleResult.DRAW), attempts.map { it.result })
        assertEquals(listOf(1, 3, 1), attempts.map { it.tries })
        assertEquals(listOf(false, true, true), attempts.map { it.hintUsed })
        assertEquals(listOf(false, true, false), attempts.map { it.solutionShown })
        assertEquals("mate", attempts[2].originTag)
        assertEquals(listOf("mate", "mateIn1"), attempts[0].themes)
        assertEquals(1700, attempts[1].puzzleRating)

        // Each attempt's rating after is the Glicko-2 step from the one before: the history explains
        // the rating.
        var expected = PlayerRating.NEW_PLAYER
        for (attempt in attempts) {
            expected = Glicko2.afterPuzzle(expected, attempt.puzzleRating, attempt.puzzleRatingDeviation, attempt.result)
            assertEquals(expected, PlayerRating(attempt.playerRatingAfter, attempt.playerDeviationAfter, attempt.playerVolatilityAfter))
        }
        assertEquals(expected, rating)
        assertEquals(first.ratingAfter.rating, attempts[0].playerRatingAfter)
        assertEquals(repository.attempts.first(), attempts)
    }

    @Test
    fun seenIdsCoverEveryOriginAndAttemptsFilterByOrigin() = runBlocking {
        repository.recordResult(decided("aaaaa", PuzzleResult.LOSS, at = 1))
        repository.recordResult(decided("bbbbb", PuzzleResult.WIN, at = 2, origin = PuzzleOrigin.THEME))
        repository.recordResult(decided("aaaaa", PuzzleResult.WIN, at = 3, origin = PuzzleOrigin.REVIEW))
        reopen()
        assertEquals(setOf("aaaaa", "bbbbb"), repository.seenPuzzleIds())
        assertEquals(listOf(3L), repository.attemptsByOrigin(PuzzleOrigin.REVIEW).map { it.completedAtEpochMs })
        assertEquals(listOf("bbbbb"), repository.attempts(PuzzleOrigin.THEME).first().map { it.puzzleId })
    }

    @Test
    fun aReviewPuzzleIsStoredButLeavesTheRatingAlone() = runBlocking {
        repository.recordResult(decided("aaaaa", PuzzleResult.LOSS, at = 1))
        val rating = repository.currentRating()
        val review = repository.recordResult(decided("aaaaa", PuzzleResult.WIN, at = 2, origin = PuzzleOrigin.REVIEW))
        assertEquals(rating, review.ratingBefore)
        assertEquals(rating, review.ratingAfter)
        assertEquals(rating, repository.currentRating())
        assertEquals(rating.rating, repository.allAttempts().last().playerRatingAfter)
    }

    @Test
    fun theRatingAndTheAttemptChangeTogetherOrNotAtAll() = runBlocking {
        repository.recordResult(decided("aaaaa", PuzzleResult.WIN, at = 1))
        val rating = repository.currentRating()
        val attempts = repository.allAttempts()

        // Fails inside the transaction, after the attempt row is written and before the rating.
        assertFailsWith<IllegalStateException> {
            repository.record(decided("bbbbb", PuzzleResult.LOSS, at = 2)) { error("power cut") }
        }
        assertEquals(rating, repository.currentRating())
        assertEquals(attempts, repository.allAttempts())

        // And when it goes through, the new rating is exactly the attempt's rating after.
        val recorded = repository.recordResult(decided("bbbbb", PuzzleResult.LOSS, at = 2))
        assertEquals(recorded.ratingAfter, repository.currentRating())
        val last = repository.allAttempts().last()
        assertEquals(recorded.ratingAfter, PlayerRating(last.playerRatingAfter, last.playerDeviationAfter, last.playerVolatilityAfter))
        assertTrue(recorded.ratingAfter.rating < rating.rating)
    }

    @Test
    fun replaceAllSwapsEverything() = runBlocking {
        repository.recordResult(decided("aaaaa", PuzzleResult.WIN, at = 1))
        val imported = AttemptRecording.attempt(decided("zzzzz", PuzzleResult.DRAW, at = 9), PlayerRating(1800.0, 70.0, 0.05))
        repository.replaceAll(PlayerRating(1800.0, 70.0, 0.05), listOf(imported))
        reopen()
        assertEquals(PlayerRating(1800.0, 70.0, 0.05), repository.currentRating())
        assertEquals(listOf(imported), repository.allAttempts())
        assertEquals(setOf("zzzzz"), repository.seenPuzzleIds())
    }

    private fun time(text: String) = LocalDateTime.parse(text).atZone(stockholm).toInstant().toEpochMilli()

    private suspend fun assertCountsMatchARebuild() {
        assertEquals(SavedCounts.rebuild(repository.allAttempts(), CountsBasis(zone)), repository.currentPeriodCounts())
        assertEquals(repository.currentPeriodCounts(), repository.periodCounts.first())
    }

    @Test
    fun theSavedCountsAreWrittenWithTheAttemptInOneTransaction() = runBlocking {
        repository.recordResult(decided("aaaaa", PuzzleResult.WIN, at = time("2026-12-08T10:00")))
        assertCountsMatchARebuild()
        val counts = repository.currentPeriodCounts()
        assertEquals(mapOf("2026-12-08" to 1), counts.daily)

        // Fails inside the transaction after the attempt and the counts are written: neither is kept.
        assertFailsWith<IllegalStateException> {
            repository.record(decided("bbbbb", PuzzleResult.LOSS, at = time("2026-12-08T11:00"))) { error("power cut") }
        }
        assertEquals(counts, repository.currentPeriodCounts())
        assertEquals(1, repository.allAttempts().size)

        repository.recordResult(decided("bbbbb", PuzzleResult.LOSS, at = time("2026-12-08T11:00")))
        assertEquals(mapOf("2026-12-08" to 2), repository.currentPeriodCounts().daily)
        assertCountsMatchARebuild()
    }

    @Test
    fun theSavedCountsFollowFinishedPuzzlesAcrossAYearAndATimeZoneChange() = runBlocking {
        repository.recordResult(decided("aaaaa", PuzzleResult.WIN, at = time("2026-12-27T22:00")))
        val loss = repository.recordResult(decided("bbbbb", PuzzleResult.LOSS, at = time("2026-12-31T23:58")))
        repository.recordResult(decided("bbbbb", PuzzleResult.WIN, at = time("2027-01-01T00:20"), origin = PuzzleOrigin.REVIEW))
        repository.recordResult(decided("ccccc", PuzzleResult.WIN, at = time("2027-01-03T23:00"), origin = PuzzleOrigin.THEME))
        assertCountsMatchARebuild()
        assertEquals(mapOf("2026-W52" to 1, "2026-W53" to 3), repository.currentPeriodCounts().weekly)

        // The loss is finished after midnight: it moves into the new year.
        repository.finishAttempt(loss.attemptId, AttemptFinish(3, false, true, time("2027-01-01T00:02")))
        assertCountsMatchARebuild()
        assertEquals(mapOf("2026-12" to 1, "2027-01" to 3), repository.currentPeriodCounts().monthly)

        reopen()
        assertCountsMatchARebuild()

        // The phone moves to New Zealand: the counts are rebuilt for its days.
        zone = ZoneId.of("Pacific/Auckland")
        repository.refreshCounts()
        assertCountsMatchARebuild()
        assertEquals(mapOf("2026-12" to 1, "2027-01" to 3), repository.currentPeriodCounts().monthly)
        assertEquals(mapOf("2026-12-28" to 1, "2027-01-01" to 2, "2027-01-04" to 1), repository.currentPeriodCounts().daily)

        // And back, this time noticed by the next puzzle rather than by the statistics screen.
        zone = stockholm
        repository.recordResult(decided("ddddd", PuzzleResult.DRAW, at = time("2027-01-04T08:00")))
        assertCountsMatchARebuild()
        assertEquals(mapOf("2026-W52" to 1, "2026-W53" to 3, "2027-W01" to 1), repository.currentPeriodCounts().weekly)
    }

    @Test
    fun replacingAllProgressRebuildsTheCounts() = runBlocking {
        repository.recordResult(decided("aaaaa", PuzzleResult.WIN, at = time("2026-12-08T10:00")))
        val imported = AttemptRecording.attempt(decided("zzzzz", PuzzleResult.DRAW, at = time("2025-06-01T12:00")), PlayerRating(1800.0, 70.0, 0.05))
        repository.replaceAll(PlayerRating(1800.0, 70.0, 0.05), listOf(imported))
        assertCountsMatchARebuild()
        assertEquals(mapOf("2025-06" to 1), repository.currentPeriodCounts().monthly)
    }

    @Test
    fun theAppKeepsProgressInTheNormalDatabaseFolder() = runBlocking {
        context.appContainer.progress.currentRating()
        val file = context.getDatabasePath(ProgressDatabase.FILE_NAME)
        assertTrue(file.isFile, "$file")
        assertEquals(File(context.dataDir, "databases"), file.parentFile)
    }
}
