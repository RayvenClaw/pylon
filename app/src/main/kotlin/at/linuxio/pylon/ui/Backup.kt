package at.linuxio.pylon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.ConsoleTarget
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.child
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.num
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.part
import at.linuxio.pylon.api.str
import kotlinx.serialization.json.JsonObject

// Proxmox Backup Server.

private const val NODE = "nodes/localhost"

private class Store(val name: String, val comment: String, val used: Long, val total: Long, val full: Long, val error: String?)

private fun stores(api: Api): List<Store> {
    val comments = api.get("admin/datastore").list.associate { it.str("store") to it.str("comment") }
    val usage = runCatching { api.get("status/datastore-usage").list.associateBy { it.str("store") } }.getOrDefault(emptyMap())
    return comments.keys.sorted().map {
        val u = usage[it]
        Store(it, comments[it].orEmpty(), u?.long("used") ?: 0, u?.long("total") ?: 0, u?.long("estimated-full-date") ?: 0, u?.opt("error"))
    }
}

private class BackupNow(val status: JsonObject?, val stores: List<Store>, val tasks: List<JsonObject>)

private fun Shell.storeItem(store: Store) = Item(
    store.name,
    words(if (store.total > 0) usage(store.used, store.total) else store.error, store.full.takeIf { it > System.currentTimeMillis() / 1000 }?.let { "full around ${moment(it)}" }, store.comment),
    Icons.Disk, if (store.error != null) Tone.BAD else Tone.PLAIN, share = if (store.total > 0) share(store.used, store.total) else null,
    open = { datastore(store.name) },
)

@Composable
fun BackupOverview() {
    val shell = shell
    val loaded = load("pbs", every = 10000) { api ->
        val since = System.currentTimeMillis() / 1000 - 24 * 3600
        BackupNow(
            runCatching { api.get("$NODE/status").obj }.getOrNull(), stores(api),
            runCatching { api.get("$NODE/tasks", "since" to since, "limit" to 500).list }.getOrDefault(emptyList()),
        )
    }
    Screen(shell.server?.name.orEmpty(), loaded, main = true) { now ->
        val failed = now.tasks.filter { it.failed }
        item {
            Row(Modifier.padding(horizontal = Sizes.edge), Arrangement.spacedBy(10.dp)) {
                Figure("${now.stores.size}", if (now.stores.size == 1) "datastore" else "datastores", Modifier.weight(1f), strong = failed.isEmpty()) { shell.nav.choose(Tab.STORES) }
                Figure("${failed.size}", "failed in the last day", Modifier.weight(1f), strong = failed.isNotEmpty(), bad = failed.isNotEmpty()) { shell.nav.choose(Tab.TASKS) }
            }
        }
        item {
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = Sizes.edge), Arrangement.SpaceEvenly, Arrangement.spacedBy(8.dp), maxItemsInEachRow = 3) {
                Shortcut(Icons.Terminal, "Shell") { shell.terminal(ConsoleTarget(NODE), "Shell") }
                Shortcut(Icons.Download, "Updates") { shell.updates("localhost") }
                Shortcut(Icons.Gear, "Services") { shell.services("localhost") }
                Shortcut(Icons.Disk, "Disks") { shell.disks("localhost") }
                Shortcut(Icons.Doc, "System log") { shell.journal("localhost") }
                Shortcut(Icons.Server, "Remotes") { shell.remotes() }
            }
        }
        now.status?.let { s ->
            item {
                Card(Modifier.padding(horizontal = Sizes.edge), title = "Server") {
                    val cpu = s.num("cpu") ?: 0.0
                    val memory = s.child("memory")
                    val root = s.child("root")
                    Meter("Processor", percent(cpu), cpu.toFloat())
                    Meter("Memory", usage(memory.long("used"), memory.long("total")), share(memory.long("used"), memory.long("total")))
                    Meter("Root file system", usage(root.long("used"), root.long("total")), share(root.long("used"), root.long("total")))
                    Fact("Up", span(s.long("uptime")))
                }
            }
        }
        item { Section("Datastores") }
        items(now.stores.map { shell.storeItem(it) })
        if (failed.isNotEmpty()) {
            item { Section("Failed in the last day") }
            items(failed.take(8).map { shell.taskItem(it) })
        }
        item { History(backupSource, backupGraphs) }
    }
}

@Composable
fun Datastores() {
    val shell = shell
    val loaded = load("stores", every = 15000, get = ::stores)
    Screen("Datastores", loaded, main = true) { stores ->
        if (stores.isEmpty()) item { Empty(Icons.Disk, "No datastore", "Datastores are set up in the web interface.") }
        items(stores.map { shell.storeItem(it) })
    }
}

