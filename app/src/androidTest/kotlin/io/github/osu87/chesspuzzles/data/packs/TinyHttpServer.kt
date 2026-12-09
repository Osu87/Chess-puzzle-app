package io.github.osu87.chesspuzzles.data.packs

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * A very small HTTP/1.1 server for the pack tests, on 127.0.0.1 inside the test process (the app's
 * own process, so the app can reach it). It answers GETs of the paths in [files]; anything else
 * is a 404. One thread per connection; "Connection: close" after each answer.
 *
 * [stall] makes one path send [stallAfterBytes] bytes and then wait until [release] (or until the
 * client hangs up), to test cancelling a download half-way. [sendLength] false leaves out the
 * Content-Length (the body then ends when the connection closes), as a server that compresses on
 * the fly or sends chunks may.
 */
class TinyHttpServer : AutoCloseable {
    private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    val files = ConcurrentHashMap<String, ByteArray>()
    val requests = AtomicInteger()

    @Volatile var stall: String? = null
    @Volatile var stallAfterBytes: Int = 64 * 1024
    @Volatile var sendLength: Boolean = true
    private val released = CountDownLatch(1)

    val port: Int get() = socket.localPort
    fun url(path: String) = "http://127.0.0.1:$port/$path"

    init {
        thread(name = "tiny-http", isDaemon = true) {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (e: SocketException) { break }
                thread(isDaemon = true) { client.use { answer(it) } }
            }
        }
    }

    fun release() = released.countDown()

    private fun answer(client: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.ISO_8859_1))
            val requestLine = reader.readLine() ?: return
            while (true) {
                val header = reader.readLine() ?: break
                if (header.isEmpty()) break
            }
            requests.incrementAndGet()
            val path = requestLine.split(' ').getOrNull(1)?.removePrefix("/").orEmpty()
            val out = client.getOutputStream()
            val body = files[path]
            if (body == null) {
                out.head(404, 0)
                return
            }
            out.head(200, body.size.toLong())
            if (path == stall) {
                val first = minOf(stallAfterBytes, body.size)
                out.write(body, 0, first)
                out.flush()
                released.await()
                out.write(body, first, body.size - first)
            } else {
                out.write(body)
            }
            out.flush()
        } catch (e: SocketException) {
            // The client hung up (a cancelled download).
        }
    }

    private fun OutputStream.head(code: Int, length: Long) {
        val reason = if (code == 200) "OK" else "Not Found"
        val lengthHeader = if (sendLength) "Content-Length: $length\r\n" else ""
        write("HTTP/1.1 $code $reason\r\n${lengthHeader}Content-Type: application/octet-stream\r\nConnection: close\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
        flush()
    }

    override fun close() {
        release()
        socket.close()
    }
}
