package at.linuxio.pylon.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.ApiError
import at.linuxio.pylon.api.FAILED
import at.linuxio.pylon.api.UNKNOWN
import at.linuxio.pylon.api.array
import at.linuxio.pylon.api.ask
import at.linuxio.pylon.api.bare
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.child
import at.linuxio.pylon.api.children
import at.linuxio.pylon.api.containers
import at.linuxio.pylon.api.does
import at.linuxio.pylon.api.kilobytes
import at.linuxio.pylon.api.listen
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.machine
import at.linuxio.pylon.api.machines
import at.linuxio.pylon.api.metrics
import at.linuxio.pylon.api.notices
import at.linuxio.pylon.api.num
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.restart
import at.linuxio.pylon.api.str
import at.linuxio.pylon.api.warnings
import at.linuxio.pylon.may
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

// Unraid: what its API tells and lets do. It asks GraphQL, see core's Unraid.kt.

/** A moment as GraphQL writes it. 0 if it is none. */
private fun JsonObject.moment(name: String): Long = opt(name)?.let { runCatching { Instant.parse(it).epochSecond }.getOrNull() } ?: 0

/** "TOO_MANY_MISSING_DISKS" as words. */
private fun spoken(constant: String) = constant.lowercase().replace('_', ' ')

/** Says at once that it began, because the server answers only when it is over, and that can take minutes. */
private fun Shell.begin(doing: String, block: (Api) -> Any?) {
    say("$doing…")
    act(doing, block = block)
}

// The array and its disks

fun arrayTrouble(state: String) = when (state) {
    "STOPPED" -> "The array is stopped"
    else -> "The array cannot run: ${spoken(state)}"
}

fun disksOf(array: JsonObject) = listOf("parities", "disks", "caches").flatMap { array.children(it) }

/** What is wrong with a disk, as the end of a sentence that begins with its name. */
fun diskTrouble(disk: JsonObject): String? = when (disk.str("status")) {
    "DISK_NP_MISSING" -> "is missing"
    "DISK_INVALID" -> "has no valid content"
    "DISK_WRONG" -> "is not the one that belongs there"
    "DISK_DSBL", "DISK_NP_DSBL", "DISK_DSBL_NEW" -> "is disabled"
    else -> null
}

private fun diskItem(disk: JsonObject, group: String): Item {
    val trouble = diskTrouble(disk)
    val errors = disk.long("numErrors")
    val temperature = disk.num("temp")
    val total = disk.kilobytes("fsSize")
    val hot = temperature != null && (disk.num("critical") ?: 0.0).let { it > 0 && temperature >= it }
    val warm = temperature != null && (disk.num("warning") ?: 0.0).let { it > 0 && temperature >= it }
    return Item(
        disk.str("name"),
        words(
            trouble, if (errors > 0) plural(errors.toInt(), "read error") else null,
            if (total > 0) usage(disk.kilobytes("fsUsed"), total) else if (disk.long("size") > 0) size(disk.long("size") * 1024) else null,
            disk.opt("fsType")?.takeIf { it != "auto" }, temperature?.let { "${it.roundToInt()} °C" },
            if (disk.opt("isSpinning") != null && !disk.bool("isSpinning") && disk.bool("rotational")) "asleep" else null,
            disk.opt("device"), disk.opt("comment"),
        ),
        Icons.Disk, if (trouble != null || errors > 0 || hot) Tone.BAD else if (warm) Tone.WARN else Tone.OK,
        share = if (total > 0) share(disk.kilobytes("fsUsed"), total) else null, group = group,
    )
}

