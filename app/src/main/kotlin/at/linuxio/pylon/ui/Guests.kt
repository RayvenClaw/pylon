package at.linuxio.pylon.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.num
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.str
import kotlinx.serialization.json.JsonObject

/** One virtual machine or container: where it is and which it is. */
data class Guest(val node: String, val type: String, val vmid: Long, val name: String) {
    val vm get() = type == "qemu"
    val path get() = "nodes/$node/$type/$vmid"
    val label get() = name.ifEmpty { "$vmid" }
}

fun guestOf(row: JsonObject) = Guest(row.str("node"), row.str("type"), row.long("vmid"), row.str("name"))

fun tone(status: String) = when (status) {
    "running" -> Tone.OK
    "paused", "suspended", "prelaunch" -> Tone.WARN
    else -> Tone.OFF
}

fun Shell.guestItem(row: JsonObject, group: String? = null): Item {
    val guest = guestOf(row)
    val status = row.str("status")
    val running = status == "running"
    return Item(
        "${guest.vmid} ${guest.name}",
        words(
            guest.node,
            if (row.bool("template")) "template" else status,
            if (running) "CPU ${percent(row.num("cpu") ?: 0.0)}" else null,
            if (running) "RAM ${size(row.long("mem"))}" else null,
            row.opt("tags")?.replace(";", ", "),
        ),
        if (guest.vm) Icons.Monitor else Icons.Cube,
        tone(status),
        tag = row.opt("lock") ?: row.opt("hastate")?.takeIf { it == "error" },
        menu = if (row.bool("template")) emptyList() else power(guest, status),
        group = group,
        open = { openGuest(guest) },
    )
}

/** What starts and ends a guest, as far as its state allows. */
fun Shell.power(guest: Guest, status: String): List<Act> {
    fun run(verb: String, doing: String, vararg params: Pair<String, Any?>) = act("$doing ${guest.label}") { it.post("${guest.path}/status/$verb", *params) }
    fun ask(title: String, text: String, yes: String, then: () -> Unit) = confirm(title, text, yes) { then() }
    val name = guest.label
    return when (status) {
        "running" -> listOfNotNull(
            Act("Console", Icons.Terminal) { console(guest) },
            Act("Shut down", Icons.Power, "Asks the system inside to end") { ask("Shut down $name?", "", "Shut down") { run("shutdown", "Shutting down") } },
            Act("Reboot", Icons.Restart) { ask("Reboot $name?", "", "Reboot") { run("reboot", "Rebooting") } },
            Act("Pause", Icons.Pause) { run("suspend", "Pausing") }.takeIf { guest.vm },
            Act("Hibernate", Icons.Download, "Writes memory to disk and stops") { run("suspend", "Hibernating", "todisk" to true) }.takeIf { guest.vm },
            Act("Reset", Icons.Restart, "Like the reset button", danger = true) { ask("Reset $name?", "What was not saved inside is lost.", "Reset") { run("reset", "Resetting") } }.takeIf { guest.vm },
            Act("Stop", Icons.Stop, "Like pulling the plug", danger = true) { ask("Stop $name?", "It is switched off at once. What was not saved inside is lost.", "Stop") { run("stop", "Stopping") } },
        )
        "paused", "suspended" -> listOf(
            Act("Resume", Icons.Play) { run("resume", "Resuming") },
            Act("Stop", Icons.Stop, danger = true) { ask("Stop $name?", "It is switched off at once.", "Stop") { run("stop", "Stopping") } },
        )
        "stopped" -> listOf(Act("Start", Icons.Play) { run("start", "Starting") })
        else -> emptyList()
    }
}

val guestStates = listOf("All", "Running", "Stopped")

/** Whether a guest is one of those that are looked for: by a word, and by its place in [guestStates]. */
fun JsonObject.matches(search: String, show: Int) = (show == 0 || (str("status") == "running") == (show == 1)) &&
    (search.isBlank() || listOf(str("name"), str("vmid"), str("tags")).any { it.contains(search.trim(), ignoreCase = true) })

