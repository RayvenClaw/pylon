package at.linuxio.pylon.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.part
import at.linuxio.pylon.api.str
import kotlinx.serialization.json.JsonObject

private val kinds = mapOf(
    "qmstart" to "Start VM", "qmstop" to "Stop VM", "qmshutdown" to "Shut down VM", "qmreboot" to "Reboot VM", "qmreset" to "Reset VM",
    "qmsuspend" to "Pause VM", "qmpause" to "Pause VM", "qmresume" to "Resume VM", "qmcreate" to "Create VM", "qmdestroy" to "Delete VM",
    "qmclone" to "Clone VM", "qmigrate" to "Migrate VM", "qmsnapshot" to "Snapshot", "qmdelsnapshot" to "Delete snapshot",
    "qmrollback" to "Roll back", "qmtemplate" to "Make template", "qmrestore" to "Restore VM", "qmmove" to "Move disk", "qmconfig" to "Configure VM",
    "vzstart" to "Start container", "vzstop" to "Stop container", "vzshutdown" to "Shut down container", "vzreboot" to "Reboot container",
    "vzcreate" to "Create container", "vzdestroy" to "Delete container", "vzclone" to "Clone container", "vzmigrate" to "Migrate container",
    "vzsnapshot" to "Snapshot", "vzdelsnapshot" to "Delete snapshot", "vzrollback" to "Roll back", "vzrestore" to "Restore container",
    "vzdump" to "Backup", "vncproxy" to "Console", "vncshell" to "Shell", "termproxy" to "Terminal", "aptupdate" to "Update package list",
    "startall" to "Start all", "stopall" to "Stop all", "migrateall" to "Migrate all", "srvstart" to "Start service", "srvstop" to "Stop service",
    "srvrestart" to "Restart service", "srvreload" to "Reload service", "imgcopy" to "Copy image", "imgdel" to "Delete volume",
    "download" to "Download", "imgupload" to "Upload", "auth-realm-sync" to "Sync realm", "garbage_collection" to "Garbage collection",
    "verify" to "Verify", "verify_snapshot" to "Verify", "verify_group" to "Verify", "verificationjob" to "Verify job", "prune" to "Prune", "prunejob" to "Prune job", "syncjob" to "Sync job",
    "backup" to "Backup received", "reader" to "Restore read", "hamigrate" to "HA migrate", "hastart" to "HA start", "hastop" to "HA stop",
    "clusterjoin" to "Join the cluster", "clustercreate" to "Create the cluster",
)

val JsonObject.what: String
    get() {
        val type = opt("type") ?: str("worker_type")
        val id = opt("id") ?: str("worker_id")
        return words(kinds[type] ?: type, id)
    }

fun Shell.taskItem(task: JsonObject, node: String? = null): Item {
    val start = task.long("starttime")
    val end = task.long("endtime")
    val status = task.str("status")
    val tone = when {
        end == 0L -> Tone.PLAIN
        status == "OK" -> Tone.OK
        status.startsWith("WARNINGS") -> Tone.WARN
        status.isEmpty() -> Tone.OFF
        else -> Tone.BAD
    }
    val at = node ?: task.opt("node") ?: "localhost"
    val upid = task.str("upid")
    return Item(
        task.what,
        words(task.opt("node")?.takeIf { !backup }, task.opt("user"), moment(start), if (end > 0) span(end - start) else "running", status.takeIf { tone == Tone.BAD }?.take(90)),
        when (tone) {
            Tone.OK -> Icons.Check
            Tone.BAD, Tone.WARN -> Icons.Alert
            else -> Icons.Clock
        },
        tone,
        open = { go("task/$upid") { TaskPage(at, upid) } },
    )
}

@Composable
fun Tasks() {
    val shell = shell
    var show by rememberSaveable { mutableStateOf(0) }
    val backup = shell.backup
    val loaded = load("tasks", every = 6000) { api ->
        if (backup) api.get("nodes/localhost/tasks", "limit" to 200).list
        else api.get("cluster/tasks").list.sortedByDescending { it.long("starttime") }
    }
    Screen(
        "Tasks", loaded, main = true,
        head = { Segments(listOf("All", "Running", "Failed"), show, Modifier.padding(horizontal = Sizes.edge, vertical = 8.dp)) { show = it } },
    ) { tasks ->
        // PBS says "endtime" and "status" with the same names
        val found = tasks.filter { show == 0 || show == 1 && it.opt("endtime") == null || show == 2 && it.failed }
        if (found.isEmpty()) item { Empty(Icons.List, "No tasks", "What the server does shows up here.") }
        items(found.map { shell.taskItem(it) })
    }
}

private const val LINES = 5000

/** Adds to what was [read] of a log what it says since. */
private fun more(api: Api, path: String, read: MutableList<String>): List<String> {
    while (true) {
        val next = api.get("$path/log", "start" to read.size, "limit" to LINES).list.map { it.str("t") }
        // said of a log that is still empty, in the place of its first line
        if (read.isEmpty() && next == listOf("no content")) return emptyList()
        read += next
        if (next.size < LINES) return read.toList()
    }
}

/** What one task says, line by line, while it says it. */
@Composable
fun TaskPage(node: String, upid: String) {
    val shell = shell
    val path = "nodes/${part(node)}/tasks/${part(upid)}"
    val read = remember(upid) { ArrayList<String>() }
    val loaded = load("task/$upid", every = 1500, until = { it.first.str("status") != "running" }) { api ->
        // in this order: what has ended has said everything
        val status = api.get("$path/status").obj
        status to synchronized(read) { more(api, path, read) }
    }
    val value = loaded.value
    val running = value?.first?.str("status") == "running"
    val list = rememberLazyListState()
    // whoever has gone up to read something stays there
    var follows by remember { mutableStateOf(true) }
    LaunchedEffect(list) { snapshotFlow { list.isScrollInProgress }.collect { if (!it) follows = !list.canScrollForward } }
    LaunchedEffect(value?.second?.size) { if (running && follows) list.scrollToItem(value.second.size) }
    Column(Modifier.fillMaxSize()) {
        TopBar(value?.first?.what ?: "Task", { shell.nav.back() })
        BusyLine(running)
        loaded.error?.let { Failure(it) }
        if (value != null) {
            val exit = value.first.str("exitstatus")
            Muted(
                if (running) "Running for ${span(System.currentTimeMillis() / 1000 - value.first.long("starttime"))}" else "Ended: $exit",
                Modifier.padding(horizontal = Sizes.pad, vertical = 8.dp), if (running || exit == "OK") look.muted else look.danger,
            )
            LazyColumn(Modifier.weight(1f).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Sizes.pad), list) {
                items(value.second.size) { Text(value.second[it], style = Type.small.copy(fontFamily = FontFamily.Monospace)) }
            }
            if (running) BottomAction {
                Button("Stop this task", Modifier.weight(1f), Icons.Stop, danger = true) {
                    shell.confirm("Stop this task?", "What it has begun may be left half done.", "Stop") { shell.act("Stopping the task") { it.delete(path); null } }
                }
            }
        }
    }
}

private val upids = Regex("UPID:[^:]+:[^:]+:[^:]+:[^:]+:([^:]*):([^:]*):[^ ]*?:(?= |$)")

/** A line of the cluster log, with the long names of tasks in words. */
fun readable(message: String): String = upids.replace(message) { words(kinds[it.groupValues[1]] ?: it.groupValues[1], it.groupValues[2]) }