/** A datastore, or a namespace in it: what lies below and what can be done with all of it. */
private fun Shell.datastore(store: String, ns: String = ""): Unit = list(
    if (ns.isEmpty()) store else "$store/$ns", "store/$store/$ns", "No backups here yet.",
    bulk = listOfNotNull(
        Act("History", Icons.Pulse, "Space and transfer over time") { spaceHistory(store, datastoreSource(store), datastoreGraphs) { api -> stores(api).firstOrNull { it.name == store }?.full?.takeIf { it > System.currentTimeMillis() / 1000 } } },
        Act("Run garbage collection", Icons.Trash, "Frees the space of what was removed") { act("Garbage collection on $store") { it.post("admin/datastore/$store/gc") } },
        Act("Verify all", Icons.Check) { act("Verifying $store") { it.post("admin/datastore/$store/verify", "ns" to ns.ifEmpty { null }) } },
        Act("Prune", Icons.Clock, "Remove old snapshots of every group") { prune(store, ns, null) },
        Act("Garbage collection state", Icons.Info) {
            list("Garbage collection", "gc/$store", "It has not run yet.") { api ->
                gcState(api.get("admin/datastore/$store/gc").obj)
            }
        },
    ),
    every = 15000,
) { api ->
    val spaces = runCatching { api.get("admin/datastore/$store/namespace", "parent" to ns.ifEmpty { null }, "max-depth" to 1).list }.getOrDefault(emptyList())
        .map { it.str("ns") }.filter { it.isNotEmpty() && it != ns }.sorted().map { space ->
            Item(space.substringAfterLast('/'), "Namespace", Icons.Folder, group = "Namespaces", open = { datastore(store, space) })
        }
    spaces + api.get("admin/datastore/$store/groups", "ns" to ns.ifEmpty { null }).list
        .sortedWith(compareBy({ it.str("backup-type") }, { it.str("backup-id").padStart(12, '0') })).map { group ->
            val type = group.str("backup-type")
            val id = group.str("backup-id")
            val which = arrayOf("ns" to ns.ifEmpty { null }, "backup-type" to type, "backup-id" to id)
            Item(
                "$type/$id", words(group.opt("comment"), plural(group.long("backup-count").toInt(), "snapshot"), "last ${moment(group.long("last-backup"))}", group.opt("owner")),
                if (type == "vm") Icons.Monitor else if (type == "ct") Icons.Cube else Icons.Server,
                group = "Backup groups",
                menu = listOf(
                    Act("Snapshots", Icons.List) { snapshotsOf(store, ns, type, id) },
                    Act("Verify", Icons.Check) { act("Verifying $type/$id") { it.post("admin/datastore/$store/verify", *which) } },
                    Act("Prune", Icons.Clock) { prune(store, ns, type to id) },
                    Act("Delete the group", Icons.Trash, danger = true) {
                        confirm("Delete all of $type/$id?", "Every snapshot of this group is removed. This cannot be undone.", "Delete", must = id) {
                            act("Deleting $type/$id") { it.delete("admin/datastore/$store/groups", *which); null }
                        }
                    },
                ),
                open = { snapshotsOf(store, ns, type, id) },
            )
        }
}

private fun Shell.snapshotsOf(store: String, ns: String, type: String, id: String) = list(
    "$type/$id", "snapshots/$store/$ns/$type/$id", "This group has no snapshot.",
) { api ->
    val which = arrayOf("ns" to ns.ifEmpty { null }, "backup-type" to type, "backup-id" to id)
    api.get("admin/datastore/$store/snapshots", *which).list.sortedByDescending { it.long("backup-time") }.map { snap ->
        val time = snap.long("backup-time")
        val own = arrayOf(*which, "backup-time" to time)
        val protected = snap.bool("protected")
        val verified = snap.child("verification").opt("state")
        Item(
            moment(time), words(snap.opt("size")?.let { size(snap.long("size")) }, verified?.let { "verify $it" } ?: "not verified", snap.opt("comment")?.trim()),
            Icons.Backup, if (verified == "failed") Tone.BAD else if (verified == "ok") Tone.OK else Tone.PLAIN, tag = if (protected) "protected" else null,
            menu = listOf(
                Act("Verify", Icons.Check) { act("Verifying") { it.post("admin/datastore/$store/verify", *own) } },
                Act(if (protected) "Remove protection" else "Protect", Icons.Shield) {
                    act("Changing the protection") { it.put("admin/datastore/$store/protected", *own, "protected" to !protected); null }
                },
                Act("Edit the comment", Icons.Edit) {
                    question = Question("Comment", field = "Comment", start = snap.str("comment")) { text -> act("Saving the comment") { it.put("admin/datastore/$store/notes", *own, "notes" to text); null } }
                },
                Act("Delete", Icons.Trash, danger = true) {
                    confirm("Delete this snapshot?", "$type/$id of ${moment(time)}. This cannot be undone.", "Delete") { act("Deleting the snapshot") { it.delete("admin/datastore/$store/snapshots", *own); null } }
                },
            ),
        )
    }
}

