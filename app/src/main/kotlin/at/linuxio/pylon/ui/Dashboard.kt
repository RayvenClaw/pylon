package at.linuxio.pylon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import at.linuxio.pylon.Health
import at.linuxio.pylon.Sums
import at.linuxio.pylon.api.Product
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.num
import at.linuxio.pylon.data.Server
import at.linuxio.pylon.health
import java.util.stream.Collectors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

private const val OFTEN = 10_000L

/** Asks all [servers] again and again how they are, and says what each said last. */
@Composable
private fun healths(servers: List<Server>): Pair<Map<String, Health>, Boolean> {
    val shell = shell
    val seen = remember { mutableStateMapOf<String, Health>().apply { servers.forEach { s -> (shell.cache["health/${s.id}"] as? Health)?.let { put(s.id, it) } } } }
    val asking = remember { mutableStateMapOf<String, Boolean>() }
    val owner = LocalLifecycleOwner.current
    // each by itself: one that does not answer must not keep the others waiting
    for (server in servers) key(server.id) {
        LaunchedEffect(shell.tick, owner) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    asking[server.id] = true
                    try {
                        val now = withContext(Dispatchers.IO) { health(shell.app, server) }
                        seen[server.id] = now
                        shell.cache["health/${server.id}"] = now
                    } finally {
                        asking.remove(server.id)
                    }
                    delay(OFTEN)
                }
            }
        }
    }
    return seen to servers.any { asking[it.id] == true }
}

/** Everything there is, of all servers together: what there is of it, what is taken, and what is wrong. */
@Composable
fun Dashboard() {
    val shell = shell
    val servers = shell.app.store.shown.servers
    val (seen, busy) = healths(servers)
    val page = remember { Loaded<Unit>().apply { value = Unit } }
    page.busy = busy
    val known = servers.mapNotNull { server -> seen[server.id]?.let { server to it } }
    val hosts = servers.filter { it.product != Product.BACKUP }
    fun guests() = if (hosts.size > 1) shell.go("everywhere") { AllGuests() } else shell.first(hosts) { if (it.product == Product.UNRAID) Tab.DOCKER else Tab.GUESTS }
    Screen("Dashboard", page, main = true, actions = { if (hosts.size > 1) IconButton(Icons.Search, "Find a guest", onClick = ::guests) }) {
        val all = known.mapNotNull { it.second.sums }.fold(Sums(), Sums::plus)
        val virtual = hosts.isNotEmpty()
        val backup = servers.any { it.product == Product.BACKUP }
        item {
            Row(Modifier.padding(horizontal = Sizes.edge), Arrangement.spacedBy(10.dp)) {
                if (virtual) Figure("${all.guestsUp}", "of ${plural(all.guests, "guest")} running", Modifier.weight(1f), strong = true) { guests() }
                if (virtual) Figure("${all.nodesUp}/${all.nodes}", "nodes online", Modifier.weight(1f), bad = all.nodesUp < all.nodes) { shell.first(hosts) { if (it.product == Product.UNRAID) Tab.OVERVIEW else Tab.NODES } }
                else Figure("${all.stores}", if (all.stores == 1) "datastore" else "datastores", Modifier.weight(1f), strong = true) { shell.first(servers) { Tab.STORES } }
            }
        }
        item {
            Card(Modifier.padding(horizontal = Sizes.edge), title = "All together") {
                val silent = servers.size - known.count { it.second.sums != null }
                Meter("Processor", if (all.cores > 0) "${percent(all.busy / all.cores)} of ${plural(all.cores.toInt(), "core")}" else "not known", if (all.cores > 0) (all.busy / all.cores).toFloat() else 0f)
                Meter("Memory", room(all.memoryUsed, all.memory), share(all.memoryUsed, all.memory))
                if (virtual) Meter("Storage", room(all.storageUsed, all.storage), share(all.storageUsed, all.storage))
                if (backup) Meter("Backups", room(all.backupUsed, all.backup), share(all.backupUsed, all.backup))
                if (silent > 0 && !page.busy) Muted("Without ${plural(silent, "server")} that ${if (silent == 1) "does" else "do"} not answer.")
            }
        }
        item { Section("Servers") }
        items(servers.map { shell.glance(it, seen[it.id]) })
        item { Busiest(known.filter { it.first.product == Product.VE }.flatMap { (server, health) -> health.running.map { server to it } }, many = servers.count { it.product == Product.VE } > 1) }
        // those that answer: which they are has to stay the same while the charts are looked at
        val parts = known.filter { it.second.sums != null && it.first.product != Product.UNRAID }.map { (server, health) -> Part(server, health.online, health.sums?.cores ?: 0.0) }
        if (parts.isNotEmpty()) item { History(everything(shell, parts), clusterGraphs, if (servers.any { it.product == Product.UNRAID }) "History without Unraid" else "History of all") }
    }
}