@Composable
private fun Parity(parity: JsonObject, array: JsonObject) {
    val shell = shell
    if (array.children("parities").isEmpty()) return
    val status = parity.str("status")
    val busy = status == "RUNNING" || status == "PAUSED"
    fun tell(doing: String, verb: String) = Act(doing, Icons.Shield) { shell.act("Parity check: ${doing.lowercase()}") { it.ask("mutation { parityCheck { $verb } }"); null } }
    Card(Modifier.padding(horizontal = Sizes.edge), title = "Parity") {
        if (busy) Meter(
            if (status == "PAUSED") "Check paused" else "Checking", words("${parity.long("progress")} %", parity.opt("speed")?.takeIf { status == "RUNNING" && it != "0" }?.let { "$it MB/s" }),
            parity.long("progress") / 100f,
        ) else Fact(
            "Last check",
            when (status) {
                "NEVER_RUN", "" -> "Never"
                else -> words(spoken(status).replaceFirstChar { it.uppercase() }, parity.moment("date").takeIf { it > 0 }?.let(::moment), parity.long("duration").takeIf { it > 0 }?.let { "took ${span(it)}" })
            },
        )
        NavRow("Earlier checks", icon = Icons.List) { shell.parityHistory() }
        if (array.str("state") == "STARTED") Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            if (busy) {
                val (word, verb) = if (status == "PAUSED") "Resume" to "resume" else "Pause" to "pause"
                Button(word, Modifier.weight(1f), if (status == "PAUSED") Icons.Play else Icons.Pause, onClick = tell(word, verb).run)
                Button("Cancel", Modifier.weight(1f), Icons.Stop, danger = true) {
                    shell.confirm("Cancel the parity check?", "The next one begins anew.", "Cancel it") { tell("Cancel", "cancel").run() }
                }
            } else Button("Check parity", Modifier.weight(1f), Icons.Check) {
                shell.menu(
                    "Check parity",
                    listOf(
                        Act("Only look for errors", Icons.Search, "Nothing is written") { tell("Start", "start(correct: false)").run() },
                        Act("Also correct the parity", Icons.Edit, "Where it does not fit the data, it is written anew") { tell("Start", "start(correct: true)").run() },
                    ),
                )
            }
        }
    }
}

private fun Shell.parityHistory() = list("Parity checks", "unraid/parity", "No parity check has run yet.") { api ->
    api.ask("{ parityHistory { date duration speed status errors } }").children("parityHistory").map { check ->
        val status = check.str("status")
        val errors = check.long("errors")
        Item(
            check.moment("date").takeIf { it > 0 }?.let(::moment) ?: "At an unknown time",
            words(spoken(status), check.long("duration").takeIf { it > 0 }?.let(::span), rate(check.str("speed")), plural(errors.toInt(), "error")),
            Icons.Shield, if (status == "FAILED" || errors > 0) Tone.BAD else if (status == "COMPLETED") Tone.OK else Tone.OFF,
        )
    }
}

/** Unraid writes down bytes in a second, or words of its own. */
private fun rate(speed: String): String? = speed.toDoubleOrNull()?.let { if (it > 0) Measure.RATE.write(it) else null } ?: speed.takeIf { it.any(Char::isLetter) && it != "Unavailable" }

private fun Shell.startArray() = form(
    "Start the array", "Start", "Asking the array to start",
    ask = { _ -> listOf(In("password", "Passphrase", Kind.SECRET, hint = "Only if its disks are encrypted")) },
) { api, v ->
    setArray(api, "START", v.opt("password"))
    null
}

private fun setArray(api: Api, state: String, password: String? = null) = api.ask(
    "mutation (\$input: ArrayStateInput!) { array { setState(input: \$input) { id state } } }",
    "input" to listOfNotNull("desiredState" to state, password?.let { "decryptionPassword" to it }).toMap(),
)

@Composable
fun ArrayPage() {
    val shell = shell
    val loaded = load("unraid/array", every = 8000) { it.array() }
    Screen("Array", loaded, main = true) { array ->
        val state = array.str("state")
        val space = array.child("capacity").child("kilobytes")
        item {
            Card(Modifier.padding(horizontal = Sizes.edge)) {
                if (state == "STARTED") Meter("Space", usage(space.kilobytes("used"), space.kilobytes("total")), share(space.long("used"), space.long("total")))
                else Notice(arrayTrouble(state), danger = state != "STOPPED")
                if (state == "STARTED") Button("Stop the array", Modifier.fillMaxWidth(), Icons.Stop, danger = true) {
                    shell.confirm("Stop the array?", "All containers and virtual machines are stopped, and no share can be reached until it is started again.", "Stop") {
                        shell.act("Asking the array to stop") { setArray(it, "STOP"); null }
                    }
                } else if (state == "STOPPED") Button("Start the array", Modifier.fillMaxWidth(), Icons.Play, primary = true) { shell.startArray() }
                else Muted("Put it right in the web interface.")
            }
        }
        item { Parity(array.child("parityCheckStatus"), array) }
        items(
            array.children("parities").map { diskItem(it, "Parity disks") } + array.children("disks").map { diskItem(it, "Data disks") } +
                array.children("caches").map { diskItem(it, "Pools") } + listOfNotNull(array["boot"] as? JsonObject).map { diskItem(it, "Boot device") },
        )
    }
}

