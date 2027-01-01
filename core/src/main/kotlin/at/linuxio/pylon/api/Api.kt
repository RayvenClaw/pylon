package at.linuxio.pylon.api

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.BufferedSink
import okio.source

/** Which of the products answers. The two of Proxmox speak alike, but not the same; Unraid speaks GraphQL, see [ask]. */
enum class Product(val port: Int, val cookie: String, val token: String, val separator: Char) {
    VE(8006, "PVEAuthCookie", "PVEAPIToken", '='),
    BACKUP(8007, "PBSAuthCookie", "PBSAPIToken", ':'),
    /** It knows only keys, which have no name that is sent along: no cookie, and a header of their own. */
    UNRAID(443, "", "", ' '),
}

/** Where a server or one node of a cluster listens. */
data class Address(val host: String, val port: Int) {
    val url: String get() = "https://${if (':' in host) "[$host]" else host}:$port"

    companion object {
        /** "pve", "pve:8443", "https://pve.lan:8006/", "[fd00::1]:8006". null if it is none of these. */
        fun parse(typed: String, port: Int): Address? {
            var rest = typed.trim().removePrefix("https://").removePrefix("http://").substringBefore('/')
            if (rest.count { it == ':' } > 1 && !rest.startsWith("[")) rest = "[$rest]"
            val url = "https://$rest".toHttpUrlOrNull() ?: return null
            val given = if (rest.substringAfterLast(']').contains(':')) url.port else port
            return Address(url.host, given)
        }
    }
}

/** The server said no. [status] is that of HTTP; [fields] what it has to say about single values. */
class ApiError(val status: Int, message: String, val fields: Map<String, String> = emptyMap()) : IOException(message)

/** Somebody has to sign in (again): there is no ticket, or it has run out. */
class SignInNeeded(message: String = "Sign in again") : IOException(message)

/** The password was right; now the code of the authenticator or a recovery key is wanted. */
class CodeNeeded(val challenge: String, val username: String, val kinds: Set<String>) : IOException("A second factor is needed")

/** Nobody has said yet that this certificate is the server's. */
class UnknownCertificate(val address: Address, val fingerprint: String, cause: Throwable) : IOException("The certificate of ${address.host} is not trusted", cause)

/** A ticket lasts two hours. [made] is when it was handed out, in milliseconds. */
data class Ticket(val username: String, val value: String, val csrf: String, val made: Long)

sealed interface Credentials {
    data class Password(val username: String, /** null if it is not kept: then only the ticket counts. */ val password: String?) : Credentials
    data class Token(val id: String, val secret: String) : Credentials
}

/**
 * One server, or one cluster with several [addresses] of which any will do. All calls block.
 *
 * @param ticketChanged so that it can be kept: a code of the authenticator is asked for only when it is lost.
 */