private val keeps = listOf("keep-last" to "Last", "keep-hourly" to "Hourly", "keep-daily" to "Daily", "keep-weekly" to "Weekly", "keep-monthly" to "Monthly", "keep-yearly" to "Yearly")

private fun Shell.prune(store: String, ns: String, group: Pair<String, String>?) = form(
    "Prune ${group?.let { "${it.first}/${it.second}" } ?: store}", "Prune", danger = true,
    note = "Snapshots that no rule keeps are removed. Protected ones always stay. A dry run only shows what would happen, in the task's log.",
    confirm = "Remove every snapshot that the rules do not keep?",
    ask = { _ -> keeps.map { (key, label) -> number(key, "Keep ${label.lowercase()}") } + switch("dry-run", "Dry run", true) },
) { api, v ->
    val rules = keeps.map { it.first to v.opt(it.first) }
    if (rules.all { it.second == null }) throw java.io.IOException("Say at least what to keep: with no rule, everything would stay")
    val all = (rules + ("ns" to ns.ifEmpty { null }) + ("dry-run" to v.on("dry-run"))).toTypedArray()
    if (group == null) api.post("admin/datastore/$store/prune-datastore", *all)
    else api.post("admin/datastore/$store/prune", *all, "backup-type" to group.first, "backup-id" to group.second)
}

private val kinds = listOf("prune", "verify", "sync")

/** Everything that the server does by itself. */
@Composable
fun Jobs() {
    val shell = shell
    val loaded = load("jobs", every = 10000) { api -> kinds.flatMap { kind -> api.get("admin/$kind").list.map { shell.jobItem(kind, it) } } }
    Screen("Jobs", loaded, main = true) { jobs ->
        if (jobs.isEmpty()) item { Empty(Icons.Clock, "No jobs", "Nothing is pruned, verified or copied by itself. Add a job with the button below.") }
        items(jobs)
    }
}

private fun Shell.jobItem(kind: String, job: JsonObject): Item {
    val id = job.str("id")
    val state = job.opt("last-run-state")
    return Item(
        job.opt("comment") ?: id,
        words(job.opt("store"), job.opt("remote")?.let { "from $it/${job.str("remote-store")}" }, job.opt("schedule"), state?.let { "last: $it" }, job.opt("next-run")?.let { "next ${moment(job.long("next-run"))}" }),
        if (kind == "prune") Icons.Clock else if (kind == "verify") Icons.Check else Icons.Copy,
        if (state == null) Tone.PLAIN else if (state == "OK") Tone.OK else Tone.BAD, tag = if (job.bool("disable")) "off" else null,
        group = "${kind.replaceFirstChar { it.uppercase() }} jobs",
        menu = listOf(
            Act("Run now", Icons.Play) { act("Running $id") { it.post("admin/$kind/$id/run") } },
            Act("Change", Icons.Edit) { editJob(kind, job) },
            Act("Delete", Icons.Trash, danger = true) { confirm("Delete the job $id?", "", "Delete") { act("Deleting $id") { it.delete("config/$kind/$id"); null } } },
        ),
    )
}

