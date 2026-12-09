package io.github.osu87.chesspuzzles.data.packs

import io.github.osu87.chesspuzzles.core.packs.PackEntry
import io.github.osu87.chesspuzzles.data.puzzles.CombinedPuzzleDatabase
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test

/** The download, check and move-into-place steps, on the PC with a fake HTTP and a fake check. */
class PackDownloadsUnitTest {

    private val dir: File = Files.createTempDirectory("packs").toFile()
    private val files = PackFiles(dir)

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private val raw = Random(1).nextBytes(300_000)
    private val gz = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(raw) } }.toByteArray()
    private val sha = MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun entry(sha256: String = sha, size: Long = raw.size.toLong(), schema: Int = 1) = PackEntry(
        id = "more-1", name = "More 1", description = "", puzzleCount = 10, minRating = 400, maxRating = 3000,
        schemaVersion = schema, file = "more-1.sqlite.gz", compressedSize = gz.size.toLong(), uncompressedSize = size, sha256 = sha256,
    )

    private fun http(body: ByteArray = gz, code: Int = 200) = PackHttp { HttpResponse(code, body.size.toLong(), ByteArrayInputStream(body)) {} }

    private fun downloads(http: PackHttp = http(), check: (File, PackEntry) -> Unit = { _, _ -> }, free: Long = Long.MAX_VALUE) =
        PackDownloads(files, http, check, freeSpace = { free })

    private fun dirNames() = dir.listFiles().orEmpty().map { it.name }.sorted()

    @Test
    fun aGoodPackIsUnpackedCheckedAndMovedIntoPlace() = runBlocking {
        var checked: File? = null
        var progress = 0L
        val result = downloads(check = { file, _ -> checked = file }).install(entry(), "x") { progress = it }
        val installed = assertIs<PackDownloads.InstallResult.Installed>(result).pack
        assertEquals(files.partialFile("more-1"), checked, "checked before it was moved")
        assertEquals(listOf("more-1.$sha.sqlite"), dirNames())
        assertContentEquals(raw, installed.file.readBytes())
        assertEquals(gz.size.toLong(), progress)
        assertEquals(listOf("more-1"), files.installed().map { it.id })
    }

    @Test
    fun aServerThatSendsNoContentLengthIsFine() = runBlocking<Unit> {
        // raw.githubusercontent.com may answer without a Content-Length (compressed on the fly, or
        // chunked). Neither the progress nor the checks use it: the progress counts the bytes read
        // against the index's compressedSize, and the checks use the index's size and SHA-256.
        val reports = mutableListOf<Long>()
        val noLength = PackHttp { HttpResponse(200, -1, ByteArrayInputStream(gz)) {} }
        val result = downloads(noLength).install(entry(), "x") { reports += it }
        assertIs<PackDownloads.InstallResult.Installed>(result)
        assertEquals(gz.size.toLong(), reports.last())
        assertTrue(reports.size > 1, "progress is reported on the way, not only at the end: $reports")
        assertEquals(reports.sorted(), reports)
        // A wrong file without a length is still caught.
        assertEquals(
            PackDownloads.InstallResult.Failed(PackProblem.ChecksumMismatch),
            downloads(noLength).install(entry(sha256 = "a".repeat(64)), "x"),
        )
        assertEquals(listOf("more-1.$sha.sqlite"), dirNames())
    }

    @Test
    fun theNetworkIsUsedOnlyToReadTheIndexOrDownload() = runBlocking<Unit> {
        // A pack source is set (as the built-in one is), yet opening what is installed, as the app
        // does at every start, asks nothing of the network and doesn't even read the address.
        var requests = 0
        var addressReads = 0
        val index = """{"format":"chess-puzzles-packs","formatVersion":1,"packs":[]}""".toByteArray()
        val http = PackHttp { requests++; HttpResponse(200, index.size.toLong(), ByteArrayInputStream(index)) {} }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val manager = PackManager(
                files = files,
                downloads = downloads(http),
                database = CombinedPuzzleDatabase(),
                scope = scope,
                sourceUrl = { addressReads++; "https://example.org/packs.json" },
            )
            manager.openInstalled()
            delay(200)
            assertEquals(0, requests)
            assertEquals(0, addressReads)
            assertEquals(IndexState.NotLoaded, manager.state.value.index)

            // The Packs screen opening (or "Try again") reads the index: one request.
            manager.refresh().join()
            assertEquals(1, requests)
            assertIs<IndexState.Loaded>(manager.state.value.index)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun aWrongChecksumOrSizeLeavesNothing() = runBlocking {
        assertEquals(
            PackDownloads.InstallResult.Failed(PackProblem.ChecksumMismatch),
            downloads().install(entry(sha256 = "a".repeat(64)), "x"),
        )
        assertEquals(PackDownloads.InstallResult.Failed(PackProblem.ChecksumMismatch), downloads().install(entry(size = 1000), "x"))
        assertEquals(PackDownloads.InstallResult.Failed(PackProblem.ChecksumMismatch), downloads().install(entry(size = raw.size + 1L), "x"))
        assertEquals(emptyList(), dirNames())
    }

    @Test
    fun aFailedCheckLeavesNothing() = runBlocking {
        val result = downloads(check = { _, _ -> throw PackCheckException("not a pack") }).install(entry(), "x")
        assertEquals(PackDownloads.InstallResult.Failed(PackProblem.Damaged("not a pack")), result)
        val newer = downloads(check = { _, _ -> throw PackCheckException("schema 2", newerSchema = true) }).install(entry(), "x")
        assertEquals(PackDownloads.InstallResult.Failed(PackProblem.PackNeedsNewerApp), newer)
        assertEquals(emptyList(), dirNames())
    }

    @Test
    fun notGzipOrCutShortIsDamaged() = runBlocking {
        assertIs<PackProblem.Damaged>((downloads(http(raw)).install(entry(), "x") as PackDownloads.InstallResult.Failed).problem)
        assertIs<PackProblem.Damaged>((downloads(http(gz.copyOf(gz.size / 2))).install(entry(), "x") as PackDownloads.InstallResult.Failed).problem)
        assertEquals(emptyList(), dirNames())
    }

    @Test
    fun spaceSchemaAndHttpErrorsAreSaidBeforeAnythingIsWritten() = runBlocking {
        val space = downloads(free = 1000).install(entry(), "x") as PackDownloads.InstallResult.Failed
        assertEquals(PackProblem.NotEnoughSpace(raw.size + PackDownloads.SPARE_BYTES, 1000), space.problem)
        assertEquals(PackDownloads.InstallResult.Failed(PackProblem.PackNeedsNewerApp), downloads().install(entry(schema = 2), "x"))
        assertEquals(PackDownloads.InstallResult.Failed(PackProblem.Unreachable(404)), downloads(http(code = 404)).install(entry(), "x"))
        assertEquals(
            PackDownloads.InstallResult.Failed(PackProblem.NoConnection),
            downloads(PackHttp { throw UnknownHostException("example.org") }).install(entry(), "x"),
        )
        assertEquals(emptyList(), dirNames())
    }

    @Test
    fun theIndexIsReadOrItsProblemSaid() = runBlocking {
        val good = """{"format":"chess-puzzles-packs","formatVersion":1,"packs":[]}""".toByteArray()
        assertIs<PackDownloads.IndexResult.Loaded>(downloads(http(good)).fetchIndex("x"))
        val newer = """{"format":"chess-puzzles-packs","formatVersion":2,"packs":[]}""".toByteArray()
        assertEquals(PackDownloads.IndexResult.Failed(PackProblem.IndexNeedsNewerApp), downloads(http(newer)).fetchIndex("x"))
        assertIs<PackProblem.DamagedIndex>((downloads(http("nope".toByteArray())).fetchIndex("x") as PackDownloads.IndexResult.Failed).problem)
        val huge = ByteArray(PackDownloads.MAX_INDEX_BYTES + 10) { ' '.code.toByte() }
        assertIs<PackProblem.DamagedIndex>((downloads(http(huge)).fetchIndex("x") as PackDownloads.IndexResult.Failed).problem)
        assertEquals(PackDownloads.IndexResult.Failed(PackProblem.Unreachable(500)), downloads(http(code = 500)).fetchIndex("x"))
    }

    @Test
    fun networkErrorsMeanWhatThePlayerIsTold() {
        assertEquals(PackProblem.NoConnection, problemOf(UnknownHostException("host")))
        assertEquals(
            PackProblem.NoConnection,
            problemOf(ConnectException("failed to connect to /10.0.2.2 (port 8000): connect failed: ENETUNREACH (Network is unreachable)")),
        )
        assertEquals(PackProblem.Unreachable(null), problemOf(ConnectException("failed to connect: ECONNREFUSED (Connection refused)")))
        assertEquals(PackProblem.Unreachable(null), problemOf(IOException("unexpected end of stream on com.android.okhttp.Address@1")))
        assertIs<PackProblem.NotEnoughSpace>(problemOf(IOException("write failed: ENOSPC (No space left on device)")))
        assertIs<PackProblem.Failed>(problemOf(IOException("something else")))
    }

    @Test
    fun cleaningRemovesPartialFilesOlderVersionsAndStrangers() {
        dir.mkdirs()
        File(dir, "more-1.part").writeText("half")
        File(dir, "notes.txt").writeText("?")
        val old = File(dir, "more-2.${"a".repeat(64)}.sqlite").apply { writeText("old"); setLastModified(1_000_000) }
        val new = File(dir, "more-2.${"b".repeat(64)}.sqlite").apply { writeText("new"); setLastModified(2_000_000) }
        assertEquals(listOf("more-2"), files.installed().map { it.id })
        assertEquals("b".repeat(64), files.installed("more-2")!!.sha256)
        files.clean()
        assertEquals(listOf(new.name), dirNames())
        assertTrue(!old.exists())
    }

    @Test
    fun randomPicksAreSharedOutByHowManyPuzzlesEachFileHas() {
        val random = Random(7)
        val totals = IntArray(3)
        repeat(2000) {
            val share = CombinedPuzzleDatabase.shareOut(listOf(1000, 3000, 0), 32, random)
            assertEquals(32, share.sum())
            assertEquals(0, share[2])
            for (i in 0..2) totals[i] += share[i]
        }
        val firstShare = totals[0].toDouble() / totals.sum()
        assertTrue(firstShare in 0.23..0.27, "first file got $firstShare of the picks")
        // Never more than a file has.
        assertContentEquals(intArrayOf(2, 1), CombinedPuzzleDatabase.shareOut(listOf(2, 1), 32, random))
    }
}