@Composable
fun Guests() {
    val shell = shell
    val loaded = load("cluster", every = 8000, get = ::cluster)
    var search by rememberSaveable { mutableStateOf("") }
    var show by rememberSaveable { mutableStateOf(0) }
    var type by rememberSaveable { mutableStateOf("") }
    var node by rememberSaveable { mutableStateOf("") }
    var tag by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf("ID") }
    fun found(cluster: Cluster) = cluster.guests.filter { g ->
        g.matches(search, show) && (type.isEmpty() || g.str("type") == type) && (node.isEmpty() || g.str("node") == node) && (tag.isEmpty() || tag in g.str("tags").split(';'))
    }.let { list ->
        when (sort) {
            "name" -> list.sortedBy { it.str("name").lowercase() }
            "CPU" -> list.sortedByDescending { it.num("cpu") ?: 0.0 }
            "memory" -> list.sortedByDescending { it.long("mem") }
            else -> list
        }
    }
    Screen(
        "Guests", loaded, main = true,
        actions = {
            IconButton(Icons.More, "Actions for several") {
                // those that are seen, and no others
                loaded.value?.let { all -> found(all).let { shell.several(it, it.size < all.guests.size) } }
            }
        },
        head = {
            Field(search, { search = it }, "Search name, ID or tag", Modifier.padding(horizontal = Sizes.edge), typed = Typed.CODE, last = true)
            Segments(guestStates, show, Modifier.padding(horizontal = Sizes.edge, vertical = 8.dp)) { show = it }
            ChipLine(Modifier.padding(bottom = 8.dp)) {
                fun pick(title: String, all: List<Pair<String, String>>, now: String, set: (String) -> Unit) =
                    shell.menu(title, all.map { (value, label) -> Act(label, Icons.List) { set(value) } }, all.indexOfFirst { it.first == now })
                Chip(if (type == "qemu") "Virtual machines" else if (type == "lxc") "Containers" else "Type", type.isNotEmpty(), more = true) {
                    pick("Type", listOf("" to "All", "qemu" to "Virtual machines", "lxc" to "Containers"), type) { type = it }
                }
                val nodes = loaded.value?.nodes.orEmpty().map { it.str("node") }
                if (nodes.size > 1) Chip(node.ifEmpty { "Node" }, node.isNotEmpty(), more = true) { pick("Node", listOf("" to "All nodes") + nodes.map { it to it }, node) { node = it } }
                val tags = loaded.value?.guests.orEmpty().flatMap { it.str("tags").split(';') }.filter { it.isNotEmpty() }.distinct().sorted()
                if (tags.isNotEmpty()) Chip(tag.ifEmpty { "Tag" }, tag.isNotEmpty(), more = true) { pick("Tag", listOf("" to "All tags") + tags.map { it to it }, tag) { tag = it } }
                Chip("By $sort", false, more = true) { pick("Sort by", listOf("ID", "name", "CPU", "memory").map { it to it }, sort) { sort = it } }
            }
        },
    ) { cluster ->
        val found = found(cluster)
        if (found.isEmpty()) item {
            if (cluster.guests.isEmpty()) Empty(Icons.Monitor, "No guests yet", "Add a virtual machine or a container with the button below.")
            else Empty(Icons.Search, "Nothing found", "No guest matches what you chose.")
        }
        items(found.map { shell.guestItem(it) })
    }
}

/** What is done with many at once: with all guests, or the [some] that were searched for. */
private fun Shell.several(guests: List<JsonObject>, some: Boolean) {
    fun named(which: List<JsonObject>) = which.take(12).joinToString("\n") { "${it.long("vmid")} ${it.str("name")}" } + if (which.size > 12) "\nand ${which.size - 12} more" else ""
    /** All are tried, and then it is said of which it went wrong. */
    fun each(doing: String, which: List<JsonObject>, ask: (Api, JsonObject) -> Unit) = act("$doing ${plural(which.size, "guest")}") { api ->
        val failed = which.mapNotNull { row -> runCatching { ask(api, row) }.exceptionOrNull()?.let { "${row.str("name")}: ${it.message}" } }
        if (failed.isNotEmpty()) throw java.io.IOException(failed.joinToString("\n"))
        null
    }
    fun power(verb: String, doing: String, which: List<JsonObject>) {
        if (which.isEmpty()) return say("There is no guest for that")
        confirm("$doing ${plural(which.size, "guest")}?", named(which), doing) { each(doing, which) { api, row -> api.post("${guestOf(row).path}/status/$verb") } }
    }
    val real = guests.filter { !it.bool("template") }
    if (real.isEmpty()) return say("There is no guest for that")
    val running = real.filter { it.str("status") == "running" }
    menu(
        if (some) "For the ${plural(real.size, "guest")} shown" else "For all guests",
        listOf(
            Act("Start all stopped", Icons.Play) { power("start", "Start", real.filter { it.str("status") == "stopped" }) },
            Act("Shut down all running", Icons.Power) { power("shutdown", "Shut down", running) },
            Act("Take a snapshot of each", Icons.Camera2) {
                question = Question("Snapshot of ${plural(real.size, "guest")}", named(real), "Take snapshots", field = "Name", typed = Typed.CODE, start = "snap${System.currentTimeMillis() / 1000 % 1_000_000}") { name ->
                    each("Snapshot of", real) { api, row -> api.post("${guestOf(row).path}/snapshot", "snapname" to name.trim()) }
                }
            },
            Act("Back up", Icons.Backup) { backupSeveral(real) },
            Act("Stop all running", Icons.Stop, danger = true) { power("stop", "Stop", running) },
        ),
    )
}

private fun Shell.backupSeveral(guests: List<JsonObject>) = form(
    "Back up ${plural(guests.size, "guest")}", "Back up", note = guests.joinToString { it.str("name").ifEmpty { it.str("vmid") } },
    ask = { api ->
        // one that all of their nodes have
        val storages = guests.map { it.str("node") }.distinct().map { node -> storages(api, node, "backup") }.reduce { some, more -> some.filter { one -> more.any { it.value == one.value } } }
        if (storages.isEmpty()) throw java.io.IOException("There is no storage for backups that all of their nodes have")
        listOf(
            In("storage", "Storage", Kind.CHOICE, storages.first().value, required = true, choices = storages),
            choice("mode", "Mode", "snapshot", "snapshot" to "Snapshot: keeps running", "suspend" to "Suspend: a short pause", "stop" to "Stop: most consistent"),
        )
    },
) { api, v ->
    guests.groupBy { it.str("node") }.forEach { (node, those) ->
        api.post("nodes/$node/vzdump", "vmid" to those.joinToString(",") { it.str("vmid") }, "storage" to v["storage"], "mode" to v["mode"], "compress" to "zstd", "notes-template" to "{{guestname}}", "remove" to 0)
    }
    null
}