// Containers and virtual machines

private fun JsonObject.kind() = if (str("type") == "vm") "vm" else "docker"

fun Shell.openUnraid(row: JsonObject) = if (row.kind() == "docker") openContainer(row.str("name")) else nav.choose(Tab.MACHINES)

/** What is measured of a container: in words, as docker says it. */
private fun JsonObject.cpu() = percent((num("cpuPercent") ?: 0.0) / 100)
private fun JsonObject.ram() = str("memUsage").substringBefore('/').trim()

/** A container or machine of Unraid as a line. With [acts] its menu has what can be done with it. */
fun Shell.unraidItem(row: JsonObject, stats: JsonObject? = null, acts: Boolean = false): Item {
    val status = row.str("status")
    val docker = row.kind() == "docker"
    return Item(
        row.str("name"),
        if (docker) words(
            row.opt("said") ?: status, if (status == "running") stats?.let { "CPU ${it.cpu()}" } else null, if (status == "running") stats?.let { "RAM ${it.ram()}" } else null, row.opt("image"),
        ) else status,
        if (docker) Icons.Cube else Icons.Monitor, if (status == "crashed") Tone.BAD else tone(status),
        tag = if (row.bool("isUpdateAvailable")) "update" else null,
        menu = if (!acts) emptyList() else if (docker) containerActs(row) else machineActs(row),
        open = if (docker) ({ openContainer(row.str("name")) }) else null,
    )
}

private fun Shell.containerActs(row: JsonObject): List<Act> {
    val name = row.str("name")
    val id = row.str("id")
    fun run(doing: String, verb: String) = begin("$doing $name") { it.does("docker", verb, id) }
    val stop = Act("Stop", Icons.Stop) { confirm("Stop $name?", "", "Stop") { run("Stopping", "stop") } }
    return when (row.str("status")) {
        "running" -> listOf(
            stop,
            Act("Restart", Icons.Restart) { confirm("Restart $name?", "", "Restart") { begin("Restarting $name") { it.restart(id) } } },
            Act("Pause", Icons.Pause) { run("Pausing", "pause") },
        )
        "paused" -> listOf(Act("Resume", Icons.Play) { run("Resuming", "unpause") }, stop)
        else -> listOf(Act("Start", Icons.Play) { run("Starting", "start") })
    } + listOfNotNull(
        Act("Update", Icons.Download, if (row.bool("isUpdateAvailable")) "There is a newer image" else "Gets the newest image and makes the container anew") {
            confirm("Update $name?", "The newest image is fetched and the container made anew from it. This can take some minutes.", "Update", danger = false) { run("Updating", "updateContainer") }
            // what was not made from a template of Unraid cannot be made again by it
        }.takeIf { !row.bool("isOrphaned") },
        Act("Remove", Icons.Trash, "The container, not what it keeps in shares", danger = true) {
            confirm("Remove $name?", "What was written inside the container is lost. Its folders in shares stay, and so does its image.", "Remove", must = name) { remove(row) }
        },
    )
}

private fun Shell.remove(row: JsonObject) {
    val spot = nav.top
    val name = row.str("name")
    act("Removing $name", then = { if (spot.page.key == "container/$name") nav.leave(spot) }) { api ->
        // one that runs is not removed
        if (row.str("status") != "stopped") api.does("docker", "stop", row.str("id"))
        api.ask("mutation (\$id: PrefixedID!) { docker { removeContainer(id: \$id, withImage: false) } }", "id" to row.str("id"))
        null
    }
}

private fun Shell.machineActs(row: JsonObject): List<Act> {
    val name = row.str("name")
    fun run(doing: String, verb: String) = begin("$doing $name") { it.does("vm", verb, row.str("id")) }
    val kill = Act("Force stop", Icons.Stop, "Like pulling the plug", danger = true) {
        confirm("Force $name to stop?", "It is switched off at once. What was not saved inside is lost.", "Force stop") { run("Stopping", "forceStop") }
    }
    return when (row.str("status")) {
        "running" -> listOf(
            Act("Shut down", Icons.Power, "Switched off after 10 seconds if it does not listen") {
                confirm("Shut down $name?", "Unraid asks the system inside to end, and switches the machine off if that takes longer than 10 seconds. What is not saved by then is lost.", "Shut down") { run("Shutting down", "stop") }
            },
            Act("Reboot", Icons.Restart) { confirm("Reboot $name?", "If the system inside takes longer than 10 seconds to end, Unraid gives up, and the machine may stay off.", "Reboot") { run("Rebooting", "reboot") } },
            Act("Pause", Icons.Pause) { run("Pausing", "pause") },
            Act("Reset", Icons.Restart, "Like the reset button", danger = true) { confirm("Reset $name?", "What was not saved inside is lost.", "Reset") { run("Resetting", "reset") } },
            kill,
        )
        "paused" -> listOf(Act("Resume", Icons.Play) { run("Resuming", "resume") }, kill)
        "stopped" -> listOf(Act("Start", Icons.Play) { run("Starting", "start") })
        else -> listOf(kill)
    }
}

