package io.github.osu87.chesspuzzles.data.packs

import io.github.osu87.chesspuzzles.core.backup.DecodeResult
import io.github.osu87.chesspuzzles.core.packs.PackEntry
import io.github.osu87.chesspuzzles.core.packs.PackIndex
import io.github.osu87.chesspuzzles.core.packs.PackIndexFormat
import io.github.osu87.chesspuzzles.core.packs.SUPPORTED_PACK_SCHEMA_VERSION
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.ZipException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A pack file that didn't pass the check after unpacking; [newerSchema] if only its schema is too new. */
class PackCheckException(message: String, val newerSchema: Boolean = false) : Exception(message)

/**
 * Downloads the pack index and installs packs into [files]. Every network request goes through
 * [http], and only these two functions make one.
 *
 * Installing: the `.sqlite.gz` file is unpacked while it downloads into `<id>.part`, counting its
 * size and SHA-256 on the way; the size must never pass the index's `uncompressedSize`. Then the
 * size and hash are compared with the index, [checkPack] opens the file read-only (schema version,
 * pack id, tables), and only then is it renamed to its final name in one step. Whatever happens
 * (a failure, a cancel, a crash: see [PackFiles.clean]) no half-written file is left in use, and
 * on a failure or cancel the partial file is deleted.
 *
 * @param checkPack Throws [PackCheckException] (or anything else) if the file is not pack
 *   [PackEntry.id] in a schema this app reads. In the app: `SqlitePuzzleDatabase.openPack`.
 * @param freeSpace The bytes that can be used where [files] are (in the app:
 *   `StorageManager.getAllocatableBytes`, which counts cached files Android may clear).
 */
