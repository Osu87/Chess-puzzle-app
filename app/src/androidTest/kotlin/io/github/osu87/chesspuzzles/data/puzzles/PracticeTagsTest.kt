package io.github.osu87.chesspuzzles.data.puzzles

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.appContainer
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.core.themes.ThemeGroup
import io.github.osu87.chesspuzzles.data.progress.PlayerProgress
import io.github.osu87.chesspuzzles.ui.practice.PracticeCatalogue
import io.github.osu87.chesspuzzles.ui.practice.PracticeRow
import java.io.File
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Practising by theme or opening against the real starter database, on the emulator: every tag of
 * the `tags` table is listed in a group, and picking one gives only puzzles with that tag.
 */
@RunWith(AndroidJUnit4::class)
class PracticeTagsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun database(): PuzzleDatabase = runBlocking { context.appContainer.puzzleDatabase.database() }

    private class Progress(private val rating: Double) : PlayerProgress {
        override suspend fun currentRating() = PlayerRating(rating, 80.0, 0.06)
        override suspend fun seenPuzzleIds() = emptySet<String>()
    }

    private fun supplier(db: PuzzleDatabase, tag: PracticeTag, rating: Double = 1500.0, seed: Int = 0) =
        RatedPuzzleSupplier({ db }, Progress(rating), HashSet(), Random(seed), tag)

    private fun Puzzle.has(tag: PracticeTag) = when (tag.kind) {
        TagKind.THEME -> tag.name in themes
        TagKind.OPENING -> tag.name in openingTags
    }

    /** The starter set's own tags: the app's database also has those of any pack installed on the device. */
    private fun starterTags(): List<TagRow> {
        database() // the starter set is copied out of the assets by now
        val file = File(context.noBackupFilesDir, "puzzles/${StarterDatabaseInstaller.DATABASE_FILE}")
        return SqlitePuzzleDatabase.open(file).use { it.tags() }
    }

    @Test
    fun everyThemeAndOpeningOfTheTagsTableIsListedInAGroup() {
        val rows = starterTags()
        assertEquals(73, rows.count { it.tag.kind == TagKind.THEME })
        assertEquals(1164, rows.count { it.tag.kind == TagKind.OPENING })
        val catalogue = PracticeCatalogue(rows)

        // Themes: each under a known group's heading, none left in "Other", with the table's count.
        val themeRows = catalogue.themeRows()
        val themeGroup = HashMap<String, String>()
        var heading: String? = null
        for (row in themeRows) {
            when (row) {
                is PracticeRow.GroupHeader -> heading = row.title
                is PracticeRow.ThemeRow -> themeGroup[row.choice.tag.name] = checkNotNull(heading)
                else -> error("unexpected $row")
            }
        }
        for (row in rows.filter { it.tag.kind == TagKind.THEME }) {
            val group = assertNotNull(themeGroup[row.tag.name], "${row.tag.name} is not listed")
            assertTrue(group != ThemeGroup.OTHER.title, "${row.tag.name} is in Other")
            assertEquals(row.puzzleCount, catalogue.count(row.tag))
        }

        // Openings: every family, and with all families open, every variation under its own family.
        val openingRows = catalogue.openingRows(catalogue.families.map { it.family.tag }.toSet())
        val familyOf = HashMap<String, String>()
        var family: String? = null
        for (row in openingRows) {
            when (row) {
                is PracticeRow.FamilyRow -> {
                    family = row.choice.tag.name
                    familyOf[family] = family
                }
                is PracticeRow.VariationRow -> familyOf[row.choice.tag.name] = checkNotNull(family)
                else -> error("unexpected $row")
            }
        }
        for (row in rows.filter { it.tag.kind == TagKind.OPENING }) {
            assertEquals(row.family, familyOf[row.tag.name], "${row.tag.name} is not listed under its family")
            assertTrue(row.puzzleCount > 0)
        }
        assertEquals(rows.size, themeGroup.size + familyOf.size, "a tag listed twice or one too many")
    }

    @Test
    fun everyThemeGivesOnlyPuzzlesWithThatTheme() = runBlocking {
        val db = database()
        val themes = db.tags().filter { it.tag.kind == TagKind.THEME }
        for ((index, row) in themes.withIndex()) {
            val supplier = supplier(db, row.tag, rating = listOf(800.0, 1500.0, 2300.0)[index % 3], seed = index)
            val puzzles = List(minOf(3, row.puzzleCount)) { assertNotNull(supplier.next(), "${row.tag.name} ran out") }
            for (puzzle in puzzles) assertTrue(puzzle.has(row.tag), "${puzzle.id} lacks ${row.tag.name}")
            assertEquals(puzzles.size, puzzles.map { it.id }.toSet().size)
        }
    }

    @Test
    fun openingsGiveOnlyPuzzlesWithThatOpening() = runBlocking {
        val db = database()
        val openings = db.tags().filter { it.tag.kind == TagKind.OPENING }
        val families = openings.filter { it.family == it.tag.name }
        val variations = openings.filter { it.family != it.tag.name }
        val single = openings.filter { it.puzzleCount == 1 }
        // Every family, every fifth variation, and a broad sample of single-puzzle openings.
        val sample = (families + variations.filterIndexed { i, _ -> i % 5 == 0 } + single.filterIndexed { i, _ -> i % 4 == 0 })
            .distinctBy { it.tag }
        assertTrue(sample.size > 300, "sampled ${sample.size}")
        for ((index, row) in sample.withIndex()) {
            val supplier = supplier(db, row.tag, rating = 1500.0, seed = index)
            val wanted = minOf(2, row.puzzleCount)
            val puzzles = List(wanted) { assertNotNull(supplier.next(), "${row.tag.name} ran out") }
            for (puzzle in puzzles) assertTrue(puzzle.has(row.tag), "${puzzle.id} lacks ${row.tag.name}: ${puzzle.openingTags}")
            if (row.family == row.tag.name) {
                for (puzzle in puzzles) assertEquals(row.tag.name, puzzle.openingTags.first())
            }
        }
    }

    @Test
    fun aSmallOpeningRunsOutAndThenSaysNothingIsLeft() = runBlocking {
        val db = database()
        val small = db.tags().filter { it.tag.kind == TagKind.OPENING && it.puzzleCount in 1..3 }
        assertTrue(small.size > 100)
        for (row in small.take(60)) {
            val supplier = supplier(db, row.tag)
            val puzzles = List(row.puzzleCount) { assertNotNull(supplier.next(), row.tag.name) }
            assertEquals(row.puzzleCount, puzzles.map { it.id }.toSet().size)
            assertTrue(puzzles.all { it.has(row.tag) })
            assertNull(supplier.next(), "${row.tag.name} should have run out")
        }
    }

    /** The real data has no shared names, so this builds a small database where a theme and an opening share one. */
    @Test
    fun aThemeAndAnOpeningWithTheSameNameAreNotMixedUp() = runBlocking {
        val file = File(context.cacheDir, "shared-name-test.sqlite")
        file.delete()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE puzzles (id INTEGER PRIMARY KEY, puzzle_id TEXT NOT NULL UNIQUE, fen TEXT NOT NULL, " +
                    "moves TEXT NOT NULL, rating INTEGER NOT NULL, rating_deviation INTEGER NOT NULL, popularity INTEGER NOT NULL, " +
                    "nb_plays INTEGER NOT NULL, themes TEXT NOT NULL, opening_tags TEXT NOT NULL DEFAULT '', game_url TEXT NOT NULL)",
            )
            db.execSQL(
                "CREATE TABLE tags (id INTEGER PRIMARY KEY, name TEXT NOT NULL, kind TEXT NOT NULL, family TEXT, " +
                    "puzzle_count INTEGER NOT NULL, UNIQUE (kind, name))",
            )
            db.execSQL("CREATE TABLE puzzle_tags (tag_id INTEGER NOT NULL, rating INTEGER NOT NULL, puzzle_rowid INTEGER NOT NULL, PRIMARY KEY (tag_id, rating, puzzle_rowid)) WITHOUT ROWID")
            db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID")
            val fen = "1k6/8/1K6/8/8/8/2Q5/7R b - - 0 1"
            db.execSQL("INSERT INTO puzzles VALUES (1, 'T1', '$fen', 'b8a8 h1h8', 1500, 80, 0, 0, 'Same', '', 'x')")
            db.execSQL("INSERT INTO puzzles VALUES (2, 'O1', '$fen', 'b8a8 h1h8', 1500, 80, 0, 0, 'mate', 'Same', 'x')")
            db.execSQL("INSERT INTO tags VALUES (1, 'Same', 'theme', NULL, 1), (2, 'Same', 'opening', 'Same', 1)")
            db.execSQL("INSERT INTO puzzle_tags VALUES (1, 1500, 1), (2, 1500, 2)")
        }
        val db = SqlitePuzzleDatabase.open(file)
        try {
            assertEquals(listOf("T1"), db.source(TagKind.THEME).allIds(400..3000, "Same"))
            assertEquals(listOf("O1"), db.source(TagKind.OPENING).allIds(400..3000, "Same"))
            val theme = supplier(db, PracticeTag(TagKind.THEME, "Same"))
            assertEquals("T1", theme.next()!!.id)
            assertNull(theme.next())
            val opening = supplier(db, PracticeTag(TagKind.OPENING, "Same"))
            assertEquals("O1", opening.next()!!.id)
            assertNull(opening.next())
            assertEquals(2, PracticeCatalogue(db.tags()).search("same").size)
        } finally {
            db.close()
            file.delete()
        }
    }
}
