package io.github.osu87.chesspuzzles.data.packs

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/** Why something to do with packs didn't work, for the Packs screen to say in plain words. */
sealed interface PackProblem {
    /** The phone is offline (no network, flight mode). */
    data object NoConnection : PackProblem

    /** The pack source didn't answer, or answered with an error ([httpCode], or null if it didn't answer). */
    data class Unreachable(val httpCode: Int?) : PackProblem

    /** The pack index was downloaded but isn't a usable index; [detail] says why (for the curious). */
    data class DamagedIndex(val detail: String) : PackProblem

    /** The index is in a newer format than this app reads. */
    data object IndexNeedsNewerApp : PackProblem

    /** The pack needs a newer version of the app. */
    data object PackNeedsNewerApp : PackProblem

    /** Not enough free space for the unpacked pack: [neededBytes] needed, [freeBytes] free. */
    data class NotEnoughSpace(val neededBytes: Long, val freeBytes: Long) : PackProblem

    /** The unpacked pack's SHA-256 (or size) is not the one the index gives: it was damaged on the way, or changed. */
    data object ChecksumMismatch : PackProblem

    /** The downloaded file is not a usable pack (not gzip, cut short, not a puzzle database...). */
    data class Damaged(val detail: String) : PackProblem

    /** Something else went wrong; [detail] is the error's message. */
    data class Failed(val detail: String) : PackProblem
}

/** One HTTP response being read. Close it when done. */
class HttpResponse(
    val code: Int,
    /** Content-Length, or -1 if the server didn't say. */
    val length: Long,
    val body: InputStream,
    private val onClose: () -> Unit,
) : Closeable {
    override fun close() = onClose()
}

/**
 * Makes the app's only network requests: GETs of the pack index and of pack files. Throws
 * [IOException] when there is no answer at all; an answer with an error code is returned.
 */
fun interface PackHttp {
    fun get(url: String): HttpResponse
}

/**
 * [PackHttp] with [HttpURLConnection]. The body is asked for as it is (`Accept-Encoding:
 * identity`), so a `.gz` file is never unpacked on the way by the connection itself.
 *
 * @param allowCleartext Whether `http://` addresses are allowed (debug builds, for a test server on
 *   the PC); otherwise only `https://` is. The network security config says the same.
 */
class UrlConnectionHttp(
    private val allowCleartext: Boolean,
    private val userAgent: String,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
) : PackHttp {
    override fun get(url: String): HttpResponse {
        val parsed = URL(url)
        when (parsed.protocol) {
            "https" -> Unit
            "http" -> if (!allowCleartext) throw IOException("only https:// addresses are allowed")
            else -> throw IOException("not a web address: $url")
        }
        val connection = parsed.openConnection() as HttpURLConnection
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.instanceFollowRedirects = true
        connection.useCaches = false
        connection.setRequestProperty("Accept-Encoding", "identity")
        connection.setRequestProperty("User-Agent", userAgent)
        try {
            val code = connection.responseCode
            val body = if (code in 200..299) connection.inputStream else (connection.errorStream ?: EmptyInput)
            return HttpResponse(code, connection.contentLengthLong, body) {
                runCatching { body.close() }
                connection.disconnect()
            }
        } catch (e: IOException) {
            connection.disconnect()
            throw e
        }
    }
}

/** An empty body (`InputStream.nullInputStream` needs Android 13). */
private object EmptyInput : InputStream() {
    override fun read(): Int = -1
}

/** What a network error means for the player. */
fun problemOf(error: IOException): PackProblem {
    val text = generateSequence<Throwable>(error) { it.cause }.joinToString(" ") { it.message.orEmpty() }
    return when {
        error is UnknownHostException || error is NoRouteToHostException -> PackProblem.NoConnection
        "ENETUNREACH" in text || "Network is unreachable" in text -> PackProblem.NoConnection
        "ENOSPC" in text || "No space left" in text -> PackProblem.NotEnoughSpace(neededBytes = 0, freeBytes = 0)
        error is ConnectException || error is SocketTimeoutException -> PackProblem.Unreachable(null)
        // The connection was taken and then closed without an answer.
        "unexpected end of stream" in text || "Connection reset" in text -> PackProblem.Unreachable(null)
        else -> PackProblem.Failed(error.message ?: error.javaClass.simpleName)
    }
}