class PackDownloads(
    private val files: PackFiles,
    private val http: PackHttp,
    private val checkPack: (File, PackEntry) -> Unit,
    private val freeSpace: (File) -> Long,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    sealed interface IndexResult {
        data class Loaded(val index: PackIndex) : IndexResult
        data class Failed(val problem: PackProblem) : IndexResult
    }

    sealed interface InstallResult {
        data class Installed(val pack: PackFiles.Installed) : InstallResult
        data class Failed(val problem: PackProblem) : InstallResult
    }

    /** Downloads and reads the index at [url]. Never throws, except to cancel. */
    suspend fun fetchIndex(url: String): IndexResult = withContext(io) {
        try {
            http.get(url).use { response ->
                if (response.code != 200) return@withContext IndexResult.Failed(PackProblem.Unreachable(response.code))
                val text = readAtMost(response.body, MAX_INDEX_BYTES)
                    ?: return@withContext IndexResult.Failed(PackProblem.DamagedIndex("larger than $MAX_INDEX_BYTES bytes"))
                when (val parsed = PackIndexFormat.parse(text.toString(Charsets.UTF_8))) {
                    is DecodeResult.Success -> IndexResult.Loaded(parsed.value)
                    is DecodeResult.NewerVersion -> IndexResult.Failed(PackProblem.IndexNeedsNewerApp)
                    is DecodeResult.Failure -> IndexResult.Failed(PackProblem.DamagedIndex(parsed.message))
                }
            }
        } catch (e: IOException) {
            ensureActive()
            IndexResult.Failed(problemOf(e))
        }
    }

    /**
     * Downloads, unpacks, checks and installs [entry] from [fileUrl]. [onProgress] gets the bytes
     * downloaded so far (of [PackEntry.compressedSize]). Cancelling the coroutine stops the
     * download at once and deletes the partial file. An older version of the pack is left in
     * place: the caller swaps the databases and then deletes it.
     */
    suspend fun install(entry: PackEntry, fileUrl: String, onProgress: (Long) -> Unit = {}): InstallResult {
        if (entry.schemaVersion > SUPPORTED_PACK_SCHEMA_VERSION) return InstallResult.Failed(PackProblem.PackNeedsNewerApp)
        val part = files.partialFile(entry.id)
        var done = false
        try {
            return withContext(io) {
                files.directory.mkdirs()
                part.delete()
                val needed = entry.uncompressedSize + SPARE_BYTES
                val free = freeSpace(files.directory)
                if (free < needed) return@withContext InstallResult.Failed(PackProblem.NotEnoughSpace(needed, free))

                val written = try {
                    download(entry, fileUrl, part, onProgress)
                } catch (e: DownloadFailure) {
                    return@withContext InstallResult.Failed(e.problem)
                } catch (e: IOException) {
                    ensureActive()
                    return@withContext InstallResult.Failed(problemOf(e).withSpace(needed, freeSpace(files.directory)))
                }
                if (written.size != entry.uncompressedSize || written.sha256 != entry.sha256) {
                    return@withContext InstallResult.Failed(PackProblem.ChecksumMismatch)
                }
                try {
                    checkPack(part, entry)
                } catch (e: PackCheckException) {
                    return@withContext InstallResult.Failed(
                        if (e.newerSchema) PackProblem.PackNeedsNewerApp else PackProblem.Damaged(e.message.orEmpty()),
                    )
                } catch (e: Exception) {
                    return@withContext InstallResult.Failed(PackProblem.Damaged(e.message ?: e.javaClass.simpleName))
                }
                ensureActive()
                val final = files.installedFile(entry.id, entry.sha256)
                if (!part.renameTo(final)) return@withContext InstallResult.Failed(PackProblem.Failed("could not move the pack into place"))
                done = true
                InstallResult.Installed(PackFiles.Installed(entry.id, entry.sha256, final))
            }
        } finally {
            if (!done) part.delete()
        }
    }

    private class Written(val size: Long, val sha256: String)

    private class DownloadFailure(val problem: PackProblem) : Exception()

    /** Streams [fileUrl] through gunzip into [part]. Runs on [io]; a cancel closes the connection. */
    private suspend fun download(entry: PackEntry, fileUrl: String, part: File, onProgress: (Long) -> Unit): Written = coroutineScope {
        val response = http.get(fileUrl)
        // A blocked read can't see a cancel: closing the connection ends it.
        val closer = launch { try { awaitCancellation() } finally { response.close() } }
        try {
            if (response.code != 200) throw DownloadFailure(PackProblem.Unreachable(response.code))
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            val counted = CountingInput(response.body) { onProgress(it) }
            try {
                GZIPInputStream(counted, BUFFER_SIZE).use { gunzip ->
                    FileOutputStream(part).use { out ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            ensureActive()
                            val read = gunzip.read(buffer)
                            if (read < 0) break
                            size += read
                            if (size > entry.uncompressedSize) throw DownloadFailure(PackProblem.ChecksumMismatch)
                            digest.update(buffer, 0, read)
                            out.write(buffer, 0, read)
                        }
                        out.fd.sync()
                    }
                }
                // Gunzip can stop after the gzip trailer without reading to the end of the stream
                // (seen on Android with no Content-Length), so the last bytes are reported here.
                counted.reportNow()
            } catch (e: ZipException) {
                ensureActive()
                throw DownloadFailure(PackProblem.Damaged("not a gzip file: ${e.message}"))
            } catch (e: EOFException) {
                ensureActive()
                throw DownloadFailure(PackProblem.Damaged("the download was cut short"))
            }
            Written(size, digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) })
        } finally {
            closer.cancel()
            response.close()
        }
    }

    /** Counts the bytes read, and reports them every [REPORT_EVERY] bytes, at the end, and on [reportNow]. */
    private class CountingInput(input: InputStream, private val report: (Long) -> Unit) : FilterInputStream(input) {
        private var count = 0L
        private var reported = 0L

        override fun read(): Int = super.read().also { if (it >= 0) add(1) else reportNow() }

        override fun read(b: ByteArray, off: Int, len: Int): Int =
            super.read(b, off, len).also { if (it > 0) add(it.toLong()) else if (it < 0) reportNow() }

        fun reportNow() {
            if (count != reported) {
                reported = count
                report(count)
            }
        }

        private fun add(n: Long) {
            count += n
            if (count - reported >= REPORT_EVERY) {
                reported = count
                report(count)
            }
        }
    }

    private fun PackProblem.withSpace(needed: Long, free: Long): PackProblem =
        if (this is PackProblem.NotEnoughSpace) PackProblem.NotEnoughSpace(needed, free) else this

    companion object {
        /** The index is a small JSON file; anything bigger is not one. */
        const val MAX_INDEX_BYTES = 1 shl 20

        /** Free space kept beyond the unpacked pack, so the phone isn't left completely full. */
        const val SPARE_BYTES = 20L * 1024 * 1024

        private const val BUFFER_SIZE = 64 * 1024
        private const val REPORT_EVERY = 128L * 1024

        /** The bytes of [input], or null if there are more than [max]. */
        private fun readAtMost(input: InputStream, max: Int): ByteArray? {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) return out.toByteArray()
                out.write(buffer, 0, read)
                if (out.size() > max) return null
            }
        }
    }
}
