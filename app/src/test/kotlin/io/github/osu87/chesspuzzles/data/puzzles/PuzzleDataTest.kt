package io.github.osu87.chesspuzzles.data.puzzles

import io.github.osu87.chesspuzzles.core.model.Puzzle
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

    /** 30 puzzles rated 1000, 1050, ..., 2450. */
    private class FakeDatabase : PuzzleDatabase {
        val puzzles = (0 until 30).map { i -> puzzle("p$i", 1000 + 50 * i) }.associateBy { it.id }

        override fun ratingBounds(tag: String?) = 1000..2450
        override fun randomIds(ratings: IntRange, tag: String?, limit: Int) = allIds(ratings, tag).shuffled().take(limit)
        override fun allIds(ratings: IntRange, tag: String?) = puzzles.values.filter { it.rating in ratings }.map { it.id }
        override fun puzzle(id: String) = puzzles[id]

        private fun puzzle(id: String, rating: Int) = Puzzle(
            id = id, fen = "1k6/8/1K6/8/8/8/2Q5/7R b - - 0 1", moves = listOf("b8a8", "h1h8"), rating = rating,
            ratingDeviation = 80, popularity = 0, plays = 0, themes = emptyList(), openingTags = emptyList(), gameUrl = "",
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
}