class Api(
    val product: Product,
    addresses: List<Address>,
    var credentials: Credentials,
    pins: () -> Set<String>,
    ticket: Ticket? = null,
    private val ticketChanged: (Ticket?) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Volatile var addresses: List<Address> = addresses
    @Volatile var ticket: Ticket? = ticket
        private set
    /** The one that answered last. */
    @Volatile var address: Address = addresses.first()
        private set

    private val trust = Trust(pins)
    val client: OkHttpClient = trust.into(OkHttpClient.Builder())
        .connectTimeout(8, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS)
        // a redirect would carry the ticket to wherever it points
        .followRedirects(false).followSslRedirects(false)
        .build()

    val username: String get() = when (val c = credentials) {
        is Credentials.Password -> c.username
        is Credentials.Token -> c.id.substringBefore('!')
    }

    fun get(path: String, vararg params: Pair<String, Any?>): JsonElement = call("GET", path, params.toList())
    fun post(path: String, vararg params: Pair<String, Any?>): JsonElement = call("POST", path, params.toList())
    fun put(path: String, vararg params: Pair<String, Any?>): JsonElement = call("PUT", path, params.toList())
    fun delete(path: String, vararg params: Pair<String, Any?>): JsonElement = call("DELETE", path, params.toList())

    /** Parameters that are null are left out; true and false become 1 and 0. */
    fun call(method: String, path: String, params: List<Pair<String, Any?>> = emptyList()): JsonElement {
        authorize()
        return try {
            send(method, path, params, signed = true)
        } catch (e: ApiError) {
            if (e.status != 401) throw e
            if (credentials is Credentials.Token) throw e
            // the server has thrown the ticket away, e.g. after it was restarted with new keys
            keep(null)
            authorize()
            send(method, path, params, signed = true)
        }
    }

    /** Sends a file, e.g. an ISO image, without holding it in memory. */
    fun upload(path: String, fields: List<Pair<String, String>>, name: String, size: Long, open: () -> InputStream, progress: (Long) -> Unit = {}): JsonElement {
        authorize()
        val file = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = size
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                open().source().use { from ->
                    var sent = 0L
                    while (true) {
                        val read = from.read(sink.buffer, 65536L)
                        if (read < 0) break
                        sent += read
                        sink.emitCompleteSegments()
                        progress(sent)
                    }
                }
            }
        }
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
        for ((key, value) in fields) body.addFormDataPart(key, value)
        // Proxmox wants the file last, and reads the name as it stands
        body.addFormDataPart("filename", name.replace("\"", ""), file)
        val request = request(address, path, emptyList()).post(body.build()).also { sign(it, write = true) }.build()
        val slow = client.newBuilder().writeTimeout(10, TimeUnit.MINUTES).readTimeout(10, TimeUnit.MINUTES).build()
        return slow.newCall(request).execute().use(::read)
    }

    /** Fetches a file without holding it in memory. What is not a success is an error, as everywhere. */
    fun download(path: String, params: List<Pair<String, Any?>>, to: OutputStream, progress: (Long) -> Unit = {}) {
        authorize()
        val request = request(address, path, params).also { sign(it, write = false) }.build()
        // the node may have to search for a while before the first byte comes
        client.newBuilder().readTimeout(10, TimeUnit.MINUTES).build().newCall(request).execute().use { response ->
            if (!response.isSuccessful) read(response)
            val from = response.body.byteStream()
            val buffer = ByteArray(65536)
            var got = 0L
            while (true) {
                val n = from.read(buffer)
                if (n < 0) break
                to.write(buffer, 0, n)
                got += n
                progress(got)
            }
        }
    }

    /** A console: the same address, ticket and certificate as everything else. */
    fun socket(path: String, params: List<Pair<String, Any?>>, listener: WebSocketListener): WebSocket {
        authorize()
        val request = request(address, path, params).header("Sec-WebSocket-Protocol", "binary").also { sign(it, write = false) }.build()
        return client.newBuilder().readTimeout(0, TimeUnit.SECONDS).pingInterval(25, TimeUnit.SECONDS).build().newWebSocket(request, listener)
    }

    /** Signs in with the password. [CodeNeeded] if a second factor is set up; then [answer]. */
    @Synchronized
    fun login() {
        val c = credentials as? Credentials.Password ?: return
        val password = c.password ?: throw SignInNeeded("Enter the password")
        take(c.username, password, null)
    }

    /** The second step: [kind] is "totp" or "recovery". */
    @Synchronized
    fun answer(needed: CodeNeeded, kind: String, code: String) = take(needed.username, "$kind:${code.filterNot { it.isWhitespace() }}", needed.challenge)

    private fun take(username: String, password: String, challenge: String?) {
        val data = send(
            "POST", "access/ticket",
            listOf("username" to username, "password" to password, "tfa-challenge" to challenge), signed = false,
        ).obj
        val value = data.str("ticket")
        val csrf = data.str("CSRFPreventionToken")
        if (data.bool("NeedTFA") || "!tfa!" in value) {
            // what the account has set up stands in the ticket itself, as JSON written like a part of an address
            val offered = runCatching { Json.parseToJsonElement(java.net.URLDecoder.decode(value.substringAfter("!tfa!").substringBefore(':'), "UTF-8")).obj }.getOrNull()
            val kinds = buildSet {
                if (offered == null || offered.bool("totp")) add("totp")
                if (offered != null && offered["recovery"].text != "unavailable" && offered["recovery"] != null) add("recovery")
            }
            throw CodeNeeded(value, data.str("username").ifEmpty { username }, kinds.ifEmpty { setOf("totp") })
        }
        if (value.isEmpty()) throw ApiError(401, "Wrong user name or password")
        keep(Ticket(data.str("username").ifEmpty { username }, value, csrf, clock()))
    }

    private fun keep(next: Ticket?) {
        ticket = next
        ticketChanged(next)
    }

    /** Makes sure that there is something to sign the next request with. */
    @Synchronized
    private fun authorize() {
        if (credentials is Credentials.Token) return
        val old = ticket
        val age = if (old == null) Long.MAX_VALUE else clock() - old.made
        when {
            age < RENEW -> return
            // the old ticket is as good as the password, for as long as it lasts
            old != null && age < LIFE -> try {
                take(old.username, old.value, null)
            } catch (e: ApiError) {
                if (e.status != 401) return // it still holds for a while
                keep(null)
                login()
            } catch (e: CodeNeeded) {
                return
            } catch (e: IOException) {
                return
            }
            else -> login()
        }
    }

    private fun sign(request: Request.Builder, write: Boolean) {
        when (val c = credentials) {
            is Credentials.Token -> if (product == Product.UNRAID) request.header("x-api-key", c.secret) else request.header("Authorization", "${product.token}=${c.id}${product.separator}${c.secret}")
            is Credentials.Password -> {
                val t = ticket ?: throw SignInNeeded()
                request.header("Cookie", "${product.cookie}=${URLEncoder.encode(t.value, "UTF-8")}")
                if (write) request.header("CSRFPreventionToken", t.csrf)
            }
        }
    }

    private fun request(to: Address, path: String, query: List<Pair<String, Any?>>): Request.Builder {
        val url = "${to.url}/api2/json/${path.trimStart('/')}".toHttpUrlOrNull() ?: throw IOException("Not an address: ${to.host}")
        val built = url.newBuilder()
        for ((key, value) in query) if (value != null) built.addQueryParameter(key, word(value))
        return Request.Builder().url(built.build()).header("Accept", "application/json")
    }

    private fun word(value: Any) = when (value) {
        true -> "1"
        false -> "0"
        else -> value.toString()
    }

    private fun send(method: String, path: String, params: List<Pair<String, Any?>>, signed: Boolean): JsonElement {
        val inUrl = method == "GET" || method == "DELETE"
        return deliver(write = method != "GET") { to ->
            val request = request(to, path, if (inUrl) params else emptyList())
            if (signed) sign(request, write = method != "GET")
            if (!inUrl) {
                val body = FormBody.Builder()
                for ((key, value) in params) if (value != null) body.add(key, word(value))
                request.method(method, body.build())
            } else request.method(method, null)
            request.build()
        }.use(::read)
    }

    /** What is posted to Unraid's one address, and the answer as it came. [write] says that it changes something, which may take long. */
    internal fun postJson(body: String, write: Boolean): Response = deliver(write, if (write) client.newBuilder().readTimeout(10, TimeUnit.MINUTES).build() else client) { to ->
        Request.Builder().url("${to.url}/graphql").header("Accept", "application/json").also { sign(it, write) }
            .post(body.toRequestBody("application/json".toMediaType())).build()
    }

    /** Fields that this server does not know, because it is older or has them turned off. */
    internal val lacks: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Tries the addresses of a cluster one after the other, starting with the one that answered last. */
    private fun deliver(write: Boolean, client: OkHttpClient = this.client, request: (Address) -> Request): Response {
        val first = address
        val order = listOf(first) + (addresses - first)
        var failure: IOException? = null
        for (to in order) {
            val asked = request(to)
            trust.forget()
            val response = try {
                client.newCall(asked).execute()
            } catch (e: IOException) {
                // a name with several addresses reports the first failure, whichever it was: the certificate counts
                val print = trust.refused
                if (print != null) {
                    failure = UnknownCertificate(to, print, e)
                    continue
                }
                if (failure == null) failure = IOException((if (e is SSLException) "No secure connection to ${to.host}: ${e.message}" else "${to.host} cannot be reached: ${e.message}") + hint(e), e)
                // whether a write arrived is not known: it must not be said twice
                if (write && e !is java.net.ConnectException && e !is java.net.UnknownHostException && e !is java.net.NoRouteToHostException && e !is SSLException) throw failure
                continue
            }
            if (response.code == 596 || response.code == 595) {
                // one node could not reach another; asking a third one does not help
                response.use { throw ApiError(it.code, it.message.ifEmpty { "The node cannot be reached" }) }
            }
            address = to
            return response
        }
        throw failure ?: IOException("No address")
    }

    /** Unraid listens without encryption until it is told otherwise, which looks as if nothing were there. */
    private fun hint(e: IOException) = if (product == Product.UNRAID && (e is SSLException || e is java.net.ConnectException))
        "\nIn Unraid, \"Use SSL/TLS\" under Settings → Management Access has to be Yes or Strict." else ""

    private fun read(response: Response): JsonElement {
        val text = response.body.string()
        val json = runCatching { Json.parseToJsonElement(text).obj }.getOrNull()
        if (response.isSuccessful) return json?.get("data") ?: JsonNull
        val fields = json?.child("errors")?.mapValues { it.value.text.orEmpty().trim() }.orEmpty()
        val said = json?.opt("message") ?: text.takeIf { json == null && it.length in 1..500 && !it.startsWith("<") }
            // Proxmox VE puts what went wrong into the status line
            ?: response.message.takeIf { it.isNotEmpty() } ?: "Error ${response.code}"
        val whole = (listOf(said.trim()) + fields.map { "${it.key}: ${it.value}" }).distinct().joinToString("\n")
        throw ApiError(response.code, whole, fields)
    }

    companion object {
        /** After this long a new ticket is fetched with the old one. */
        const val RENEW = 45 * 60_000L
        const val LIFE = 115 * 60_000L
    }
}

/** For a part of a path: a volume or snapshot name may hold "/" and ":". */
fun part(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
