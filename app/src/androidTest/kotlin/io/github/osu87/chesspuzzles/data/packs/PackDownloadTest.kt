package io.github.osu87.chesspuzzles.data.packs

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.osu87.chesspuzzles.core.packs.PackIndexFormat
import io.github.osu87.chesspuzzles.core.packs.PackState
import io.github.osu87.chesspuzzles.core.backup.DecodeResult
import io.github.osu87.chesspuzzles.core.picker.PuzzlePicker
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.data.progress.PlayerProgress
import io.github.osu87.chesspuzzles.data.puzzles.CombinedPuzzleDatabase
import io.github.osu87.chesspuzzles.data.puzzles.RatedPuzzleSupplier
import io.github.osu87.chesspuzzles.data.puzzles.SqlitePuzzleDatabase
import io.github.osu87.chesspuzzles.data.puzzles.PracticeTag
import io.github.osu87.chesspuzzles.data.puzzles.StarterDatabaseInstaller
import io.github.osu87.chesspuzzles.data.puzzles.TagKind
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Downloading and installing packs for real, over HTTP from a tiny server inside the test, into a
 * folder of the test's own (the app's packs are not touched): a good pack, a wrong checksum, a
 * cancelled download, a pack that needs a newer app, no space, a damaged index, a server that
 * isn't there, deleting, and reopening after a restart. A pack's puzzles are then picked together
 * with the starter set's.
 */
