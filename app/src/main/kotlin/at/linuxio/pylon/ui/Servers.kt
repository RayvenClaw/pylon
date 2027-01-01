package at.linuxio.pylon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.linuxio.pylon.api.Address
import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.ApiError
import at.linuxio.pylon.api.FORBIDDEN
import at.linuxio.pylon.api.ask
import at.linuxio.pylon.api.CodeNeeded
import at.linuxio.pylon.api.Credentials
import at.linuxio.pylon.api.Product
import at.linuxio.pylon.api.UnknownCertificate
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.str
import at.linuxio.pylon.data.Server
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Welcome() = Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), Arrangement.Center) {
    val shell = shell
    Empty(Icons.Server, "Pylon", "Manage Proxmox VE, its clusters, Proxmox Backup Server, and Unraid.", "Add a server") { shell.go("server/new") { ServerPage(null) } }
}

/** Whether an Unraid server knows the key. One that may not even say who it is has been recognised all the same. */
private fun known(api: Api) = try {
    api.ask("{ me { id } }")
} catch (e: ApiError) {
    if (e.status != FORBIDDEN) throw e
    null
}

/** Adds a server, or changes one. Nothing is kept before it has answered. */
@Composable
fun ServerPage(old: Server?) {
    val shell = shell
    val spot = LocalSpot.current
    val scope = rememberCoroutineScope()
    var product by rememberSaveable { mutableStateOf(old?.product?.ordinal ?: 0) }
    var address by rememberSaveable { mutableStateOf(old?.let { "${it.host}:${it.port}" }.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var kind by rememberSaveable { mutableStateOf(if (old?.token == true) 1 else 0) }
    var user by rememberSaveable { mutableStateOf(old?.user?.takeIf { !old.token } ?: "root@pam") }
    var password by rememberSaveable { mutableStateOf("") }
    var keep by rememberSaveable { mutableStateOf(old == null || old.secret != null) }
    var tokenId by rememberSaveable { mutableStateOf(old?.user?.takeIf { old.token }.orEmpty()) }
    var secret by rememberSaveable { mutableStateOf("") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val pins = rememberSaveable { mutableStateOf(old?.pins.orEmpty()) }
    val unraid = Product.entries[product] == Product.UNRAID
    // Unraid has nothing but keys
    val token = kind == 1 || unraid

    fun connect() {
        val which = Product.entries[product]
        val to = Address.parse(address, which.port)
        val who = if (unraid) "" else if (token) tokenId.trim() else user.trim().let { if ('@' in it) it else "$it@pam" }
        val given = if (token) secret.trim() else password
        val kept = old?.secret?.let(shell.app.vault::open).takeIf { old?.token == token && old.user == who && old.product == which }
        val with = given.ifEmpty { kept.orEmpty() }
        error = when {
            to == null -> if (unraid) "This is not an address. Examples: tower.local, 192.168.1.10, https://tower.local:443" else "This is not an address. Examples: pve.lan, 192.168.1.10, https://pve.lan:8006"
            token && !unraid && ('!' !in who || '@' !in who) -> "A token id looks like root@pam!phone"
            with.isEmpty() -> if (unraid) "Enter the API key" else if (token) "Enter the secret of the token" else "Enter the password"
            else -> null
        }
        if (error != null || to == null) return
        busy = true
        // one that answered is one ticket: it must not be asked for twice, or a code is used up
        val api = Api(which, listOf(to), if (token) Credentials.Token(who, with) else Credentials.Password(who, with), pins = { pins.value.toSet() })
        fun save() {
            val server = (old ?: Server(name = "", host = "", port = 0, user = "")).copy(
                name = name.trim().ifEmpty { to.host }, product = which, host = to.host, port = to.port, user = who, token = token,
                secret = if (token || keep) shell.app.vault.seal(with) else null, pins = pins.value,
                ticket = api.ticket?.let { shell.app.hub.seal(it) },
                nodes = if (old?.host == to.host) old.nodes else emptyList(),
            )
            shell.app.hub.forget(server.id)
            shell.app.store.change { s -> s.copy(servers = if (old == null) s.servers + server else s.servers.map { if (it.id == server.id) server else it }, current = server.id) }
            if (!token && !keep) shell.app.hub.password(server.id, with)
            shell.cache.clear()
            shell.nav.leave(spot)
            shell.nav.choose(Tab.OVERVIEW)
            shell.refresh()
        }
        fun attempt(step: () -> Unit) {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        step()
                        // any answer that needs to be signed in: it shows that the secret is right
                        if (unraid) known(api) else api.get("version")
                    }
                    save()
                } catch (e: UnknownCertificate) {
                    shell.question = Question(
                        "Is this your server?",
                        "${e.address.host} has a certificate that this phone does not know. ${which.compare}\n\n${e.fingerprint}",
                        "It matches",
                    ) {
                        pins.value = pins.value + e.fingerprint
                        attempt(step)
                    }
                } catch (e: CodeNeeded) {
                    val totp = "totp" in e.kinds
                    shell.question = Question(
                        "Second factor", "For ${e.username}.", "Sign in", field = if (totp) "Code from your authenticator" else "Recovery key",
                        typed = if (totp) Typed.NUMBER else Typed.CODE,
                    ) { code -> attempt { api.answer(e, if (totp) "totp" else "recovery", code) } }
                } catch (e: Exception) {
                    error = e.message ?: "That did not work"
                } finally {
                    busy = false
                }
            }
        }
        attempt { api.login() }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(if (old == null) "Add a server" else "Edit server", { shell.nav.back() })
        BusyLine(busy)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Sizes.pad, vertical = 8.dp), Arrangement.spacedBy(14.dp)) {
            Segments(listOf("Proxmox VE", "Backup Server", "Unraid"), product) { product = it }
            Field(address, { address = it }, "Address", typed = Typed.CODE, placeholder = if (unraid) "tower.local or 192.168.1.10" else "pve.lan or 192.168.1.10",
                hint = if (unraid) "Always over HTTPS: \"Use SSL/TLS\" has to be Yes or Strict, under Settings → Management Access. The port is 443 if none is given." else "Of any node of a cluster. The port is ${Product.entries[product].port} if none is given.")
            Field(name, { name = it }, "Name", typed = Typed.NAME, placeholder = "Home")
            if (!unraid) Segments(listOf("Password", "API token"), kind) { kind = it }
            if (unraid) Field(
                secret, { secret = it }, "API key", typed = Typed.SECRET, last = true, onDone = ::connect,
                hint = if (old?.product == Product.UNRAID) "Leave empty to keep the one that is stored" else "Made under Settings → Management Access → API Keys. The role Viewer can only look, Admin can do everything. Needs Unraid 7.2, or the plugin Unraid Connect.",
            ) else if (token) {
                Field(tokenId, { tokenId = it }, "Token id", typed = Typed.CODE, placeholder = "root@pam!phone")
                Field(secret, { secret = it }, "Secret", typed = Typed.SECRET, last = true, hint = if (old?.token == true) "Leave empty to keep the one that is stored" else "A token cannot open a node's shell, and has only the rights it was given.")
            } else {
                Field(user, { user = it }, "User", typed = Typed.CODE, hint = "With its realm: @pam, @pve, …")
                Field(password, { password = it }, "Password", typed = Typed.SECRET, last = true, onDone = ::connect, hint = if (old?.secret != null && !old.token) "Leave empty to keep the one that is stored" else null)
                Toggle("Remember the password", keep, hint = "Encrypted with a key of this phone. Without it you are asked for it.") { keep = it }
            }
            error?.let { Notice(it, danger = true) }
            if (old != null && shell.app.store.shown.servers.firstOrNull()?.id != old.id) Button("Put it first in the list", Modifier.fillMaxWidth(), Icons.Up) {
                shell.app.store.change { s -> s.copy(servers = s.servers.sortedBy { it.id != old.id }) }
                shell.say("${old.name} is the first now")
            }
            if (old != null) Button("Remove from this phone", Modifier.fillMaxWidth(), Icons.Trash, danger = true) {
                shell.confirm("Remove ${old.name}?", "Only what this app keeps about it is deleted. Nothing changes on the server.", "Remove") {
                    shell.app.store.change { s -> s.copy(servers = s.servers.filter { it.id != old.id }) }
                    shell.app.hub.forget(old.id)
                    shell.cache.clear()
                    shell.nav.choose(shell.nav.root())
                    shell.refresh()
                }
            }
        }
        BottomAction { Button("Connect", Modifier.weight(1f), primary = true, enabled = !busy, onClick = ::connect) }
    }
}