/** The guests of all servers, to find one of which it is not known where it is. */
@Composable
fun AllGuests() {
    val shell = shell
    val servers = shell.app.store.shown.servers.filter { it.product != Product.BACKUP }
    val (seen, busy) = healths(servers)
    var search by rememberSaveable { mutableStateOf("") }
    var show by rememberSaveable { mutableStateOf(0) }
    val page = remember { Loaded<Unit>().apply { value = Unit } }
    page.busy = busy
    Screen(
        "All guests", page,
        head = {
            Field(search, { search = it }, "Search name, ID or tag", Modifier.padding(horizontal = Sizes.edge), typed = Typed.CODE, last = true)
            Segments(guestStates, show, Modifier.padding(horizontal = Sizes.edge, vertical = 8.dp)) { show = it }
        },
    ) {
        val found = servers.flatMap { server ->
            seen[server.id]?.guests.orEmpty().filter { it.matches(search, show) }.map { row ->
                // without what can be done with it: that would be asked of the server the app is on
                val item = if (server.product == Product.UNRAID) shell.unraidItem(row) else shell.guestItem(row)
                Item(item.title, item.hint, item.icon, item.tone, item.tag, group = server.name, open = {
                    if (shell.server?.id != server.id) shell.switchTo(server.id)
                    if (server.product == Product.UNRAID) shell.openUnraid(row) else shell.openGuest(guestOf(row))
                })
            }
        }
        val silent = servers.filter { seen[it.id]?.reached == false }
        if (silent.isNotEmpty()) item { Muted("Without ${silent.joinToString { it.name }}: no answer.", Modifier.padding(horizontal = Sizes.pad)) }
        if (found.isEmpty() && !busy) item { Empty(Icons.Search, "Nothing found", "No guest matches what you chose.") }
        items(found)
    }
}

private fun room(used: Long, of: Long) = if (of > 0) "${usage(used, of)} · ${size((of - used).coerceAtLeast(0))} free" else "not known"

/** The page of the one server that it can only be about, or of a chosen one of [those]. */
private fun Shell.first(those: List<Server>, tab: (Server) -> Tab) {
    fun open(server: Server) {
        switchTo(server.id)
        nav.choose(tab(server))
    }
    if (those.size == 1) open(those.single()) else menu("Of which server?", those.map { Act(it.name, it.product.icon) { open(it) } })
}

private fun Shell.glance(server: Server, health: Health?): Item {
    val troubles = health?.troubles?.values.orEmpty().groupingBy { it }.eachCount().map { (text, times) -> if (times > 1) "$text, $times times" else text }
    // a line of a list has four lines at most
    val told = (if (troubles.size > 2) troubles.take(1) + "and ${troubles.size - 1} more" else troubles).joinToString("") { "\n$it" }
    val sums = health?.sums?.takeIf { it.cores > 0 }
    return Item(
        server.name, if (health == null) "Asking…" else health.line + sums?.let { "\nCPU ${percent(it.busy / it.cores)} · RAM ${usage(it.memoryUsed, it.memory)}" }.orEmpty() + told,
        server.product.icon,
        if (health == null) Tone.OFF else if (!health.reached) Tone.BAD else if (troubles.isNotEmpty()) Tone.WARN else if (health.sums == null) Tone.OFF else Tone.OK,
        open = { switchTo(server.id) },
    )
}

/** Which guests take the most, of what is given to all. With [many] servers it is said where each is. */
@Composable
fun Busiest(running: List<Pair<Server, JsonObject>>, many: Boolean = false) {
    val shell = shell
    var by by rememberSaveable { mutableStateOf(0) }
    if (running.isEmpty()) return
    fun cores(guest: JsonObject) = (guest.num("cpu") ?: 0.0) * guest.long("maxcpu")
    Card(Modifier.padding(horizontal = Sizes.edge), title = "Busiest guests", spacing = 4.dp) {
        Segments(listOf("Processor", "Memory"), by) { by = it }
        for ((server, row) in running.sortedByDescending { (_, it) -> if (by == 0) cores(it) else it.long("mem").toDouble() }.take(5)) {
            val guest = guestOf(row)
            val share = if (by == 0) (row.num("cpu") ?: 0.0).toFloat() else share(row.long("mem"), row.long("maxmem"))
            ItemRow(
                Item(
                    guest.label,
                    words(
                        if (by == 0) "${percent(row.num("cpu") ?: 0.0)} of ${plural(row.long("maxcpu").toInt(), "core")}" else usage(row.long("mem"), row.long("maxmem")),
                        "on ${guest.node}", if (many) server.name else null,
                    ),
                    if (guest.vm) Icons.Monitor else Icons.Cube, share = share,
                    open = {
                        if (shell.server?.id != server.id) shell.switchTo(server.id)
                        shell.openGuest(guest)
                    },
                ),
            )
        }
    }
}

/** One server's share in the history of all: its nodes, or the one machine of a Backup Server with its [cores]. */
class Part(val server: Server, val nodes: List<String>, val cores: Double)

/** All servers as if they were one. Each is asked itself: what the page is given to ask is only one of them. */
private fun everything(shell: Shell, parts: List<Part>) = Source("all/" + parts.joinToString(";") { "${it.server.id}:${it.nodes.joinToString(",")}" }) { _, frame, peaks ->
    together(
        parts.parallelStream().map { part ->
            runCatching {
                val api = shell.app.hub.api(part.server.id)
                if (part.server.product == Product.VE) part.nodes.mapNotNull { node -> runCatching { nodeSource(node).past(api, frame, peaks) }.getOrNull() }
                // it does not say how many cores it has where it says how busy they were
                else listOf(backupSource.past(api, frame, peaks).map { if (it.values.isEmpty()) it else Sample(it.time, it.values + ("maxcpu" to part.cores)) })
            }.getOrDefault(emptyList())
        }.collect(Collectors.toList()).flatten(),
    )
}
