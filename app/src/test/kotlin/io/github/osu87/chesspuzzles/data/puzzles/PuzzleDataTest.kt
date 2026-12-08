package io.github.osu87.chesspuzzles.data.puzzles

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.picker.PuzzleSource
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.data.progress.PlayerProgress
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class PuzzleRowsTest {

    @Test
    fun aRowBecomesAPuzzleWithItsGameUrlPrefixBack() {
        val puzzle = PuzzleRows.puzzle(
            id = "0DSAy",
            fen = "R4k2/1r3ppp/8/2nN4/8/1pP5/1P4PP/2K5 b - - 5 29",
            moves = "b7b8 a8b8",
            rating = 399,
            ratingDeviation = 89,
            popularity = 100,
            plays = 363,
            themes = "endgame hangingPiece mate",
            openingTags = "",
            gameUrl = "game/FoQMju93/black#58",
            gameUrlPrefix = "https://lichess.org/",
        )
        assertEquals(listOf("b7b8", "a8b8"), puzzle.moves)
        assertEquals(listOf("endgame", "hangingPiece", "mate"), puzzle.themes)
        assertEquals(emptyList(), puzzle.openingTags)
        assertEquals("https://lichess.org/game/FoQMju93/black#58", puzzle.gameUrl)
    }

    @Test
    fun aCompleteUrlIsLeftAlone() {
        assertEquals("https://lichess.org/abc", PuzzleRows.fullGameUrl("https://lichess.org/abc", "https://lichess.org/"))
        assertEquals("", PuzzleRows.fullGameUrl("", "https://lichess.org/"))
    }

    @Test
    fun wordsSkipEmptyOnes() {
        assertEquals(listOf("a", "b"), PuzzleRows.words(" a  b "))
        assertEquals(emptyList(), PuzzleRows.words(""))
    }
}

class InstallMarkerTest {

    private val marker = InstallMarker(appStamp = 1234L, sha256 = "ab".repeat(32), length = 5000L)

    @Test
    fun aMarkerReadsBackWhatWasWritten() {
        assertEquals(marker, InstallMarker.parse(marker.format()))
    }

    @Test
    fun anythingElseIsNoMarker() {
        assertNull(InstallMarker.parse(null))
        assertNull(InstallMarker.parse(""))
        assertNull(InstallMarker.parse("other-format\n1\n${"a".repeat(64)}\n5\n"))
        assertNull(InstallMarker.parse("starter-db-1\nx\n${"a".repeat(64)}\n5\n"))
        assertNull(InstallMarker.parse("starter-db-1\n1\nnot-a-hash\n5\n"))
        assertNull(InstallMarker.parse("starter-db-1\n1\n${"a".repeat(64)}\n0\n"))
    }

    @Test
    fun decisions() {
        assertEquals(InstallMarker.Action.COPY, InstallMarker.decide(null, 1234L, 5000L))
        assertEquals(InstallMarker.Action.COPY, InstallMarker.decide(marker, 1234L, null))
        assertEquals(InstallMarker.Action.COPY, InstallMarker.decide(marker, 1234L, 4999L))
        assertEquals(InstallMarker.Action.USE_COPY, InstallMarker.decide(marker, 1234L, 5000L))
        assertEquals(InstallMarker.Action.COMPARE_HASH, InstallMarker.decide(marker, 9999L, 5000L))
    }
}

class StarterDatabaseInstallerTest {

    private val dir: File = Files.createTempDirectory("installer").toFile()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private var shipped = ByteArray(200_000) { (it * 7).toByte() }
    private var opened = 0

    private fun installer(stamp: Long) = StarterDatabaseInstaller(
        openAsset = { opened++; ByteArrayInputStream(shipped) },
        directory = File(dir, "puzzles"),
        appStamp = stamp,
    )

