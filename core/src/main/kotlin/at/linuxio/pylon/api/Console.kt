package at.linuxio.pylon.api

import java.io.IOException
import java.io.InputStream
import java.util.concurrent.LinkedBlockingQueue
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

/** What a console is opened on: the path of the guest or node below which "vncproxy" and "termproxy" lie. */
data class ConsoleTarget(val path: String, val serial: String? = null)

/** The bytes of a console, both ways. [input] ends when the console does; reading it blocks. */
class Pipe internal constructor() : AutoCloseable {
    private val queue = LinkedBlockingQueue<ByteArray>()
    private lateinit var socket: WebSocket
    @Volatile private var failure: IOException? = null
    @Volatile private var closed = false
    private val end = ByteArray(0)

    val input: InputStream = object : InputStream() {
        private var part = end
        private var at = 0

        private fun fill(): Boolean {
            while (at >= part.size) {
                if (closed && queue.isEmpty()) return false
                val next = queue.take()
                if (next === end) {
                    closed = true
                    failure?.let { throw it }
                    return false
                }
                part = next
                at = 0
            }
            return true
        }

        override fun read(): Int = if (fill()) part[at++].toInt() and 0xff else -1

        override fun read(into: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (!fill()) return -1
            val n = minOf(length, part.size - at)
            part.copyInto(into, offset, at, at + n)
            at += n
            return n
        }
    }

    fun write(bytes: ByteArray) {
        socket.send(bytes.toByteString())
    }

    override fun close() {
        socket.close(1000, null)
        closed = true
        queue.add(end)
    }

    private val listener = object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            queue.add(bytes.toByteArray())
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            queue.add(text.encodeToByteArray())
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            queue.add(end)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            failure = IOException(response?.let { "The console was refused: ${it.message}" } ?: "The connection to the console was lost: ${t.message}", t)
            queue.add(end)
        }
    }

    internal fun open(api: Api, path: String, params: List<Pair<String, Any?>>): Pipe {
        socket = api.socket(path, params, listener)
        return this
    }
}

/** What "vncproxy" and "termproxy" answer. */
class Proxy(val ticket: String, val port: String, val user: String)

private fun Api.proxy(target: ConsoleTarget, call: String, vararg more: Pair<String, Any?>): Proxy {
    val data = post("${target.path}/$call", *more).obj
    return Proxy(data.str("ticket"), data.str("port"), data.str("user"))
}

private fun Api.pipe(target: ConsoleTarget, proxy: Proxy) =
    Pipe().open(this, "${target.path}/vncwebsocket", listOf("port" to proxy.port, "vncticket" to proxy.ticket))

/** The screen of a virtual machine. */
fun Api.screen(target: ConsoleTarget): Pair<Pipe, String> {
    val proxy = proxy(target, "vncproxy", "websocket" to true)
    return pipe(target, proxy) to proxy.ticket
}

/**
 * A terminal: of a container, a serial port or a node. What is typed goes through [Terminal.type]; what comes back is
 * read from [Terminal.input].
 */
fun Api.terminal(target: ConsoleTarget, command: String? = null): Terminal {
    val proxy = proxy(target, "termproxy", "serial" to target.serial, "cmd" to command)
    val pipe = pipe(target, proxy)
    pipe.write("${proxy.user}:${proxy.ticket}\n".encodeToByteArray())
    val answer = ByteArray(2)
    var got = 0
    while (got < 2) {
        val read = pipe.input.read(answer, got, 2 - got)
        if (read < 0) throw IOException("The terminal was refused")
        got += read
    }
    if (!answer.contentEquals("OK".encodeToByteArray())) {
        pipe.close()
        throw IOException("The terminal was refused")
    }
    return Terminal(pipe)
}

class Terminal internal constructor(private val pipe: Pipe) : AutoCloseable {
    val input: InputStream get() = pipe.input

    fun type(bytes: ByteArray) {
        if (bytes.isNotEmpty()) pipe.write("0:${bytes.size}:".encodeToByteArray() + bytes)
    }

    fun resize(columns: Int, rows: Int) = pipe.write("1:$columns:$rows:".encodeToByteArray())

    /** Without this every 30 seconds or so the node hangs up. */
    fun ping() = pipe.write("2".encodeToByteArray())

    override fun close() = pipe.close()
}
