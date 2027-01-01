package at.linuxio.pylon.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import at.linuxio.pylon.App
import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.ApiError
import at.linuxio.pylon.api.CodeNeeded
import at.linuxio.pylon.api.Product
import at.linuxio.pylon.api.SignInNeeded
import at.linuxio.pylon.api.UnknownCertificate
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.part
import at.linuxio.pylon.api.str
import at.linuxio.pylon.api.text
import at.linuxio.pylon.data.Server
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab(val title: String) { DASHBOARD("Dashboard"), OVERVIEW("Overview"), GUESTS("Guests"), NODES("Nodes"), STORES("Datastores"), JOBS("Jobs"), TASKS("Tasks"),
    DOCKER("Docker"), MACHINES("VMs"), ARRAY("Array"), NOTICES("Notices") }

val Product.icon: ImageVector get() = when (this) {
    Product.VE -> Icons.Server
    Product.BACKUP -> Icons.Backup
    Product.UNRAID -> Icons.Disk
}

/** Where the fingerprint of the certificate can be read, to compare it. */
val Product.compare: String get() = when (this) {
    Product.VE, Product.BACKUP -> "Compare its SHA-256 fingerprint with System → Certificates in its web interface:"
    Product.UNRAID -> "Compare its SHA-256 fingerprint with what the browser shows of the certificate of its web interface, or what its terminal says to\nopenssl x509 -noout -fingerprint -sha256 -in /boot/config/ssl/certs/*_unraid_bundle.pem"
}

/** One page: [key] says which it is, [content] shows it. */
class Page(val key: String, val tab: Tab? = null, val content: @Composable () -> Unit)

class Spot(val key: String, val page: Page, val depth: Int)

/** [root] is the page that leads out of the app: all servers, or the overview of the only one. */
class Nav(val root: () -> Tab = { Tab.OVERVIEW }) {
    private var count = 0
    private val tabs = Tab.entries.associateWith { tab -> Spot(tab.name, Page(tab.name, tab) { TabContent(tab) }, 0) }
    val spots = mutableStateListOf(tabs.getValue(root()))
    val top get() = spots.last()
    val depth get() = spots.size

    fun go(page: Page) {
        if (top.page.key != page.key) spots.add(Spot("${count++}", page, spots.size))
    }

    fun choose(tab: Tab) {
        spots.clear()
        spots.add(tabs.getValue(tab))
    }

    fun back() {
        if (spots.size > 1) spots.removeAt(spots.lastIndex)
        else if (top.page.tab != root()) choose(if (top.page.tab == Tab.OVERVIEW) root() else Tab.OVERVIEW)
    }

    /** Closes this one page, if it is still the one on top. */
    fun leave(spot: Spot) {
        if (top === spot) back()
    }
}

class Toast(val text: String, val action: String? = null, val onAction: () -> Unit = {})

class Question(
    val title: String, val text: String = "", val yes: String = "OK", val no: String = "Cancel", val danger: Boolean = false,
    val field: String? = null, val typed: Typed = Typed.TEXT, val start: String = "",
    /** What has to be typed before anything happens. */
    val must: String? = null,
    val onYes: (String) -> Unit,
)

/** Something that can be done with what was tapped. */
class Act(val label: String, val icon: ImageVector, val hint: String = "", val danger: Boolean = false, val run: () -> Unit)

class Menu(val title: String, val acts: List<Act>, val chosen: Int = -1)

/** What the whole app shares while it is on the screen. */
class Shell(val app: App) {
    val nav = Nav { if (app.store.shown.servers.size > 1) Tab.DASHBOARD else Tab.OVERVIEW }
    var toast by mutableStateOf<Toast?>(null)
    var question by mutableStateOf<Question?>(null)
    var menu by mutableStateOf<Menu?>(null)
    /** Counts up when something may have changed on the server: pages load anew. */
    var tick by mutableIntStateOf(0)
        private set
    /** What pages showed last, so that going back shows it at once. */
    val cache = ConcurrentHashMap<String, Any>()

    val server: Server? get() = app.store.shown.server
    /** The server the pages are about. */
    val api: Api get() = app.hub.api(server!!.id)
    val backup: Boolean get() = server?.product == Product.BACKUP
    val unraid: Boolean get() = server?.product == Product.UNRAID

    fun go(page: Page) = nav.go(page)
    fun go(key: String, content: @Composable () -> Unit) = nav.go(Page(key, content = content))

    fun say(text: String, action: String? = null, onAction: () -> Unit = {}) {
        toast = Toast(text, action, onAction)
    }

    fun refresh() {
        tick++
    }

    fun switchTo(id: String) {
        // what is asked or offered now is about the server that is left
        question = null
        menu = null
        app.store.change { it.copy(current = id) }
        nav.choose(Tab.OVERVIEW)
        refresh()
    }