    @Test
    fun copiesOnceThenOnlyAgainWhenTheShippedFileChanges() {
        assertEquals(StarterDatabaseInstaller.Outcome.COPIED, installer(1).install())
        assertContentEquals(shipped, installer(1).databaseFile.readBytes())
        assertEquals(1, opened)

        // Same app: the asset isn't even opened.
        assertEquals(StarterDatabaseInstaller.Outcome.UNCHANGED, installer(1).install())
        assertEquals(1, opened)

        // App updated, same file: read to compare, not copied.
        assertEquals(StarterDatabaseInstaller.Outcome.SAME_FILE, installer(2).install())
        assertEquals(2, opened)
        assertEquals(StarterDatabaseInstaller.Outcome.UNCHANGED, installer(2).install())

        // App updated with a different file: copied.
        shipped = ByteArray(200_000) { (it * 11).toByte() }
        assertEquals(StarterDatabaseInstaller.Outcome.COPIED, installer(3).install())
        assertContentEquals(shipped, installer(3).databaseFile.readBytes())
        assertEquals(listOf("starter_puzzles.installed", "starter_puzzles.sqlite"), File(dir, "puzzles").list()!!.sorted())
    }

    @Test
    fun aDamagedCopyIsReplaced() {
        installer(1).install()
        installer(1).databaseFile.writeBytes(ByteArray(10))
        assertEquals(StarterDatabaseInstaller.Outcome.COPIED, installer(1).install())
        assertContentEquals(shipped, installer(1).databaseFile.readBytes())
    }
}

class RatedPuzzleSupplierTest {

    /**
     * 30 puzzles rated 1000, 1050, ..., 2450. The even ones have the theme `fork`; p3 and p5 have
     * an opening that is also called `fork`, so a lookup by name alone would mix them up.
     */
    private class FakeDatabase : PuzzleDatabase {
        val puzzles = (0 until 30).map { i ->
            puzzle(
                "p$i",
                1000 + 50 * i,
                themes = if (i % 2 == 0) listOf("fork") else listOf("pin"),
                openings = if (i == 3 || i == 5) listOf("fork") else emptyList(),
            )
        }.associateBy { it.id }

        private fun tagged(tag: String?, kind: TagKind?) = puzzles.values.filter { puzzle ->
            tag == null ||
                (kind != TagKind.OPENING && tag in puzzle.themes) ||
                (kind != TagKind.THEME && tag in puzzle.openingTags)
        }

        private fun bounds(tag: String?, kind: TagKind?) =
            tagged(tag, kind).map { it.rating }.let { if (it.isEmpty()) null else it.min()..it.max() }

        private fun ids(ratings: IntRange, tag: String?, kind: TagKind?) =
            tagged(tag, kind).filter { it.rating in ratings }.map { it.id }

        override fun ratingBounds(tag: String?) = bounds(tag, null)
        override fun randomIds(ratings: IntRange, tag: String?, limit: Int) = allIds(ratings, tag).shuffled().take(limit)
        override fun allIds(ratings: IntRange, tag: String?) = ids(ratings, tag, null)
        override fun puzzle(id: String) = puzzles[id]
        override fun tags() = emptyList<TagRow>()
        override fun source(kind: TagKind) = object : PuzzleSource {
            override fun ratingBounds(tag: String?) = bounds(tag, kind)
            override fun randomIds(ratings: IntRange, tag: String?, limit: Int) = ids(ratings, tag, kind).shuffled().take(limit)
            override fun allIds(ratings: IntRange, tag: String?) = ids(ratings, tag, kind)
        }

        private fun puzzle(id: String, rating: Int, themes: List<String>, openings: List<String>) = Puzzle(
            id = id, fen = "1k6/8/1K6/8/8/8/2Q5/7R b - - 0 1", moves = listOf("b8a8", "h1h8"), rating = rating,
            ratingDeviation = 80, popularity = 0, plays = 0, themes = themes, openingTags = openings, gameUrl = "",
        )
    }

    private class FakeProgress(var rating: Double, val seen: MutableSet<String> = HashSet()) : PlayerProgress {
        override suspend fun currentRating() = PlayerRating(rating, 80.0, 0.06)
        override suspend fun seenPuzzleIds(): Set<String> = seen.toSet()
    }

    @Test
    fun picksNearThePlayersRatingWithoutRepeatingThenWidens() = runTest {
        val db = FakeDatabase()
        val shown = HashSet<String>()
        val supplier = RatedPuzzleSupplier({ db }, FakeProgress(1500.4), shown, Random(1))

        // 1400, 1450, ..., 1600: five puzzles within 100 of the rating, all different.
        val first = List(5) { supplier.next()!! }
        assertEquals(5, first.map { it.id }.toSet().size)
        assertTrue(first.all { it.rating in 1400..1600 })
        assertEquals(first.map { it.id }.toSet(), shown)

        // Then the range widens by 100 on each side.
        val more = List(4) { supplier.next()!! }
        assertTrue(more.all { it.rating in 1300..1700 && it.rating !in 1400..1600 })
    }