/** What docker measures of each container that runs, by its id, for as long as the page is looked at. */
@Composable
private fun stats(): Map<String, JsonObject> {
    val shell = shell
    val id = shell.server?.id
    val seen = remember(id) { mutableStateMapOf<String, JsonObject>() }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(id, owner) {
        if (id == null) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val over = CompletableDeferred<Exception?>()
                val line = runCatching {
                    shell.app.hub.api(id).listen(
                        "subscription { dockerContainerStats { id cpuPercent memUsage memPercent netIO blockIO } }",
                        next = { it.child("dockerContainerStats").let { one -> seen[one.bare()] = one } }, end = { over.complete(it) },
                    )
                }.getOrNull() ?: break
                val why = try {
                    over.await()
                } finally {
                    line.close()
                }
                seen.clear()
                // older versions do not measure, and a key may not be allowed to ask: the page is whole without it
                if (why is ApiError) break
                delay(10_000)
            }
        }
    }
    return seen
}

/** A list of containers or machines with a search above it. */
@Composable
private fun Found(title: String, what: String, loaded: Loaded<List<JsonObject>>, actions: @Composable () -> Unit = {}, none: @Composable () -> Unit, line: (JsonObject) -> Item) {
    var search by rememberSaveable { mutableStateOf("") }
    var show by rememberSaveable { mutableStateOf(0) }
    Screen(
        title, loaded, main = true, actions = { actions() },
        head = {
            Field(search, { search = it }, "Search name", Modifier.padding(horizontal = Sizes.edge), typed = Typed.CODE, last = true)
            Segments(guestStates, show, Modifier.padding(horizontal = Sizes.edge, vertical = 8.dp)) { show = it }
        },
    ) { all ->
        val found = all.filter { it.matches(search, show) }
        if (all.isEmpty()) item { none() } else if (found.isEmpty()) item { Empty(Icons.Search, "Nothing found", "No $what matches what you chose.") }
        items(found.map(line))
    }
}

@Composable
fun Containers() {
    val shell = shell
    val stats = stats()
    Found(
        "Docker", "container", load("unraid/docker", every = 8000) { it.containers() },
        actions = {
            IconButton(Icons.More, "More") {
                shell.menu("Docker", listOf(Act("Update all", Icons.Download, "Those for which there is a newer image") {
                    shell.confirm("Update all containers?", "For each that has one, the newer image is fetched and the container made anew. This can take long.", "Update", danger = false) {
                        shell.begin("Updating all containers") { it.ask("mutation { docker { updateAllContainers { id } } }") }
                    }
                }))
            }
        },
        none = { Empty(Icons.Cube, "No containers", "Containers are added in the web interface, under Apps or Docker.") },
    ) { shell.unraidItem(it, stats[it.bare()], acts = true) }
}

@Composable
fun Machines() {
    val shell = shell
    val loaded = load("unraid/vms", every = 8000) { api ->
        try {
            api.machines()
        } catch (e: ApiError) {
            // what it says if the service is turned off
            if (e.status == FAILED && "not available" in e.message.orEmpty()) emptyList() else throw e
        }
    }
    Found(
        "VMs", "machine", loaded,
        none = { Empty(Icons.Monitor, "No virtual machines", "There are none, or virtual machines are turned off under Settings → VM Manager. They are made in the web interface.") },
    ) { shell.unraidItem(it, acts = true) }
}

private fun Shell.openContainer(name: String) = go("container/$name") { ContainerPage(name) }

