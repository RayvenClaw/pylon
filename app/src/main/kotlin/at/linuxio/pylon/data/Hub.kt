package at.linuxio.pylon.data

import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.Credentials
import at.linuxio.pylon.api.Ticket
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class Kept(val username: String, val value: String, val csrf: String, val made: Long)

/** The connection to each server that was set up. */
class Hub(private val store: Store, private val vault: Vault) {
    private val apis = ConcurrentHashMap<String, Api>()
    /** Passwords that are not to be kept, for as long as the app runs. */
    private val typed = ConcurrentHashMap<String, String>()

    private fun server(id: String) = store.settings.value.servers.firstOrNull { it.id == id }

    fun api(id: String): Api = apis.getOrPut(id) {
        val server = server(id) ?: throw IllegalStateException("This server was removed")
        val secret = server.secret?.let(vault::open) ?: typed[id]
        val ticket = server.ticket?.let(vault::open)?.let { runCatching { Json.decodeFromString<Kept>(it) }.getOrNull() }
        Api(
            server.product, server.addresses,
            if (server.token) Credentials.Token(server.user, secret.orEmpty()) else Credentials.Password(server.user, secret),
            pins = { server(id)?.pins.orEmpty().toSet() },
            ticket = ticket?.let { Ticket(it.username, it.value, it.csrf, it.made) },
            ticketChanged = { t -> store.change(id) { s -> s.copy(ticket = t?.let(::seal)) } },
        )
    }

    fun seal(t: Ticket): String = vault.seal(Json.encodeToString(Kept.serializer(), Kept(t.username, t.value, t.csrf, t.made)))

    fun password(id: String, password: String) {
        typed[id] = password
        val api = api(id)
        api.credentials = Credentials.Password(api.username, password)
    }

    /** After the server was changed or removed. */
    fun forget(id: String) {
        apis.remove(id)
        typed.remove(id)
    }
}