    fun menu(title: String, acts: List<Act>, chosen: Int = -1) {
        if (acts.isNotEmpty()) menu = Menu(title, acts, chosen)
    }

    /** Asks before doing what cannot be undone. With [must], that word has to be typed. */
    fun confirm(title: String, text: String, yes: String, danger: Boolean = true, must: String? = null, onYes: () -> Unit) {
        question = Question(title, text, yes, danger = danger, must = must, field = must?.let { "Type $it to confirm" }, typed = Typed.CODE) { onYes() }
    }

    /**
     * Does something on the server. If the answer is a task, it is watched to its end.
     * [doing] is said at once, e.g. "Starting web01". [over] is told when the server has answered, whatever it said.
     */
    fun act(doing: String, then: () -> Unit = {}, over: () -> Unit = {}, block: (Api) -> Any?) {
        val server = server ?: return
        app.work.launch {
            try {
                val api = app.hub.api(server.id)
                val answer = withContext(Dispatchers.IO) { block(api) }
                val upid = ((answer as? kotlinx.serialization.json.JsonElement)?.text)?.takeIf { it.startsWith("UPID:") }
                then()
                refresh()
                if (upid == null) say("$doing: done") else launch { watch(doing, server, upid) }
            } catch (e: Exception) {
                fail(e, server)
            } finally {
                over()
            }
        }
    }

    private suspend fun watch(doing: String, server: Server, upid: String) {
        val node = if (server.product == Product.BACKUP) "localhost" else upid.split(':').getOrElse(1) { "" }
        // somebody may have gone to another server by then
        val log = {
            if (this.server?.id != server.id) switchTo(server.id)
            go("task/$upid") { TaskPage(node, upid) }
        }
        say("$doing…", "Log", log)
        var wait = 700L
        var failures = 0
        while (failures < 5) {
            delay(wait)
            wait = (wait * 3 / 2).coerceAtMost(4000)
            val status = try {
                withContext(Dispatchers.IO) { app.hub.api(server.id).get("nodes/${part(node)}/tasks/${part(upid)}/status").obj }.also { failures = 0 }
            } catch (e: Exception) {
                failures++
                continue
            }
            if (status.str("status") != "stopped") continue
            val exit = status.str("exitstatus")
            refresh()
            if (exit == "OK") say("$doing: done") else if (exit.startsWith("WARNINGS")) say("$doing: done, with warnings", "Log", log)
            else say("$doing failed: ${exit.take(120)}", "Log", log)
            return
        }
        say("$doing: the server does not say how it went", "Log", log)
    }

    /** Says what went wrong, and asks for what would put it right. */
    fun fail(e: Throwable, server: Server) {
        if (needs(e) != null) return solve(e, server)
        say(e.message ?: "That did not work")
    }

    /** What is missing before the server can be asked again, as the word on a button. */
    fun needs(e: Throwable): String? = when {
        e is CodeNeeded -> "Enter code"
        e is SignInNeeded -> "Sign in"
        e is ApiError && e.status == 401 && server?.token == false -> "Sign in"
        e is UnknownCertificate -> "Check certificate"
        else -> null
    }

    fun solve(e: Throwable, server: Server) {
        val hub = app.hub
        fun attempt(block: () -> Unit) {
            app.work.launch {
                try {
                    withContext(Dispatchers.IO) { block() }
                    refresh()
                } catch (again: Exception) {
                    fail(again, server)
                }
            }
        }
        when (e) {
            is UnknownCertificate -> question = Question(
                "Is this your server?",
                (if (server.pins.isEmpty()) "${e.address.host} has a certificate that this phone does not know."
                else "${e.address.host} shows another certificate than before. That is so after it was renewed or a node was added; else somebody may be in between.") + " ${server.product.compare}\n\n${e.fingerprint}",
                "It matches",
            ) {
                app.store.change(server.id) { it.copy(pins = (it.pins + e.fingerprint).distinct()) }
                refresh()
            }
            is CodeNeeded -> {
                val kind = if ("totp" in e.kinds) "totp" else e.kinds.first()
                question = Question(
                    "Second factor", "For ${e.username} on ${server.name}.", "Sign in",
                    field = if (kind == "totp") "Code from your authenticator" else "Recovery key",
                    typed = if (kind == "totp") Typed.NUMBER else Typed.CODE,
                ) { code -> attempt { hub.api(server.id).answer(e, kind, code) } }
            }
            else -> question = Question(
                "Password", "For ${server.user} on ${server.name}.", "Sign in", field = "Password", typed = Typed.SECRET,
            ) { password ->
                hub.password(server.id, password)
                attempt { hub.api(server.id).login() }
            }
        }
    }
}

val LocalShell = staticCompositionLocalOf<Shell> { error("No shell") }
val LocalSpot = staticCompositionLocalOf<Spot> { error("No spot") }

val shell: Shell
    @Composable @ReadOnlyComposable get() = LocalShell.current
