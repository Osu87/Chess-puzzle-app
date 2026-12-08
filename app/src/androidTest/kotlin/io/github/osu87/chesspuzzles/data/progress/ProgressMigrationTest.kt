package io.github.osu87.chesspuzzles.data.progress

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Upgrading the progress database from version 1 (v0.2.0 and v0.3.0) to version 2 (v0.4.0) keeps
 * the player's rating and every attempt, and the saved counts are then built from those attempts.
 */
@RunWith(AndroidJUnit4::class)
class ProgressMigrationTest {

    private val name = "progress-migration-test.db"
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val stockholm: ZoneId = ZoneId.of("Europe/Stockholm")

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ProgressDatabase::class.java)

    @Before
    fun clean() {
        context.deleteDatabase(name)
    }

    @After
    fun cleanUp() {
        context.deleteDatabase(name)
    }

    private fun time(text: String) = LocalDateTime.parse(text).atZone(stockholm).toInstant().toEpochMilli()

    @Test
    fun version1ProgressSurvivesAndTheCountsAreBuiltFromIt() = runBlocking {
        // Written the way version 1 stored it: plain SQL against the version 1 schema.
        val rows = listOf(
            arrayOf<Any?>("aaaaa", time("2026-12-27T22:00"), 1, "win", 0, 0, "rated", null, 1500, 80, "fork short", "", 1520.5, 300.0, 0.06),
            arrayOf<Any?>("bbbbb", time("2026-12-31T23:58"), 3, "loss", 1, 1, "theme", "pin", 1700, 75, "pin", "Sicilian_Defense", 1490.25, 280.0, 0.06),
            arrayOf<Any?>("bbbbb", time("2027-01-01T00:10"), 1, "win", 0, 0, "review", null, 1700, 75, "pin", "Sicilian_Defense", 1490.25, 280.0, 0.06),
            arrayOf<Any?>("ccccc", time("2027-01-04T09:00"), 1, "draw", 1, 0, "rated", null, 1450, 90, "endgame", "", 1488.0, 260.0, 0.0599),
        )
        helper.createDatabase(name, 1).use { db ->
            db.execSQL("INSERT INTO player_rating (id, rating, deviation, volatility) VALUES (0, 1488.0, 260.0, 0.0599)")
            for (row in rows) {
                db.execSQL(
                    "INSERT INTO attempts (puzzle_id, completed_at, tries, result, hint_used, solution_shown, origin, " +
                        "origin_tag, puzzle_rating, puzzle_rating_deviation, themes, opening_tags, player_rating_after, " +
                        "player_deviation_after, player_volatility_after) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    row,
                )
            }
        }

        // Room checks that the migrated database matches the exported version 2 schema exactly.
        helper.runMigrationsAndValidate(name, 2, true).close()

        val database = ProgressDatabase.open(context, name)
        try {
            val repository = ProgressRepository(database) { stockholm }
            assertEquals(PlayerRating(1488.0, 260.0, 0.0599), repository.currentRating())
            val attempts = repository.allAttempts()
            assertEquals(listOf("aaaaa", "bbbbb", "bbbbb", "ccccc"), attempts.map { it.puzzleId })
            assertEquals(listOf(PuzzleResult.WIN, PuzzleResult.LOSS, PuzzleResult.WIN, PuzzleResult.DRAW), attempts.map { it.result })
            assertEquals(PuzzleOrigin.THEME, attempts[1].origin)
            assertEquals("pin", attempts[1].originTag)
            assertEquals(listOf("fork", "short"), attempts[0].themes)
            assertEquals(listOf("Sicilian_Defense"), attempts[1].openingTags)
            assertEquals(1490.25, attempts[1].playerRatingAfter)
            assertEquals(3, attempts[1].tries)

            // The migration adds empty tables; the first refresh builds the counts from the attempts.
            assertEquals(SavedCounts.fromRows(emptyList()), repository.currentPeriodCounts())
            repository.refreshCounts()
            val counts = repository.periodCounts.first()
            assertEquals(SavedCounts.rebuild(attempts, CountsBasis(stockholm)), counts)
            assertEquals(mapOf("2026-W52" to 1, "2026-W53" to 2, "2027-W01" to 1), counts.weekly)
            assertEquals(mapOf("2026-12" to 2, "2027-01" to 2), counts.monthly)
        } finally {
            database.close()
        }
    }
}
