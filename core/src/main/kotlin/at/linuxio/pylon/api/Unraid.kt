package at.linuxio.pylon.api

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

// Unraid: one address that is asked in GraphQL, with an API key. Part of Unraid 7.2 and newer, and of the plugin Unraid Connect.

/** The statuses of an [ApiError] that come from the answer and not from HTTP: what was asked failed, the server itself is well. */
const val FAILED = 500
const val FORBIDDEN = 403
const val UNKNOWN = 501

private fun json(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is Boolean -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Map<*, *> -> JsonObject(value.entries.associate { "${it.key}" to json(it.value) })
    is Iterable<*> -> JsonArray(value.map(::json))
    else -> JsonPrimitive("$value")
}

private val optional = Regex("""(\w+)\?""")
private val strange = Regex("""Cannot query field "(\w+)"""")

/**
 * A query as the server understands it. What only some versions know is marked in it with "?", and left out with all that
 * belongs to it if it is one of those that [lacks] names.
 */
internal fun plain(query: String, lacks: Set<String>): String {
    val out = StringBuilder()
    var at = 0
    while (true) {
        val found = optional.find(query, at) ?: break
        out.append(query, at, found.range.first)
        at = found.range.last + 1
        if (found.groupValues[1] !in lacks) {
            out.append(found.groupValues[1])
            continue
        }
        for ((open, close) in listOf('(' to ')', '{' to '}')) {
            val next = (at until query.length).firstOrNull { !query[it].isWhitespace() } ?: break
            if (query[next] != open) continue
            var deep = 0
            at = next
            do {
                if (query[at] == open) deep++ else if (query[at] == close) deep--
                at++
            } while (deep > 0)
        }
    }
    return out.append(query, at, query.length).toString()
}

/** Asks Unraid, or with a query that begins with "mutation" changes something. What went wrong anywhere in the answer is an [ApiError]. */
fun Api.ask(query: String, vararg values: Pair<String, Any?>): JsonObject {
    val marked = optional.findAll(query).map { it.groupValues[1] }.toSet()
    // what the server knows but could not say this time, and what is left empty by it
    val failing = mutableSetOf<String>()
    while (true) {
        val without = lacks + failing
        val body = JsonObject(mapOf("query" to JsonPrimitive(plain(query, without)), "variables" to json(values.toMap())))
        val answer = postJson(body.toString(), write = query.trimStart().startsWith("mutation")).use(::answer)
        val errors = answer.children("errors")
        val data = answer["data"] as? JsonObject
        if (errors.isEmpty()) return data ?: throw IOException("The server does not answer as Unraid does")
        errors.firstOrNull { it.child("extensions").str("code") == "UNAUTHENTICATED" }?.let { throw ApiError(401, "The server refuses the API key") }
        val unknown = errors.mapNotNull { strange.find(it.str("message"))?.groupValues?.get(1) }
        if (unknown.isNotEmpty()) {
            if (unknown.any { it !in marked || it in without }) throw ApiError(UNKNOWN, "This version of Unraid cannot do that")
            lacks += unknown
            continue
        }
        // only a part of the answer that may be missing is missing
        val parts = errors.map { e -> (e["path"] as? JsonArray).orEmpty().firstNotNullOfOrNull { step -> step.text?.takeIf { it in marked } } }
        if (parts.all { it != null }) {
            if (data != null) return data
            if (failing.addAll(parts.filterNotNull())) continue
        }
        if (errors.any { it.child("extensions").str("code") == "FORBIDDEN" }) throw ApiError(FORBIDDEN, "The API key has no right to this. Its permissions are under Settings → Management Access → API Keys.")
        throw ApiError(FAILED, errors.map { it.str("message").trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n").ifEmpty { "That did not work" })
    }
}

private fun answer(response: Response): JsonObject {
    val said = runCatching { Json.parseToJsonElement(response.body.string()).obj }.getOrNull()
    if (said != null && ("data" in said || "errors" in said)) return said
    throw ApiError(
        response.code,
        when (response.code) {
            in 300..399 -> "The server sends on to ${response.header("Location").orEmpty().substringBefore("/graphql").ifEmpty { "another address" }}. Enter that address instead."
            401, 403 -> "The server refuses the API key"
            404 -> "There is no Unraid API at this address. It is part of Unraid 7.2 and newer; older versions have it with the plugin Unraid Connect."
            429 -> "The server was asked too often. Wait a little."
            502, 503 -> "The Unraid API is not running (error ${response.code}). It may still be starting."
            504 -> "This takes longer than the server waits. It may still go on there."
            in 200..299 -> "The server does not answer as Unraid does"
            else -> "Error ${response.code}"
        },
    )
}

/**
 * Listens to what Unraid tells by itself, in the protocol "graphql-transport-ws". [next] is told each thing, [end] once
 * that it is over and why; both on a thread of the connection. Closing what comes back ends it silently.
 */
fun Api.listen(query: String, next: (JsonObject) -> Unit, end: (IOException?) -> Unit): AutoCloseable {
    val over = AtomicBoolean()
    fun finish(why: IOException?) {
        if (over.compareAndSet(false, true)) end(why)
    }
    val key = (credentials as Credentials.Token).secret
    fun message(type: String, vararg more: Pair<String, Any?>) = json(mapOf("type" to type, *more)).toString()
    val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send(message("connection_init", "payload" to mapOf("x-api-key" to key)))
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val said = runCatching { Json.parseToJsonElement(text).obj }.getOrNull() ?: return
            when (said.str("type")) {
                "connection_ack" -> webSocket.send(message("subscribe", "id" to "1", "payload" to mapOf("query" to query)))
                "ping" -> webSocket.send(message("pong"))
                "next" -> {
                    val payload = said.child("payload")
                    val data = payload["data"] as? JsonObject
                    if (data != null && !over.get()) next(data)
                    else if (data == null) stop(webSocket, payload.children("errors"))
                }
                "error" -> stop(webSocket, said["payload"].list)
                "complete" -> {
                    webSocket.close(1000, null)
                    finish(null)
                }
            }
        }

        private fun stop(webSocket: WebSocket, errors: List<JsonObject>) {
            webSocket.close(1000, null)
            val why = errors.firstOrNull()?.str("message").orEmpty()
            finish(ApiError(if (strange in why) UNKNOWN else if (errors.any { it.child("extensions").str("code") == "FORBIDDEN" }) FORBIDDEN else FAILED, why.ifEmpty { "That did not work" }))
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            finish(if (code == 1000) null else IOException("The connection was ended: ${reason.ifEmpty { "$code" }}"))
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = finish(IOException("The connection was lost: ${t.message}", t))
    }
    val socket = client.newBuilder().readTimeout(0, TimeUnit.SECONDS).pingInterval(25, TimeUnit.SECONDS).build()
        .newWebSocket(Request.Builder().url("${address.url}/graphql").header("Sec-WebSocket-Protocol", "graphql-transport-ws").build(), listener)
    return AutoCloseable {
        over.set(true)
        // while it still connects there is nobody to say good-bye to
        if (!socket.close(1000, null)) socket.cancel()
    }
}

// What is asked. Rows come back with "type", "name" and "status" as Proxmox VE names them, so that both can stand in one list.

/** What is counted in a thousand bytes, as the API does for file systems. */
fun JsonObject.kilobytes(name: String): Long = long(name) * 1000

/** Which a container or machine is, without the name of the server in front: some answers have that and some do not. */
fun JsonObject.bare(): String = str("id").substringAfterLast(':')

private fun JsonObject.with(vararg more: Pair<String, String>) = JsonObject(this + more.associate { it.first to JsonPrimitive(it.second) })

fun Api.containers(): List<JsonObject> = ask(
    """{ docker { id containers { id names image state status created autoStart ports { ip privatePort publicPort type } hostConfig { networkMode }
        isUpdateAvailable? isRebuildReady? isOrphaned? webUiUrl? } } }""",
).child("docker").children("containers").map { row ->
    val said = row.str("status")
    val state = when {
        // before there was a word for it, one that is paused was called ended
        row.str("state") == "PAUSED" || "(Paused)" in said -> "paused"
        row.str("state") == "RUNNING" -> "running"
        else -> "stopped"
    }
    row.with("type" to "docker", "name" to (row["names"] as? JsonArray)?.firstOrNull().text.orEmpty().removePrefix("/"), "status" to state, "said" to said)
}.sortedBy { it.str("name").lowercase() }

fun Api.machines(): List<JsonObject> = ask("{ vms { id domains { id name state } } }").child("vms").children("domains").map { row ->
    val state = when (row.str("state")) {
        "RUNNING", "IDLE" -> "running"
        "PAUSED", "PMSUSPENDED" -> "paused"
        "CRASHED" -> "crashed"
        "SHUTDOWN" -> "shutting down"
        else -> "stopped"
    }
    row.with("type" to "vm", "status" to state)
}.sortedBy { it.str("name").lowercase() }

private const val DISK = "{ id idx name device size status temp numErrors fsSize fsFree fsUsed type warning critical fsType transport isSpinning rotational comment }"

fun Api.array(): JsonObject = ask(
    """{ array { id state capacity { kilobytes { free used total } } parityCheckStatus { status progress speed date duration correcting }
        boot $DISK parities $DISK disks $DISK caches $DISK } }""",
).child("array")

fun Api.metrics(): JsonObject = ask(
    "{ metrics { id cpu { percentTotal } memory { total available swapTotal swapUsed } network? { name bytesReceived bytesSent } } }",
).child("metrics")

fun Api.machine(): JsonObject = ask(
    "{ info { id os { hostname uptime kernel } cpu { brand cores threads } versions { id core { unraid api } } } }",
).child("info")

private const val NOTE = "{ id title subject description importance type timestamp }"

fun Api.notices(archive: Boolean): List<JsonObject> = ask(
    "query (\$filter: NotificationFilter!) { notifications { id list(filter: \$filter) $NOTE } }",
    "filter" to mapOf("type" to if (archive) "ARCHIVE" else "UNREAD", "offset" to 0, "limit" to 100),
).child("notifications").children("list")

/** What Unraid itself warns of and nobody has put away yet. */
fun Api.warnings(): List<JsonObject> = ask(
    """{ notifications { id alerts: list(filter: { type: UNREAD, importance: ALERT, offset: 0, limit: 20 }) $NOTE
        warnings: list(filter: { type: UNREAD, importance: WARNING, offset: 0, limit: 20 }) $NOTE } }""",
).child("notifications").let { it.children("alerts") + it.children("warnings") }

/** Does [verb] with the container or machine [id]; [kind] is "docker" or "vm". */
fun Api.does(kind: String, verb: String, id: String): JsonObject =
    ask("mutation (\$id: PrefixedID!) { $kind { $verb(id: \$id)${if (kind == "docker") " { id }" else ""} } }", "id" to id)

/** Older versions cannot restart a container, but all can stop and start one. */
fun Api.restart(id: String) {
    try {
        does("docker", "restart", id)
    } catch (e: ApiError) {
        if (e.status != UNKNOWN) throw e
        does("docker", "stop", id)
        does("docker", "start", id)
    }
}

/** The interfaces that have a plug. Bridges, bonds and what containers hang on carry the same bytes once more. */
fun plugged(networks: List<JsonObject>): List<JsonObject> {
    val real = networks.filter { Regex("(eth|en|wlan|wl)[a-z0-9]+").matches(it.str("name")) }
    return real.ifEmpty { networks.filter { it.str("name") == "bond0" || it.str("name") == "br0" }.take(1) }
}
