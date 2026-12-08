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
        repository = ProgressRepository(database)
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

    @Test
    fun theAppKeepsProgressInTheNormalDatabaseFolder() = runBlocking {
        context.appContainer.progress.currentRating()
        val file = context.getDatabasePath(ProgressDatabase.FILE_NAME)
        assertTrue(file.isFile, "$file")
        assertEquals(File(context.dataDir, "databases"), file.parentFile)
    }
}