/** A container is known by its name: when it is updated it gets another id. */
@Composable
private fun ContainerPage(name: String) {
    val shell = shell
    val context = LocalContext.current
    val loaded = load("unraid/container/$name", every = 5000) { api ->
        api.containers().firstOrNull { it.str("name") == name } ?: throw java.io.IOException("There is no container $name any more")
    }
    val stats = stats()
    val now = loaded.value
    Screen(
        name, loaded,
        actions = { IconButton(Icons.More, "All actions") { now?.let { shell.menu(name, shell.containerActs(it)) } } },
        bottom = { row -> ToolBar(shell.containerActs(row).take(3).map { Tool(it.icon, it.label, onClick = it.run) } + Tool(Icons.Doc, "Log") { shell.containerLog(row) }) },
    ) { row ->
        val status = row.str("status")
        val measured = stats[row.bare()]?.takeIf { status == "running" }
        item {
            Card(Modifier.padding(horizontal = Sizes.edge)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    IconTile(Icons.Cube, tint = tone(status).ink)
                    Column(Modifier.weight(1f)) {
                        Text(status.replaceFirstChar { it.uppercase() }, style = Type.row)
                        Muted(words("Container", row.opt("said")))
                    }
                }
                if (row.bool("isUpdateAvailable")) Notice("There is a newer image.", Icons.Download)
                if (measured != null) {
                    Meter("Memory", measured.str("memUsage").replace(" / ", " of "), ((measured.num("memPercent") ?: 0.0) / 100).toFloat())
                    Fact("Processor", "${measured.cpu()} of one core")
                    Fact("Network, in and out", measured.str("netIO"))
                    Fact("Disks, read and written", measured.str("blockIO"))
                }
            }
        }
        item {
            Card(Modifier.padding(horizontal = Sizes.edge), title = "Container", spacing = 4.dp) {
                // only what a browser opens: the address is whatever somebody wrote into a template
                row.opt("webUiUrl")?.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let { url ->
                    NavRow("Web interface", url, Icons.Share) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { shell.say("No app can open the link") } }
                }
                NavRow("Log", "What it said last", Icons.Doc) { shell.containerLog(row) }
                Fact("Image", row.str("image"))
                val ports = row.children("ports").map { p -> (p.opt("publicPort")?.let { "$it → " } ?: "") + "${p.str("privatePort")} ${p.str("type")}" }.distinct()
                if (ports.isNotEmpty()) Fact("Ports", ports.joinToString("\n"))
                row.child("hostConfig").opt("networkMode")?.let { Fact("Network", it) }
                Fact("Starts with the array", if (row.bool("autoStart")) "Yes" else "No")
                Fact("Made", moment(row.long("created")))
            }
        }
    }
}

private fun Shell.containerLog(row: JsonObject) = go("containerlog/${row.str("name")}") {
    LogPage("Log of ${row.str("name")}", "unraid/log/${row.str("id")}") { api ->
        api.ask("query (\$id: PrefixedID!) { docker { id logs(id: \$id, tail: 500) { lines { timestamp message } } } }", "id" to row.str("id"))
            .child("docker").child("logs").children("lines").map { "${clock(it.moment("timestamp"))} ${it.str("message")}" }
    }
}

// What Unraid has to say

@Composable
fun Notices() {
    val shell = shell
    var show by rememberSaveable { mutableStateOf(0) }
    val archive = show == 1
    val loaded = load("unraid/notices/$show", every = 15000) { it.notices(archive) }
    fun tell(doing: String, mutation: String, vararg values: Pair<String, Any?>) = shell.act(doing) { it.ask(mutation, *values); null }
    Screen(
        "Notices", loaded, main = true,
        actions = {
            if (!loaded.value.isNullOrEmpty()) IconButton(Icons.More, "More") {
                shell.menu("Notices", listOf(
                    if (!archive) Act("Archive all", Icons.Check) { tell("Archiving all notices", "mutation { archiveAll { unread { total } } }") }
                    else Act("Delete all that are archived", Icons.Trash, danger = true) {
                        shell.confirm("Delete all archived notices?", "This cannot be undone.", "Delete") { tell("Deleting the archive", "mutation { deleteArchivedNotifications { archive { total } } }") }
                    },
                ))
            }
        },
        head = { Segments(listOf("New", "Archive"), show, Modifier.padding(horizontal = Sizes.edge, vertical = 8.dp)) { show = it } },
    ) { notes ->
        if (notes.isEmpty()) item { Empty(Icons.Bell, "No notices", if (archive) "Nothing was archived yet." else "What Unraid has to say shows up here.") }
        items(notes.map { note ->
            val id = "id" to note.str("id")
            val title = note.opt("subject") ?: note.str("title")
            val bad = note.str("importance") == "ALERT"
            val warns = note.str("importance") == "WARNING"
            Item(
                title, words(note.str("title").takeIf { it != title }, note.moment("timestamp").takeIf { it > 0 }?.let(::moment), note.opt("description")),
                if (bad || warns) Icons.Alert else Icons.Info, if (bad) Tone.BAD else if (warns) Tone.WARN else Tone.PLAIN,
                menu = listOf(
                    if (archive) Act("Mark as new", Icons.Bell) { tell("Bringing it back", "mutation (\$id: PrefixedID!) { unreadNotification(id: \$id) { id } }", id) }
                    else Act("Archive", Icons.Check) { tell("Archiving", "mutation (\$id: PrefixedID!) { archiveNotification(id: \$id) { id } }", id) },
                    Act("Delete", Icons.Trash, danger = true) {
                        shell.confirm("Delete this notice?", title, "Delete") {
                            tell(
                                "Deleting the notice", "mutation (\$id: PrefixedID!, \$type: NotificationType!) { deleteNotification(id: \$id, type: \$type) { unread { total } } }",
                                id, "type" to if (archive) "ARCHIVE" else "UNREAD",
                            )
                        }
                    },
                ),
            )
        })
    }
}