@RunWith(AndroidJUnit4::class)
class PackDownloadTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "pack-download-test")
    private val files = PackFiles(File(root, "packs"))
    private lateinit var server: TinyHttpServer
    private lateinit var scope: CoroutineScope
    private lateinit var database: CombinedPuzzleDatabase
    private var changes = 0

    @Before
    fun setUp() {
        root.deleteRecursively()
        server = TinyHttpServer()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        database = CombinedPuzzleDatabase()
    }

    @After
    fun tearDown() {
        scope.cancel()
        database.close()
        server.close()
        root.deleteRecursively()
    }

    private fun downloads(freeSpace: (File) -> Long = { Long.MAX_VALUE }) = PackDownloads(
        files = files,
        http = UrlConnectionHttp(allowCleartext = true, userAgent = "test"),
        checkPack = { file, entry -> SqlitePuzzleDatabase.openPack(file, entry.id, 1).close() },
        freeSpace = freeSpace,
    )

    private fun manager(downloads: PackDownloads = downloads()) = PackManager(
        files = files,
        downloads = downloads,
        database = database,
        scope = scope,
        sourceUrl = { server.url("packs.json") },
        onPacksChanged = { changes++ },
    )

    private fun serve(vararg packs: TestPacks.Built, index: String = TestPacks.index(*packs.map { it.entryJson() }.toTypedArray())) {
        server.files["packs.json"] = index.toByteArray()
        for (pack in packs) server.files["${pack.id}.sqlite.gz"] = pack.gzipped
    }

    private fun PackManager.loadIndex(): IndexState = runBlocking {
        withTimeout(10_000) { refresh().join() }
        state.value.index
    }

    private fun PackManager.downloadAndWait(id: String): PackMessage = runBlocking {
        val entry = (state.value.index as IndexState.Loaded).index.packs.first { it.id == id }
        download(entry)
        withTimeout(30_000) { awaitDownload() }
        assertNull(state.value.download)
        assertNotNull(state.value.message)
    }

    /** Nothing but installed packs in the folder: no partial file. */
    private fun assertOnlyInstalled(vararg ids: String) {
        val names = files.directory.listFiles().orEmpty().map { it.name }.sorted()
        assertEquals(ids.size, names.size, "files: $names")
        assertEquals(ids.toList().sorted(), files.installed().map { it.id })
    }

    @Test
    fun aPackDownloadsAndItsPuzzlesArePickedWithTheStarterSet() = runBlocking {
        val pack = TestPacks.build(root, "test-a")
        serve(pack)
        // The starter set, as the app has it.
        val starter = File(context.noBackupFilesDir, "puzzles/${StarterDatabaseInstaller.DATABASE_FILE}")
        StarterDatabaseInstaller.forApp(context).install()
        database.setStarter(SqlitePuzzleDatabase.open(starter))

        val packs = manager()
        assertIs<IndexState.Loaded>(packs.loadIndex())
        assertEquals(PackState.AVAILABLE, packs.state.value.statuses.single().state)
        val message = packs.downloadAndWait("test-a")
        assertIs<PackMessage.Installed>(message, "$message")
        assertOnlyInstalled("test-a")
        assertEquals(PackState.INSTALLED, packs.state.value.statuses.single().state)
        assertEquals(30, packs.state.value.installed.single().puzzleCount)
        assertEquals(1, changes)

        // Its puzzles are among the others now: in the rating range, by theme, and loadable.
        val near = database.allIds(1400..1600, null).toSet()
        assertTrue(near.containsAll(pack.puzzleIds))
        assertTrue(near.size > pack.puzzleIds.size)
        assertEquals(pack.puzzleIds.toSet(), database.source(TagKind.THEME).allIds(0..4000, TestPacks.theme("test-a")).toSet())
        val mateInOne = database.tags().single { it.tag == PracticeTag(TagKind.THEME, "mateIn1") }
        val starterMateInOne = SqlitePuzzleDatabase.open(starter).use { db -> db.tags().single { it.tag == mateInOne.tag }.puzzleCount }
        assertEquals(starterMateInOne + 30, mateInOne.puzzleCount)

        // With everything else near 1500 seen, rated picking gives exactly the pack's puzzles, each once.
        val progress = object : PlayerProgress {
            override suspend fun currentRating() = PlayerRating(1500.0, 60.0, 0.06)
            override suspend fun seenPuzzleIds() = near - pack.puzzleIds.toSet()
        }
        val supplier = RatedPuzzleSupplier(database = { database }, progress = progress)
        val picked = List(30) { assertNotNull(supplier.next()).id }
        assertEquals(pack.puzzleIds.toSet(), picked.toSet())
        // Then the picker widens to the starter set's puzzles around it, never repeating.
        val next = assertNotNull(supplier.next())
        assertTrue(next.id !in picked && next.id !in near)
        assertEquals(1450, database.puzzle(pack.puzzleIds[0])!!.rating)
    }

    @Test
    fun aPuzzleInTwoSourcesIsOfferedOnce() = runBlocking {
        val a = TestPacks.build(root, "test-a", count = 5)
        // Pack b holds the same puzzle ids as a (build_pack.py never allows that, but nothing may break).
        val b = TestPacks.build(root, "test-b", count = 5, idsOf = "test-a")
        serve(a, b)
        val packs = manager()
        packs.loadIndex()
        assertIs<PackMessage.Installed>(packs.downloadAndWait("test-a"))
        assertIs<PackMessage.Installed>(packs.downloadAndWait("test-b"))
        val ids = database.allIds(0..4000, null)
        assertEquals(ids.toSet().size, ids.size)
        val picker = PuzzlePicker(database)
        val seen = HashSet<String>()
        repeat(5) { seen += assertNotNull(picker.pickNear(1500.0, seen)) }
        assertEquals(a.puzzleIds.toSet(), seen)
        assertNull(picker.pickNear(1500.0, seen))
    }

    @Test
    fun aServerThatSendsNoContentLengthIsFine() = runBlocking<Unit> {
        val pack = TestPacks.build(root, "test-a", padding = 400_000)
        serve(pack)
        server.sendLength = false
        val entry = (manager().loadIndex() as IndexState.Loaded).index.packs.single()
        // The progress is counted against the index's size, so it moves without a Content-Length.
        val reports = mutableListOf<Long>()
        val result = downloads().install(entry, server.url("test-a.sqlite.gz")) { reports += it }
        assertIs<PackDownloads.InstallResult.Installed>(result, "$result")
        // On the way, and all of it at the end (gunzip may stop before the stream's end).
        assertTrue(reports.size > 1 && reports.first() < entry.compressedSize, "progress on the way: $reports")
        assertEquals(entry.compressedSize, reports.last(), "$reports")
        assertOnlyInstalled("test-a")
    }

    @Test
    fun aWrongChecksumInstallsNothingAndLeavesNothingBehind() {
        val pack = TestPacks.build(root, "test-a")
        serve(pack, index = TestPacks.index(pack.entryJson(sha = "0".repeat(64))))
        val packs = manager()
        packs.loadIndex()
        val message = packs.downloadAndWait("test-a")
        assertEquals(PackMessage.Failed("Test pack test-a", PackProblem.ChecksumMismatch), message)
        assertOnlyInstalled()
        assertTrue(database.packIds.isEmpty())
        assertEquals(PackState.AVAILABLE, packs.state.value.statuses.single().state)
    }

    @Test
    fun aFileLargerThanTheIndexSaysIsStoppedAndRemoved() {
        val pack = TestPacks.build(root, "test-a")
        serve(pack, index = TestPacks.index(pack.entryJson(uncompressedSize = 4096)))
        val packs = manager()
        packs.loadIndex()
        assertEquals(PackMessage.Failed("Test pack test-a", PackProblem.ChecksumMismatch), packs.downloadAndWait("test-a"))
        assertOnlyInstalled()
    }

    @Test
    fun aFileThatIsNotGzipIsDamaged() {
        val pack = TestPacks.build(root, "test-a")
        serve(pack)
        server.files["test-a.sqlite.gz"] = pack.raw
        val packs = manager()
        packs.loadIndex()
        val message = packs.downloadAndWait("test-a")
        assertIs<PackProblem.Damaged>((message as PackMessage.Failed).problem)
        assertOnlyInstalled()
    }

    @Test
    fun aCancelledDownloadLeavesNothingBehind() = runBlocking {
        // Large enough that the first 64 KB are only part of it; the server then holds the rest back.
        val pack = TestPacks.build(root, "test-a", padding = 400_000)
        assertTrue(pack.gzipped.size > 200_000)
        serve(pack)
        server.stall = "test-a.sqlite.gz"
        server.stallAfterBytes = 150_000 // past the first progress report (every 128 KB)
        val packs = manager()
        packs.loadIndex()
        val entry = (packs.state.value.index as IndexState.Loaded).index.packs.single()
        packs.download(entry)
        withTimeout(10_000) { packs.state.first { (it.download?.downloadedBytes ?: 0) > 0 } }
        assertTrue(files.partialFile("test-a").exists())
        packs.cancelDownload()
        withTimeout(10_000) { packs.awaitDownload() }
        assertEquals(PackMessage.Cancelled("Test pack test-a"), packs.state.value.message)
        assertNull(packs.state.value.download)
        assertOnlyInstalled()
        assertTrue(database.packIds.isEmpty())

        // And it can be downloaded afterward.
        server.stall = null
        assertIs<PackMessage.Installed>(packs.downloadAndWait("test-a"))
        assertOnlyInstalled("test-a")
    }

    @Test
    fun aPackForANewerAppIsNotDownloaded() {
        val pack = TestPacks.build(root, "test-a", schemaVersion = 2)
        serve(pack, index = TestPacks.index(pack.entryJson(schemaVersion = 2)))
        val packs = manager()
        packs.loadIndex()
        assertEquals(PackState.NEEDS_NEWER_APP, packs.state.value.statuses.single().state)
        val before = server.requests.get()
        assertEquals(PackMessage.Failed("Test pack test-a", PackProblem.PackNeedsNewerApp), packs.downloadAndWait("test-a"))
        assertEquals(before, server.requests.get(), "nothing should have been downloaded")
        assertOnlyInstalled()
    }

    @Test
    fun aPackWhoseFileSaysANewerSchemaIsRefusedAfterTheCheck() {
        // The index says schema 1, but the file's PRAGMA user_version is 2.
        val pack = TestPacks.build(root, "test-a", schemaVersion = 2)
        serve(pack, index = TestPacks.index(pack.entryJson(schemaVersion = 1)))
        val packs = manager()
        packs.loadIndex()
        assertEquals(PackMessage.Failed("Test pack test-a", PackProblem.PackNeedsNewerApp), packs.downloadAndWait("test-a"))
        assertOnlyInstalled()
    }

    @Test
    fun notEnoughSpaceIsSaidBeforeDownloading() {
        val pack = TestPacks.build(root, "test-a")
        serve(pack)
        val packs = manager(downloads(freeSpace = { 1000L }))
        packs.loadIndex()
        val before = server.requests.get()
        val problem = (packs.downloadAndWait("test-a") as PackMessage.Failed).problem
        assertIs<PackProblem.NotEnoughSpace>(problem)
        assertEquals(1000L, problem.freeBytes)
        assertEquals(before, server.requests.get(), "nothing should have been downloaded")
        assertOnlyInstalled()
    }

    @Test
    fun aDamagedIndexAndAMissingServerAreSaidPlainly() {
        server.files["packs.json"] = "{\"format\": \"chess-puzzles-packs\", \"formatVersion\": 1, \"packs\": [{\"id\": \"Bad id\"}]}".toByteArray()
        assertIs<PackProblem.DamagedIndex>((manager().loadIndex() as IndexState.Failed).problem)
        server.files["packs.json"] = "<html>not found</html>".toByteArray()
        assertIs<PackProblem.DamagedIndex>((manager().loadIndex() as IndexState.Failed).problem)
        server.files["packs.json"] = "{\"format\": \"chess-puzzles-packs\", \"formatVersion\": 9, \"packs\": []}".toByteArray()
        assertEquals(PackProblem.IndexNeedsNewerApp, (manager().loadIndex() as IndexState.Failed).problem)
        server.files.remove("packs.json")
        assertEquals(PackProblem.Unreachable(404), (manager().loadIndex() as IndexState.Failed).problem)
        server.close()
        assertEquals(PackProblem.Unreachable(null), (manager().loadIndex() as IndexState.Failed).problem)
    }

    @Test
    fun theIndexParsesWhatBuildPackWrites() {
        val pack = TestPacks.build(root, "test-a")
        val parsed = PackIndexFormat.parse(TestPacks.index(pack.entryJson()))
        assertIs<DecodeResult.Success<*>>(parsed)
    }

    @Test
    fun aDeletedPackIsNoLongerOfferedAndARestartOpensWhatIsInstalled() = runBlocking {
        val a = TestPacks.build(root, "test-a", count = 5)
        val b = TestPacks.build(root, "test-b", count = 5)
        serve(a, b)
        val packs = manager()
        packs.loadIndex()
        packs.downloadAndWait("test-a")
        packs.downloadAndWait("test-b")
        assertEquals(setOf("test-a", "test-b"), database.packIds)

        packs.delete("test-a")
        withTimeout(10_000) { packs.state.first { it.message is PackMessage.Deleted } }
        assertEquals(setOf("test-b"), database.packIds)
        assertOnlyInstalled("test-b")
        assertNull(database.puzzle(a.puzzleIds[0]))
        assertNotNull(database.puzzle(b.puzzleIds[0]))
        assertEquals(PackState.AVAILABLE, packs.state.value.statuses.first { it.id == "test-a" }.state)

        // A restart: leftovers of a download cut short are removed, and the installed pack is opened.
        files.partialFile("test-a").writeText("half a download")
        database.close()
        database = CombinedPuzzleDatabase()
        val again = manager()
        again.openInstalled()
        assertOnlyInstalled("test-b")
        assertEquals(setOf("test-b"), database.packIds)
        assertEquals("Test pack test-b", again.state.value.installed.single().name)
    }

    @Test
    fun anUpdateReplacesTheOldVersion() = runBlocking {
        val old = TestPacks.build(root, "test-a", count = 5)
        serve(old)
        val packs = manager()
        packs.loadIndex()
        packs.downloadAndWait("test-a")
        val newer = TestPacks.build(root, "test-a", count = 8)
        serve(newer)
        packs.loadIndex()
        assertEquals(PackState.UPDATE_AVAILABLE, packs.state.value.statuses.single().state)
        assertIs<PackMessage.Installed>(packs.downloadAndWait("test-a"))
        assertOnlyInstalled("test-a")
        assertEquals(newer.sha256, files.installed().single().sha256)
        assertEquals(8, database.allIds(0..4000, null).size)
        assertEquals(PackState.INSTALLED, packs.state.value.statuses.single().state)
    }
}
