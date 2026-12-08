package io.github.osu87.chesspuzzles.data.puzzles

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.appContainer
import io.github.osu87.chesspuzzles.core.puzzle.PuzzleSession
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.data.progress.PlayerProgress
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.AfterClass
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

/** The starter database as the app uses it: copied out of the assets and queried. On the emulator. */
@RunWith(AndroidJUnit4::class)
class StarterDatabaseTest {

    companion object {
        private val context: Context get() = ApplicationProvider.getApplicationContext()

        /** A copy of its own, so that it can't clash with the app's own copy being made meanwhile. */
        private val testDir: File get() = File(context.cacheDir, "starter-db-test")

        private lateinit var db: SqlitePuzzleDatabase

        private fun installer(stamp: Long) =
            StarterDatabaseInstaller({ context.assets.open(StarterDatabaseInstaller.DATABASE_FILE) }, testDir, stamp)

        @BeforeClass
        @JvmStatic
        fun open() {
            testDir.deleteRecursively()
            assertEquals(StarterDatabaseInstaller.Outcome.COPIED, installer(1).install())
            db = SqlitePuzzleDatabase.open(installer(1).databaseFile)
        }

        @AfterClass
        @JvmStatic
        fun close() {
            db.close()
            testDir.deleteRecursively()
        }
    }

    @Test
    fun theAppCopiesItIntoNoBackupStorage() = runBlocking<Unit> {
        val appDb = context.appContainer.puzzleDatabase.database()
        val copy = File(context.noBackupFilesDir, "puzzles/${StarterDatabaseInstaller.DATABASE_FILE}")
        assertTrue(copy.isFile)
        val shippedLength = context.assets.open(StarterDatabaseInstaller.DATABASE_FILE).use { input ->
            var total = 0L
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
            }
            total
        }
        assertEquals(shippedLength, copy.length())
        assertNotNull(appDb.ratingBounds(null))
    }

    @Test
    fun copiedOnceThenNotAgain() {
        assertEquals(StarterDatabaseInstaller.Outcome.UNCHANGED, installer(1).install())
        assertEquals(StarterDatabaseInstaller.Outcome.SAME_FILE, installer(2).install())
        assertEquals(StarterDatabaseInstaller.Outcome.UNCHANGED, installer(2).install())
    }

    @Test
    fun ratingBounds() {
        val all = db.ratingBounds(null)!!
        assertTrue(all.first in 399..500, "lowest $all")
        assertTrue(all.last in 2800..3400, "highest $all")
        val fork = db.ratingBounds("fork")!!
        assertTrue(fork.first >= all.first && fork.last <= all.last)
        assertNull(db.ratingBounds("noSuchTag"))
    }

    @Test
    fun randomIdsAreDifferentAndInRange() {
        val ids = db.randomIds(1400..1600, null, 32)
        assertEquals(32, ids.size)
        assertEquals(32, ids.toSet().size)
        for (id in ids) assertTrue(db.puzzle(id)!!.rating in 1400..1600, id)
        // Random: two samples are not the same.
        assertTrue(ids.toSet() != db.randomIds(1400..1600, null, 32).toSet())
        assertEquals(emptyList(), db.randomIds(5000..6000, null, 32))
    }

    @Test
    fun aTagQueryOnlyFindsPuzzlesWithTheTag() {
        val forks = db.randomIds(1400..1600, "fork", 20)
        assertEquals(20, forks.size)
        for (id in forks) {
            val puzzle = db.puzzle(id)!!
            assertTrue("fork" in puzzle.themes && puzzle.rating in 1400..1600, id)
        }
        // An opening family finds its variations too.
        val sicilian = db.allIds(400..3400, "Sicilian_Defense")
        assertTrue(sicilian.size > 100)
        for (id in sicilian.take(50)) assertEquals("Sicilian_Defense", db.puzzle(id)!!.openingTags.first(), id)
        assertEquals(emptyList(), db.randomIds(400..3400, "noSuchTag", 5))
    }

    @Test
    fun allIdsMatchesACount() {
        val ids = db.allIds(1500..1500, null)
        assertTrue(ids.isNotEmpty())
        assertEquals(ids.size, ids.toSet().size)
        for (id in ids.take(20)) assertEquals(1500, db.puzzle(id)!!.rating)
    }

    @Test
    fun loadsAPuzzleByIdWithItsGameUrl() {
        val puzzle = db.puzzle("0DSAy")!!
        assertEquals("R4k2/1r3ppp/8/2nN4/8/1pP5/1P4PP/2K5 b - - 5 29", puzzle.fen)
        assertEquals(listOf("b7b8", "a8b8"), puzzle.moves)
        assertEquals(399, puzzle.rating)
        assertTrue("mate" in puzzle.themes)
        assertEquals("https://lichess.org/game/FoQMju93/black#58", puzzle.gameUrl)
        PuzzleSession(puzzle)
        assertNull(db.puzzle("noSuchId"))
    }

    @Test
    fun theSupplierGivesPlayablePuzzlesNearTheRating() = runBlocking<Unit> {
        val progress = object : PlayerProgress {
            override suspend fun currentRating() = PlayerRating(1850.0, 80.0, 0.06)
            override suspend fun seenPuzzleIds() = emptySet<String>()
        }
        val supplier = RatedPuzzleSupplier({ db }, progress)
        val puzzles = List(30) { supplier.next()!! }
        assertEquals(30, puzzles.map { it.id }.toSet().size)
        assertTrue(puzzles.all { it.rating in 1750..1950 })
    }
}