fun Shell.editJob(kind: String, old: JsonObject?) = form(
    if (old == null) "New $kind job" else "Change the job", "Save",
    ask = { api ->
        listOfNotNull(
            In("store", "Datastore", Kind.CHOICE, old?.str("store").orEmpty(), required = true, choices = stores(api).map { Choice(it.name) }),
            In("schedule", "Schedule", value = old?.str("schedule") ?: "daily", required = true, hint = "e.g. daily, hourly, sat 03:00"),
            In("comment", "Comment", value = old?.str("comment").orEmpty()),
        ) + when (kind) {
            "prune" -> keeps.map { (key, label) -> number(key, "Keep ${label.lowercase()}", old?.str(key).orEmpty()) }
            "verify" -> listOf(switch("ignore-verified", "Skip what was verified", old?.bool("ignore-verified", true) ?: true), number("outdated-after", "Verify again after days", old?.str("outdated-after") ?: "30"))
            else -> listOf(
                In("remote", "Remote", Kind.CHOICE, old?.str("remote").orEmpty(), required = true, hint = "Another Backup Server, see Remotes on the overview", choices = api.get("config/remote").list.map { Choice(it.str("name")) }),
                In("remote-store", "Its datastore", value = old?.str("remote-store").orEmpty(), required = true),
                switch("remove-vanished", "Remove what is gone there", old?.bool("remove-vanished") ?: false),
            )
        }
    },
) { api, v ->
    val values = v.keys.map { it to (v.opt(it)) }.toTypedArray()
    if (old == null) api.post("config/$kind", "id" to "${kind.take(1)}-${System.currentTimeMillis().toString(36)}", *values)
    else {
        val gone = v.keys.filter { v.opt(it) == null && old.opt(it) != null }
        api.put("config/$kind/${part(old.str("id"))}", *values, "delete" to gone.joinToString(",").ifEmpty { null })
    }
    null
}

/** The state of the last garbage collection in words: sizes as sizes, and nothing that is empty. */
private fun gcState(state: JsonObject): List<Item> = state.entries
    .filter { it.value.toString() != "null" && it.key != "store" }
    .map { (key, value) ->
        val text = value.toString().trim('"')
        Item(
            key.replace('-', ' ').replaceFirstChar { it.uppercase() },
            if (key.endsWith("-bytes")) text.toLongOrNull()?.let(::size) ?: text else text,
            Icons.Info,
        )
    }

/** Other Backup Servers that sync jobs get from. */
fun Shell.remotes() = list(
    "Remotes", "remotes", "No other Backup Server is known. Sync jobs copy from one.",
    add = listOf(Act("Add a remote", Icons.Plus) { editRemote(null) }),
) { api ->
    api.get("config/remote").list.sortedBy { it.str("name") }.map { remote ->
        val name = remote.str("name")
        Item(
            name, words(remote.str("host") + remote.opt("port")?.let { ":$it" }.orEmpty(), remote.opt("auth-id"), remote.opt("comment")), Icons.Server,
            menu = listOf(
                Act("Datastores there", Icons.Disk, "Shows also whether it answers") {
                    list("Datastores of $name", "remote/$name", "It has no datastore that this user may see.") { a ->
                        a.get("config/remote/${part(name)}/scan").list.map { Item(it.str("store"), it.str("comment"), Icons.Disk) }
                    }
                },
                Act("Change", Icons.Edit) { editRemote(remote) },
                Act("Delete", Icons.Trash, danger = true) { confirm("Delete the remote $name?", "Sync jobs that use it have to go first.", "Delete") { act("Deleting $name") { it.delete("config/remote/${part(name)}"); null } } },
            ),
        )
    }
}

private fun Shell.editRemote(old: JsonObject?) = form(
    old?.let { "Remote ${it.str("name")}" } ?: "Add a remote", "Save",
    ask = { _ ->
        listOfNotNull(
            In("name", "Name", required = true).takeIf { old == null },
            In("host", "Address", value = old?.str("host").orEmpty(), required = true),
            number("port", "Port", old?.str("port").orEmpty(), "8007 if empty"),
            In("auth-id", "User or token", value = old?.str("auth-id").orEmpty(), required = true, hint = "e.g. sync@pbs or sync@pbs!token"),
            In("password", "Password or secret", Kind.SECRET, required = old == null, hint = if (old == null) null else "Empty keeps the one that is stored"),
            In("fingerprint", "Fingerprint", value = old?.str("fingerprint").orEmpty(), hint = "SHA-256, if it signs its own certificate"),
            In("comment", "Comment", value = old?.str("comment").orEmpty()),
        )
    },
) { api, v ->
    val values = arrayOf(
        "host" to v["host"]!!.trim(), "port" to v.opt("port"), "auth-id" to v["auth-id"]!!.trim(), "fingerprint" to v.opt("fingerprint")?.trim(), "comment" to v.opt("comment"),
        "password" to v.opt("password"),
    )
    if (old == null) api.post("config/remote", "name" to v["name"]!!.trim(), *values)
    else {
        val gone = listOf("port", "fingerprint", "comment").filter { v.opt(it) == null && old.opt(it) != null }
        api.put("config/remote/${part(old.str("name"))}", *values, "delete" to gone.joinToString(",").ifEmpty { null })
    }
    null
}