// The overview, and what it leads to

private class UnraidNow(val array: JsonObject?, val containers: List<JsonObject>?, val machines: List<JsonObject>?, val metrics: JsonObject?, val warnings: List<JsonObject>?)

@Composable
fun UnraidOverview() {
    val shell = shell
    // what it is made of does not change while somebody looks
    val machine = load("unraid/machine") { api -> listOfNotNull(may { api.machine() }) }
    val loaded = load("unraid", every = 8000) { api ->
        // the first is asked without mercy if nothing else answers: then there is an error to show
        val now = UnraidNow(may { api.array() }, may { api.containers() }, may { api.machines() }, may { api.metrics() }, may { api.warnings() })
        if (now.array == null && now.containers == null && now.machines == null && now.metrics == null) api.array()
        now
    }
    val info = machine.value?.firstOrNull()
    Screen(shell.server?.name.orEmpty(), loaded, main = true) { now ->
        val state = now.array?.str("state")
        val bad = now.array?.let { a -> disksOf(a).mapNotNull { d -> (diskTrouble(d) ?: if (d.long("numErrors") > 0) "has read errors" else null)?.let { "${d.str("name")} $it" } } }.orEmpty()
        if (state != null && state != "STARTED") item { Box(Modifier.padding(horizontal = Sizes.edge)) { Notice(arrayTrouble(state), danger = state != "STOPPED") { shell.nav.choose(Tab.ARRAY) } } }
        if (bad.isNotEmpty()) item { Box(Modifier.padding(horizontal = Sizes.edge)) { Notice(bad.joinToString("\n"), danger = true) { shell.nav.choose(Tab.ARRAY) } } }
        if (now.containers != null || now.machines != null) item {
            Row(Modifier.padding(horizontal = Sizes.edge), Arrangement.spacedBy(10.dp)) {
                now.containers?.let { all -> Figure("${all.count { it.str("status") == "running" }}", "of ${plural(all.size, "container")} running", Modifier.weight(1f), strong = true) { shell.nav.choose(Tab.DOCKER) } }
                now.machines?.let { all -> Figure("${all.count { it.str("status") == "running" }}", "of ${plural(all.size, "VM")} running", Modifier.weight(1f)) { shell.nav.choose(Tab.MACHINES) } }
            }
        }
        item {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = Sizes.edge), Arrangement.SpaceEvenly, Arrangement.spacedBy(8.dp), maxItemsInEachRow = 3) {
                Shortcut(Icons.Folder, "Shares") { shell.shares() }
                Shortcut(Icons.Disk, "Drives") { shell.drives() }
                Shortcut(Icons.Pulse, "Temperatures") { shell.temperatures() }
                Shortcut(Icons.Network, "Network") { shell.interfaces() }
                Shortcut(Icons.Power, "UPS") { shell.ups() }
                Shortcut(Icons.Doc, "Logs") { shell.logs() }
            }
        }
        if (now.metrics != null || now.array != null) item {
            Card(Modifier.padding(horizontal = Sizes.edge), title = "Load") {
                now.metrics?.let { m ->
                    val cpu = (m.child("cpu").num("percentTotal") ?: 0.0) / 100
                    val memory = m.child("memory")
                    val used = memory.long("total") - memory.long("available")
                    Meter("Processor", words(percent(cpu), info?.child("cpu")?.long("threads")?.takeIf { it > 0 }?.let { plural(it.toInt(), "thread") }), cpu.toFloat())
                    Meter("Memory", usage(used, memory.long("total")), share(used, memory.long("total")))
                }
                now.array?.let { a ->
                    val space = a.child("capacity").child("kilobytes")
                    if (space.long("total") > 0) Meter("Array", usage(space.kilobytes("used"), space.kilobytes("total")), share(space.long("used"), space.long("total")))
                    a.children("caches").filter { it.long("fsSize") > 0 }.forEach { Meter("Pool ${it.str("name")}", usage(it.kilobytes("fsUsed"), it.kilobytes("fsSize")), share(it.long("fsUsed"), it.long("fsSize"))) }
                    val parity = a.child("parityCheckStatus")
                    if (parity.str("status") == "RUNNING") Meter("Parity check", "${parity.long("progress")} %", parity.long("progress") / 100f)
                }
            }
        }
        val warnings = now.warnings.orEmpty()
        if (warnings.isNotEmpty()) {
            item { Section("Warnings") }
            items(warnings.take(5).map { Item(it.opt("subject") ?: it.str("title"), words(it.moment("timestamp").takeIf { t -> t > 0 }?.let(::moment), it.opt("description")), Icons.Alert, if (it.str("importance") == "ALERT") Tone.BAD else Tone.WARN, open = { shell.nav.choose(Tab.NOTICES) }) })
        }
        if (now.metrics != null) item { History(unraidSource, unraidGraphs, "Live") }
        if (info != null) item {
            Card(Modifier.padding(horizontal = Sizes.edge), title = "Server", spacing = 4.dp) {
                val os = info.child("os")
                val core = info.child("versions").child("core")
                Fact("Unraid", words(core.opt("unraid"), core.opt("api")?.let { "API $it" }, os.opt("kernel")?.let { "kernel $it" }))
                os.opt("hostname")?.let { Fact("Name", it) }
                info.child("cpu").opt("brand")?.let { Fact("Processor", it) }
                os.moment("uptime").takeIf { it > 0 }?.let { Fact("Up", span((System.currentTimeMillis() / 1000 - it).coerceAtLeast(0))) }
            }
        }
    }
}