    @Test
    fun followsTheRatingAndSkipsPuzzlesWithAnAttempt() = runTest {
        val db = FakeDatabase()
        val progress = FakeProgress(2000.0, hashSetOf("p20"))   // p20 is rated 2000
        // A new supplier, as after an app restart: only the progress database knows what was seen.
        val supplier = RatedPuzzleSupplier({ db }, progress, random = Random(2))
        val picked = List(4) { supplier.next()!! }
        assertTrue(picked.all { it.rating in 1900..2100 && it.id != "p20" }, "$picked")

        progress.rating = 1200.0
        assertTrue(supplier.next()!!.rating in 1100..1300)
    }

    @Test
    fun nullWhenEverythingWasSeen() = runTest {
        val db = FakeDatabase()
        val supplier = RatedPuzzleSupplier({ db }, FakeProgress(1500.0, db.puzzles.keys.toHashSet()))
        assertNull(supplier.next())
    }

    @Test
    fun withATagOnlyPuzzlesOfThatTagAndKindComeUntilNoneIsLeft() = runTest {
        val db = FakeDatabase()
        val shown = HashSet<String>()
        val themes = RatedPuzzleSupplier({ db }, FakeProgress(1500.0), shown, Random(3), PracticeTag(TagKind.THEME, "fork"))
        val forks = mutableListOf<Puzzle>()
        while (true) forks += themes.next() ?: break
        assertEquals(15, forks.size)
        assertTrue(forks.all { "fork" in it.themes })
        // Nearest the rating first: the first pick is within 100 of 1500.
        assertTrue(forks.first().rating in 1400..1600)

        // The opening with the same name is a different tag: only p3 and p5.
        val openings = RatedPuzzleSupplier({ db }, FakeProgress(1500.0), random = Random(4), tag = PracticeTag(TagKind.OPENING, "fork"))
        val picked = listOfNotNull(openings.next(), openings.next())
        assertEquals(setOf("p3", "p5"), picked.map { it.id }.toSet())
        assertNull(openings.next())
    }
}

class ReviewPuzzleSupplierTest {

    private val db = object : PuzzleDatabase {
        override fun ratingBounds(tag: String?) = null
        override fun randomIds(ratings: IntRange, tag: String?, limit: Int) = emptyList<String>()
        override fun allIds(ratings: IntRange, tag: String?) = emptyList<String>()
        override fun tags() = emptyList<TagRow>()
        override fun source(kind: TagKind): PuzzleSource = this
        override fun puzzle(id: String) = if (id == "missing") {
            null
        } else {
            Puzzle(
                id = id, fen = "1k6/8/1K6/8/8/8/2Q5/7R b - - 0 1", moves = listOf("b8a8", "h1h8"), rating = 1500,
                ratingDeviation = 80, popularity = 0, plays = 0, themes = emptyList(), openingTags = emptyList(), gameUrl = "",
            )
        }
    }

    @Test
    fun oldestFirstEachOnceAndTheListIsReadAfresh() = runTest {
        val list = mutableListOf("a", "missing", "b", "c")
        val supplier = ReviewPuzzleSupplier({ db }, { list.toList() })
        assertEquals("a", supplier.next()!!.id)
        // "a" failed again stays on the list, but doesn't come back this session; "b" was solved meanwhile.
        list.remove("b")
        assertEquals("c", supplier.next()!!.id)
        assertNull(supplier.next())
    }

    @Test
    fun anOpenedEntryComesFirst() = runTest {
        val supplier = ReviewPuzzleSupplier({ db }, { listOf("a", "b", "c") }, startWith = "b")
        assertEquals(listOf("b", "a", "c"), List(3) { supplier.next()!!.id })
        assertNull(supplier.next())
    }

    @Test
    fun nothingWhileReviewsAreOff() = runTest {
        var on = false
        val supplier = ReviewPuzzleSupplier({ db }, { listOf("a") }, enabled = { on })
        assertNull(supplier.next())
        on = true
        assertEquals("a", supplier.next()!!.id)
    }
}