private fun Shell.shares() = list("Shares", "unraid/shares", "There is no share, or the array is stopped.", every = 30000) { api ->
    api.ask("{ shares { id name comment free used size cache luksStatus } }").children("shares").sortedBy { it.str("name").lowercase() }.map { share ->
        // the size of a share is often not given: it is what its disks have
        val used = share.kilobytes("used")
        val free = share.kilobytes("free")
        Item(
            share.str("name"), words(if (used > 0) "${size(used)} used" else null, "${size(free)} free", share.opt("comment"), if (share.bool("cache")) "over the cache" else null),
            Icons.Folder, share = if (used + free > 0) share(used, used + free) else null,
        )
    }
}

/** The drives as they are built in, asked themselves. Not again and again: it may wake those that sleep. */
private fun Shell.drives() = list("Drives", "unraid/drives", "The server names no drive.") { api ->
    api.ask("{ disks { id name device vendor size interfaceType smartStatus temperature serialNum firmwareRevision isSpinning } }").children("disks").sortedBy { it.str("device") }.map { drive ->
        val fine = drive.str("smartStatus") == "OK"
        Item(
            drive.str("name").ifEmpty { drive.str("device") },
            words(
                drive.str("device"), size(drive.long("size")), drive.str("interfaceType").takeIf { it != "UNKNOWN" }, drive.num("temperature")?.takeIf { it > 0 }?.let { "${it.roundToInt()} °C" },
                if (fine) "SMART is fine" else "SMART is not known", if (!drive.bool("isSpinning", true)) "asleep" else null, drive.opt("serialNum"),
            ),
            Icons.Disk, if (fine) Tone.OK else Tone.OFF,
        )
    }
}

private fun Shell.temperatures() = list("Temperatures", "unraid/temperatures", "The server measures none, or its temperature sensors are turned off.") { api ->
    try {
        api.ask("{ metrics { id temperature { id sensors { id name type location current { value unit status } } } } }")
    } catch (e: ApiError) {
        if (e.status == UNKNOWN) throw java.io.IOException("This version of Unraid does not tell its temperatures") else throw e
    }.child("metrics").child("temperature").children("sensors").sortedWith(compareBy({ it.str("type") }, { it.str("name") })).map { sensor ->
        val now = sensor.child("current")
        val unit = when (now.str("unit")) {
            "FAHRENHEIT" -> "°F"
            "KELVIN" -> "K"
            "RANKINE" -> "°R"
            else -> "°C"
        }
        Item(
            sensor.str("name"), words("${(now.num("value") ?: 0.0).roundToInt()} $unit", sensor.opt("location")), Icons.Pulse,
            when (now.str("status")) {
                "CRITICAL" -> Tone.BAD
                "WARNING" -> Tone.WARN
                "NORMAL" -> Tone.OK
                else -> Tone.OFF
            },
            group = spoken(sensor.str("type")).replaceFirstChar { it.uppercase() }.replace("Cpu", "CPU").replace("Gpu", "GPU").replace("Nvme", "NVMe").replace("Vrm", "VRM"),
        )
    }
}

private fun Shell.interfaces() = list("Network", "unraid/network", "This version of Unraid does not tell of its network.", every = 10000) { api ->
    // what they carry and what they are is asked in two places, and older versions have neither
    val carried = api.ask("{ metrics { id network? { name operstate bytesReceived bytesSent receiveErrors transmitErrors } } }").child("metrics").children("network").associateBy { it.str("name") }
    val known = api.ask("{ info { id networkInterfaces? { name macAddress speed ipAddress ipv6Address virtual operstate } } }").child("info").children("networkInterfaces").associateBy { it.str("name") }
    (known.keys + carried.keys).filter { it != "lo" }.sorted().map { name ->
        val card = known[name]
        val sum = carried[name]
        val up = (sum?.opt("operstate") ?: card?.opt("operstate")).orEmpty()
        val errors = (sum?.long("receiveErrors") ?: 0) + (sum?.long("transmitErrors") ?: 0)
        Item(
            name,
            words(
                card?.opt("ipAddress"), card?.opt("ipv6Address"), up.takeIf { it != "unknown" }, card?.long("speed")?.takeIf { it > 0 }?.let { "$it Mbit/s" }, card?.opt("macAddress"),
                sum?.let { "${size(it.long("bytesReceived"))} in, ${size(it.long("bytesSent"))} out" }, if (errors > 0) plural(errors.toInt(), "error") else null,
            ),
            Icons.Network, if (up == "down") Tone.OFF else Tone.OK, group = if (card?.bool("virtual") == true || name.startsWith("veth")) "Virtual" else "Cards",
        )
    }.sortedBy { it.group }
}

private fun Shell.ups() = list("UPS", "unraid/ups", "No uninterruptible power supply is set up.", every = 10000) { api ->
    val devices = try {
        api.ask("{ upsDevices { id name model status battery { chargeLevel estimatedRuntime health } power { loadPercentage currentPower? inputVoltage outputVoltage } } }").children("upsDevices")
    } catch (e: ApiError) {
        // without one its service does not run, and that is an error to the API
        if (e.status == FAILED) emptyList() else throw e
    }
    devices.map { ups ->
        val battery = ups.child("battery")
        val power = ups.child("power")
        val online = ups.str("status").uppercase().contains("ONLINE")
        Item(
            ups.str("name").ifEmpty { ups.str("model") },
            words(
                ups.opt("model"), ups.opt("status"), "battery ${battery.long("chargeLevel")} %", "lasts ${span(battery.long("estimatedRuntime"))}", "load ${power.long("loadPercentage")} %",
                power.num("currentPower")?.let { "${it.roundToInt()} W" }, "${(power.num("inputVoltage") ?: 0.0).roundToInt()} V",
            ),
            Icons.Power, if (online) Tone.OK else Tone.WARN, share = null,
        )
    }
}

private fun Shell.logs() = list("Logs", "unraid/logs", "The server has no logs.") { api ->
    api.ask("{ logFiles { name path size modifiedAt } }").children("logFiles").sortedWith(compareBy({ it.str("name") != "syslog" }, { it.str("name").lowercase() })).map { file ->
        Item(
            file.str("name"), words(size(file.long("size")), moment(file.moment("modifiedAt"))), Icons.Doc,
            open = {
                go("log/${file.str("path")}") {
                    LogPage(file.str("name"), "unraid/file/${file.str("path")}") { a ->
                        a.ask("query (\$path: String!) { logFile(path: \$path, lines: 1000) { content } }", "path" to file.str("path")).child("logFile").str("content").trimEnd().lines()
                    }
                }
            },
        )
    }
}
