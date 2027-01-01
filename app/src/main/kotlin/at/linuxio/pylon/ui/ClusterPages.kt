package at.linuxio.pylon.ui

import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.ApiError
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.child
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.part
import at.linuxio.pylon.api.str
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

// What belongs to the datacenter as a whole.

fun Shell.firewall(path: String, title: String) = list(
    title, "firewall/$path", "No rules.",
    add = listOf(Act("Add a rule", Icons.Plus) { editRule("$path/rules", null) }),
    bulk = listOfNotNull(
        Act("Firewall settings", Icons.Gear) { firewallOptions(path) },
        Act("Insert a security group", Icons.Folder) { insertGroup(path) },
        // the datacenter itself keeps none
        Act("Log", Icons.Doc, "What was let in or turned away, if its rules are logged") {
            go("log/$path") { LogPage("Firewall log", "log/$path") { api -> api.get("$path/log", "limit" to 500, "since" to System.currentTimeMillis() / 1000 - 3 * 86400).list.map { it.str("t") } } }
        }.takeIf { path != "cluster/firewall" },
        Act("Security groups", Icons.Folder, "Rules to use in many places") { groups() }.takeIf { path == "cluster/firewall" },
        Act("IP sets", Icons.List, "Addresses under one name") { ipSets(path) }.takeIf { !path.startsWith("nodes/") || path.count { it == '/' } > 2 },
        Act("Aliases", Icons.Edit, "Names for addresses") { aliases(path) }.takeIf { !path.startsWith("nodes/") || path.count { it == '/' } > 2 },
    ),
) { api ->
    val on = api.get("$path/options").obj.bool("enable", path.startsWith("nodes/"))
    val state = Item(
        if (on) "The firewall is on here" else "The firewall is off here", "Rules count only while it is on, also for the datacenter as a whole", Icons.Shield,
        if (on) Tone.OK else Tone.OFF, open = { firewallOptions(path) },
    )
    listOf(state) + rules(api, "$path/rules")
}

/** The rules that lie under [all]: of the datacenter, a node, a guest or a security group. */
private fun Shell.rules(api: Api, all: String): List<Item> =
    api.get(all).list.let { rules -> rules.map { rule ->
        val pos = rule.long("pos")
        val at = "$all/${rule.long("pos")}"
        val enabled = rule.bool("enable")
        val group = rule.str("type") == "group"
        Item(
            if (group) "Group ${rule.str("action")}" else words(rule.str("type").uppercase(), rule.str("action"), rule.opt("macro")),
            words(
                rule.opt("proto"), rule.opt("source")?.let { "from $it" }, rule.opt("sport")?.let { "port $it" }, rule.opt("dest")?.let { "to $it" },
                rule.opt("dport")?.let { "port $it" }, rule.opt("iface"), rule.opt("comment")?.trim(),
            ),
            Icons.Shield, if (!enabled) Tone.OFF else if (rule.str("action") == "ACCEPT") Tone.OK else Tone.BAD, tag = if (enabled) null else "off",
            menu = listOfNotNull(
                Act(if (enabled) "Turn off" else "Turn on", Icons.Power) { act("Changing the rule") { it.put(at, "enable" to !enabled); null } },
                Act("Change", Icons.Edit) { editRule(all, rule) }.takeIf { !group },
                // the first that fits decides; it is put before the one that is named
                Act("Move up", Icons.Up) { act("Moving the rule") { it.put(at, "moveto" to pos - 1); null } }.takeIf { pos > 0 },
                Act("Move down", Icons.Down) { act("Moving the rule") { it.put(at, "moveto" to pos + 2); null } }.takeIf { pos < rules.size - 1 },
                Act("Delete", Icons.Trash, danger = true) { confirm("Delete this rule?", "", "Delete") { act("Deleting the rule") { it.delete(at); null } } },
            ),
        )
    } }

private fun Shell.insertGroup(path: String) = form(
    "Insert a security group", "Insert", note = "Its rules then count here too.",
    ask = { api ->
        listOf(
            In("action", "Group", Kind.CHOICE, required = true, choices = api.get("cluster/firewall/groups").list.map { Choice(it.str("group"), words(it.str("group"), it.opt("comment")?.trim())) }),
            In("iface", "Interface", hint = "Empty for all, e.g. net0"),
            switch("enable", "On", true),
        )
    },
) { api, v -> api.post("$path/rules", "type" to "group", "action" to v["action"], "iface" to v.opt("iface"), "enable" to v.on("enable")); null }

private fun Shell.groups() = list(
    "Security groups", "groups", "No group yet. It holds rules that are then inserted where they are needed.",
    add = listOf(
        Act("Add a group", Icons.Plus) {
            form("Add a security group", "Add", ask = { _ -> listOf(In("group", "Name", required = true), In("comment", "Comment")) }) { api, v ->
                api.post("cluster/firewall/groups", "group" to v["group"]!!.trim(), "comment" to v.opt("comment")); null
            }
        },
    ),
) { api ->
    api.get("cluster/firewall/groups").list.map { group ->
        val name = group.str("group")
        val at = "cluster/firewall/groups/${part(name)}"
        fun open() = list("Group $name", "group/$name", "No rules.", add = listOf(Act("Add a rule", Icons.Plus) { editRule(at, null) })) { rules(it, at) }
        Item(
            name, group.str("comment").trim(), Icons.Folder, open = ::open,
            menu = listOf(
                Act("Rules", Icons.List, run = ::open),
                Act("Delete", Icons.Trash, danger = true) { confirm("Delete the group $name?", "It has to be empty.", "Delete") { act("Deleting $name") { it.delete(at); null } } },
            ),
        )
    }
}

private fun Shell.ipSets(path: String) = list(
    "IP sets", "ipsets/$path", "No set yet. In a rule it is named with a plus: +name.",
    add = listOf(
        Act("Add a set", Icons.Plus) {
            form("Add an IP set", "Add", ask = { _ -> listOf(In("name", "Name", required = true), In("comment", "Comment")) }) { api, v ->
                api.post("$path/ipset", "name" to v["name"]!!.trim(), "comment" to v.opt("comment")); null
            }
        },
    ),
) { api ->
    api.get("$path/ipset").list.map { set ->
        val name = set.str("name")
        val at = "$path/ipset/${part(name)}"
        fun open() = addresses(name, at)
        Item(
            name, set.str("comment").trim(), Icons.List, open = ::open,
            menu = listOf(
                Act("Addresses", Icons.List, run = ::open),
                Act("Delete", Icons.Trash, danger = true) { confirm("Delete the set $name?", "With the addresses in it. Rules that use it stop working.", "Delete") { act("Deleting $name") { it.delete(at, "force" to true); null } } },
            ),
        )
    }
}

private fun Shell.addresses(name: String, at: String) = list(
    "Set $name", "ipset/$at", "No address is in it.",
    add = listOf(
        Act("Add an address", Icons.Plus) {
            form(
                "Add to $name", "Add",
                ask = { _ -> listOf(In("cidr", "Address or network", required = true, hint = "e.g. 192.168.1.0/24, or an alias"), switch("nomatch", "Leave it out", false, "An exception from a larger network"), In("comment", "Comment")) },
            ) { api, v -> api.post(at, "cidr" to v["cidr"]!!.trim(), "nomatch" to v.on("nomatch").takeIf { it }, "comment" to v.opt("comment")); null }
        },
    ),
) { api ->
    api.get(at).list.map { one ->
        val cidr = one.str("cidr")
        Item(
            cidr, words(if (one.bool("nomatch")) "left out" else null, one.opt("comment")?.trim()), Icons.Network, if (one.bool("nomatch")) Tone.OFF else Tone.PLAIN,
            menu = listOf(Act("Remove", Icons.Trash, danger = true) { confirm("Remove $cidr?", "", "Remove") { act("Removing $cidr") { it.delete("$at/${part(cidr)}"); null } } }),
        )
    }
}

private fun Shell.aliases(path: String) = list(
    "Aliases", "aliases/$path", "No alias yet. It gives an address a name that rules can use.",
    add = listOf(Act("Add an alias", Icons.Plus) { editAlias(path, null) }),
) { api ->
    api.get("$path/aliases").list.map { alias ->
        val name = alias.str("name")
        Item(
            name, words(alias.str("cidr"), alias.opt("comment")?.trim()), Icons.Network,
            menu = listOf(
                Act("Change", Icons.Edit) { editAlias(path, alias) },
                Act("Delete", Icons.Trash, danger = true) { confirm("Delete the alias $name?", "Rules that use it stop working.", "Delete") { act("Deleting $name") { it.delete("$path/aliases/${part(name)}"); null } } },
            ),
        )
    }
}

private fun Shell.editAlias(path: String, old: JsonObject?) = form(
    old?.let { "Alias ${it.str("name")}" } ?: "Add an alias", "Save",
    ask = { _ ->
        listOfNotNull(
            In("name", "Name", required = true).takeIf { old == null },
            In("cidr", "Address or network", value = old?.str("cidr").orEmpty(), required = true),
            In("comment", "Comment", value = old?.str("comment")?.trim().orEmpty()),
        )
    },
) { api, v ->
    if (old == null) api.post("$path/aliases", "name" to v["name"]!!.trim(), "cidr" to v["cidr"]!!.trim(), "comment" to v.opt("comment"))
    else api.put("$path/aliases/${part(old.str("name"))}", "cidr" to v["cidr"]!!.trim(), "comment" to v["comment"])
    null
}

private fun Shell.editRule(path: String, old: JsonObject?) = form(
    if (old == null) "Add a rule" else "Change the rule", "Save",
    ask = { _ ->
        fun now(key: String) = old?.str(key).orEmpty()
        listOf(
            choice("type", "Direction", now("type").ifEmpty { "in" }, "in" to "In", "out" to "Out", "forward" to "Forward"),
            choice("action", "Action", now("action").ifEmpty { "ACCEPT" }, "ACCEPT" to "Accept", "DROP" to "Drop", "REJECT" to "Reject"),
            In("macro", "Macro", value = now("macro"), hint = "e.g. SSH, HTTP, Ping; instead of protocol and port"),
            In("proto", "Protocol", value = now("proto"), hint = "tcp, udp, icmp, …"),
            In("dport", "Destination port", value = now("dport")),
            In("sport", "Source port", value = now("sport")),
            In("source", "Source", value = now("source"), hint = "Address, network or +set"),
            In("dest", "Destination", value = now("dest")),
            In("iface", "Interface", value = now("iface")),
            In("comment", "Comment", value = now("comment").trim()),
            switch("enable", "On", old?.bool("enable") ?: true),
        )
    },
) { api, v ->
    val values = listOf("type", "action", "macro", "proto", "dport", "sport", "source", "dest", "iface", "comment").map { it to v.opt(it) }.toTypedArray()
    if (old == null) api.post(path, *values, "enable" to v.on("enable"))
    else {
        // what was emptied has to be named to go away
        val gone = listOf("macro", "proto", "dport", "sport", "source", "dest", "iface", "comment").filter { v.opt(it) == null && old.opt(it) != null }
        api.put("$path/${old.long("pos")}", *values, "enable" to v.on("enable"), "delete" to gone.joinToString(",").ifEmpty { null })
    }
    null
}

private fun Shell.firewallOptions(path: String) = form(
    "Firewall settings", "Save", danger = false,
    note = "Turning on the datacenter's firewall blocks what no rule lets in. Make sure SSH and the web interface stay reachable.",
    ask = { api ->
        val o = api.get("$path/options").obj
        val datacenter = path == "cluster/firewall"
        listOfNotNull(
            switch("enable", "Firewall on", o.bool("enable", path.startsWith("nodes/"))),
            choice("policy_in", "Incoming by default", o.opt("policy_in") ?: "DROP", "DROP" to "Drop", "ACCEPT" to "Accept", "REJECT" to "Reject").takeIf { !path.startsWith("nodes/") },
            choice("policy_out", "Outgoing by default", o.opt("policy_out") ?: "ACCEPT", "ACCEPT" to "Accept", "DROP" to "Drop", "REJECT" to "Reject").takeIf { !path.startsWith("nodes/") },
            switch("ebtables", "ebtables", o.bool("ebtables", true)).takeIf { datacenter },
        )
    },
) { api, v ->
    api.put("$path/options", "enable" to v.on("enable"), "policy_in" to v.opt("policy_in"), "policy_out" to v.opt("policy_out"), "ebtables" to v["ebtables"])
    null
}

fun Shell.ha() = list(
    "High availability", "ha", "No guest is managed yet.",
    add = listOf(Act("Add a guest", Icons.Plus) { addToHa("vm:") }),
    bulk = listOf(Act("Rules", Icons.List, "Which nodes guests run on, and which together") { haRules() }),
    every = 8000,
) { api ->
    val configured = api.get("cluster/ha/resources").list
    val status = api.get("cluster/ha/status/current").list
    status.filter { it.str("type") != "service" }.map {
        val text = it.str("status")
        Item(
            it.str("id"), words(it.opt("node"), text), Icons.Pulse, if ("OK" in text || "active" in text) Tone.OK else if ("idle" in text) Tone.OFF else Tone.WARN,
            group = "Cluster",
        )
    } + configured.map { r ->
        val sid = r.str("sid")
        val now = status.firstOrNull { it.str("sid") == sid }
        val state = now?.opt("state") ?: r.str("state")
        fun wish(wanted: String) = act("Setting $sid to $wanted") { it.put("cluster/ha/resources/${part(sid)}", "state" to wanted); null }
        Item(
            sid, words(now?.opt("node"), "wanted ${r.opt("state") ?: "started"}", r.opt("group"), r.opt("comment")?.trim()), Icons.Pulse,
            when (state) {
                "started" -> Tone.OK
                "error", "fence", "recovery" -> Tone.BAD
                "stopped", "disabled", "ignored" -> Tone.OFF
                else -> Tone.WARN
            },
            tag = state, group = "Resources",
            menu = listOf(
                Act("Start", Icons.Play) { wish("started") },
                Act("Stop", Icons.Stop) { wish("stopped") },
                Act("Disable", Icons.Power, "Clears an error state") { wish("disabled") },
                Act("Ignore", Icons.Pause) { wish("ignored") },
                Act("Remove from high availability", Icons.Trash, danger = true) {
                    confirm("Remove $sid?", "The guest stays as it is.", "Remove") { act("Removing $sid") { it.delete("cluster/ha/resources/${part(sid)}"); null } }
                },
            ),
        )
    }
}

/** Since Proxmox VE 9, in place of the groups. */
private fun Shell.haRules() = list(
    "Rules", "haRules", "No rule yet. Rules say on which nodes guests run, and whether together or apart.",
    add = listOf(
        Act("Prefer nodes", Icons.Server, "Guests run on chosen nodes") { editHaRule("node-affinity", null) },
        Act("Together or apart", Icons.Monitor, "Guests run on the same node, or never on the same") { editHaRule("resource-affinity", null) },
    ),
) { api ->
    val rules = try {
        api.get("cluster/ha/rules").list
    } catch (e: ApiError) {
        throw if (e.status == 501 || e.status == 404) java.io.IOException("Rules are there since Proxmox VE 9") else e
    }
    rules.map { rule ->
        val name = rule.str("rule")
        val at = "cluster/ha/rules/${part(name)}"
        val nodes = rule.str("type") == "node-affinity"
        val apart = rule.str("affinity") == "negative"
        val off = rule.bool("disable")
        val which = rule.str("resources").replace(",", ", ")
        Item(
            name,
            words(
                which, if (nodes) "${if (rule.bool("strict")) "only" else "rather"} ${if (apart) "not on" else "on"} ${rule.str("nodes").replace(",", ", ")}" else if (apart) "never on the same node" else "on the same node",
                rule.opt("comment")?.trim(),
            ),
            if (nodes) Icons.Server else Icons.Monitor, if (off) Tone.OFF else Tone.PLAIN, tag = if (off) "off" else null,
            menu = listOf(
                Act("Change", Icons.Edit) { editHaRule(rule.str("type"), rule) },
                Act(if (off) "Turn on" else "Turn off", Icons.Power) { act("Changing $name") { if (off) it.put(at, "type" to rule.str("type"), "delete" to "disable") else it.put(at, "type" to rule.str("type"), "disable" to true); null } },
                Act("Delete", Icons.Trash, danger = true) { confirm("Delete the rule $name?", "", "Delete") { act("Deleting $name") { it.delete(at); null } } },
            ),
        )
    }
}

private fun Shell.editHaRule(type: String, old: JsonObject?) = form(
    old?.let { "Rule ${it.str("rule")}" } ?: if (type == "node-affinity") "Prefer nodes" else "Together or apart", "Save",
    ask = { api ->
        val known = api.get("cluster/ha/resources").list.joinToString(", ") { it.str("sid") }
        listOfNotNull(
            In("rule", "Name", required = true, hint = "Letters, digits, - and _").takeIf { old == null },
            In("resources", "Guests", value = old?.str("resources").orEmpty(), required = true, hint = if (known.isEmpty()) "No guest is managed yet; add them first" else "Separated by commas. There are $known"),
        ) + (
            if (type == "node-affinity") listOf(
                In("nodes", "Nodes", value = old?.str("nodes").orEmpty(), required = true, hint = "Separated by commas; the higher number is taken first, e.g. pve1:2,pve2:1"),
                switch("strict", "Nowhere else", old?.bool("strict") ?: false, "Without it they move to other nodes if none of these is there"),
            ) else listOf(
                choice("affinity", "They run", old?.opt("affinity") ?: "negative", "negative" to "On different nodes", "positive" to "On the same node"),
            )
            ) + In("comment", "Comment", value = old?.str("comment")?.trim().orEmpty())
    },
) { api, v ->
    fun tidy(text: String?) = text?.split(',', ' ', '\n')?.filter { it.isNotBlank() }?.joinToString(",")
    val values = arrayOf(
        "type" to type, "resources" to tidy(v["resources"]), "nodes" to tidy(v["nodes"]), "strict" to v["strict"]?.let { it == "1" }, "affinity" to v["affinity"], "comment" to v.opt("comment"),
    )
    if (old == null) api.post("cluster/ha/rules", "rule" to v["rule"]!!.trim(), *values)
    else api.put("cluster/ha/rules/${part(old.str("rule"))}", *values, "delete" to "comment".takeIf { v.opt("comment") == null && old.opt("comment") != null })
    null
}

fun Shell.backupJobs() = list(
    "Backup jobs", "backupJobs", "No job is set up, and no guest needs one.",
    add = listOf(Act("Add a job", Icons.Plus) { editBackupJob(null) }),
) { api ->
    val missed = runCatching { api.get("cluster/backup-info/not-backed-up").list }.getOrDefault(emptyList()).map { it.long("vmid") }.toSet()
    val guests = if (missed.isEmpty()) emptyList() else api.get("cluster/resources", "type" to "vm").list.filter { it.long("vmid") in missed }.map(::guestOf).sortedBy { it.vmid }
    api.get("cluster/backup").list.map { job ->
        val id = job.str("id")
        val at = "cluster/backup/$id"
        val enabled = job.bool("enabled", true)
        val which = if (job.bool("all")) "all guests" + job.opt("exclude")?.let { " except $it" }.orEmpty() else job.opt("pool")?.let { "pool $it" } ?: "guests ${job.str("vmid")}"
        Item(
            job.opt("comment") ?: "To ${job.str("storage")}",
            words(job.opt("schedule"), which, job.str("storage"), job.opt("node")?.let { "on $it" }, job.opt("next-run")?.let { "next ${moment(job.long("next-run"))}" }),
            Icons.Backup, if (enabled) Tone.PLAIN else Tone.OFF, tag = if (enabled) null else "off",
            menu = listOf(
                Act("Run now", Icons.Play) { confirm("Run this job now?", which, "Run", danger = false) { runJob(job) } },
                Act("Change", Icons.Edit) { editBackupJob(job) },
                Act(if (enabled) "Turn off" else "Turn on", Icons.Power) { act("Changing the job") { it.put(at, "enabled" to !enabled); null } },
                Act("Delete", Icons.Trash, danger = true) { confirm("Delete this job?", "Backups that were made stay.", "Delete") { act("Deleting the job") { it.delete(at); null } } },
            ),
        )
    } + guests.map { Item(it.label, "No job backs it up", if (it.vm) Icons.Monitor else Icons.Cube, Tone.WARN, group = "Not backed up", open = { openGuest(it) }) }
}

/** What "Run now" of the web interface does: the same backup, asked of every node that it is for. */
private fun Shell.runJob(job: JsonObject) = act("Starting the backup job") { api ->
    val only = job.opt("node")
    val params = arrayOf(
        "storage" to job.opt("storage"), "mode" to job.opt("mode"), "compress" to job.opt("compress"), "notes-template" to job.opt("notes-template"),
        "all" to job.opt("all"), "vmid" to job.opt("vmid"), "exclude" to job.opt("exclude"), "pool" to job.opt("pool"),
    )
    nodes(api).filter { only == null || it.value == only }.forEach { api.post("nodes/${it.value}/vzdump", *params) }
    null
}

fun Shell.editBackupJob(old: JsonObject?) = form(
    if (old == null) "Add a backup job" else "Change the job", "Save",
    ask = { api ->
        val first = nodes(api).first().value
        listOf(
            In("storage", "Storage", Kind.CHOICE, old?.str("storage").orEmpty(), required = true, from = { a, _ -> storages(a, first, "backup") }),
            In("schedule", "Schedule", value = old?.str("schedule") ?: "21:00", required = true, hint = "e.g. 21:00, mon..fri 02:00, */6:00"),
            choice("which", "Guests", if (old?.bool("all") == true) "all" else if (old?.opt("pool") != null) "pool" else "some", "all" to "All", "some" to "Chosen ones", "pool" to "Those of a pool"),
            In("vmid", "Their IDs", value = old?.str("vmid").orEmpty(), hint = "e.g. 100,101", required = true, shown = { it["which"] == "some" }),
            In("pool", "Pool", Kind.CHOICE, old?.str("pool").orEmpty(), required = true, choices = api.get("pools").list.map { Choice(it.str("poolid")) }, shown = { it["which"] == "pool" }),
            In("exclude", "Leave out", value = old?.str("exclude").orEmpty(), shown = { it["which"] == "all" }),
            choice("mode", "Mode", old?.opt("mode") ?: "snapshot", "snapshot" to "Snapshot", "suspend" to "Suspend", "stop" to "Stop"),
            choice("compress", "Compression", old?.opt("compress") ?: "zstd", "zstd" to "ZSTD", "gzip" to "GZIP", "lzo" to "LZO", "0" to "None"),
            In("prune", "Keep", value = old?.child("prune-backups")?.entries?.joinToString(",") { "${it.key}=${it.value.toString().trim('"')}" }.orEmpty(), hint = "e.g. keep-last=3,keep-weekly=2. Empty follows the storage."),
            In("comment", "Comment", value = old?.str("comment").orEmpty()),
            switch("enabled", "On", old?.bool("enabled", true) ?: true),
        )
    },
) { api, v ->
    val all = v["which"] == "all"
    val values = arrayOf(
        "storage" to v["storage"], "schedule" to v["schedule"], "all" to all.takeIf { it || old != null }, "vmid" to v.opt("vmid"), "pool" to v.opt("pool"), "exclude" to v.opt("exclude"),
        "mode" to v["mode"], "compress" to v["compress"], "prune-backups" to v.opt("prune"), "comment" to v.opt("comment"), "enabled" to v.on("enabled"),
    )
    if (old == null) api.post("cluster/backup", *values)
    else {
        val gone = listOfNotNull("vmid".takeIf { v.opt("vmid") == null }, "exclude".takeIf { v.opt("exclude") == null }, "pool".takeIf { v.opt("pool") == null }, "comment".takeIf { v.opt("comment") == null }, "prune-backups".takeIf { v.opt("prune") == null })
            .filter { old[it] != null }
        api.put("cluster/backup/${old.str("id")}", *values, "delete" to gone.joinToString(",").ifEmpty { null })
    }
    null
}

fun Shell.replication() = list(
    "Replication", "replication", "No guest is replicated. It needs two nodes with ZFS.",
    add = listOf(
        Act("Add a job", Icons.Plus) {
            form(
                "Replicate a guest", "Add",
                ask = { _ ->
                    listOf(
                        number("vmid", "Guest ID", required = true),
                        In("target", "To node", Kind.CHOICE, required = true, from = { a, _ -> nodes(a) }),
                        In("schedule", "Schedule", value = "*/15", required = true),
                        In("comment", "Comment"),
                    )
                },
            ) { api, v ->
                val used = api.get("cluster/replication").list.map { it.str("id") }
                val id = (0..9).map { "${v["vmid"]}-$it" }.first { it !in used }
                api.post("cluster/replication", "id" to id, "type" to "local", "target" to v["target"], "schedule" to v["schedule"], "comment" to v.opt("comment"))
                null
            }
        },
    ),
) { api ->
    val status = nodes(api).flatMap { node -> runCatching { api.get("nodes/${node.value}/replication").list }.getOrDefault(emptyList()) }.associateBy { it.str("id") }
    api.get("cluster/replication").list.map { job ->
        val id = job.str("id")
        val now = status[id]
        val off = job.bool("disable")
        Item(
            "Guest ${job.str("guest")} to ${job.str("target")}",
            words(job.opt("schedule"), now?.opt("last_sync")?.let { "last ${moment(now.long("last_sync"))}" }, now?.opt("error"), job.opt("comment")),
            Icons.Copy, if (off) Tone.OFF else if (now?.opt("error") != null) Tone.BAD else Tone.PLAIN, tag = if (off) "off" else null,
            menu = listOfNotNull(
                now?.let { Act("Run now", Icons.Play) { act("Replicating ${job.str("guest")}") { a -> a.post("nodes/${it.opt("source") ?: nodes(a).first().value}/replication/$id/schedule_now"); null } } },
                Act(if (off) "Turn on" else "Turn off", Icons.Power) { act("Changing the job") { it.put("cluster/replication/$id", "disable" to !off); null } },
                Act("Delete", Icons.Trash, danger = true) { confirm("Delete this replication?", "The copy on ${job.str("target")} is removed.", "Delete") { act("Deleting the job") { it.delete("cluster/replication/$id"); null } } },
            ),
        )
    }
}

fun Shell.users() = list(
    "Users", "users", "No users.",
    add = listOf(Act("Add a user", Icons.Plus) { editUser(null) }),
    bulk = listOf(Act("Permissions", Icons.Shield) { permissions() }),
) { api ->
    api.get("access/users", "full" to true).list.sortedBy { it.str("userid") }.map { user ->
        val id = user.str("userid")
        val on = user.bool("enable", true)
        Item(
            id,
            words(listOf(user.str("firstname"), user.str("lastname")).filter { it.isNotEmpty() }.joinToString(" "), user.opt("comment")?.trim(), user.opt("expire")?.takeIf { it != "0" }?.let { "until ${moment(user.long("expire"))}" }),
            Icons.Users, if (on) Tone.PLAIN else Tone.OFF, tag = if (on) null else "off",
            menu = listOfNotNull(
                Act("API tokens", Icons.Key) { tokens(id) },
                Act("Change", Icons.Edit) { editUser(user) },
                Act("Set the password", Icons.Key) {
                    question = Question("Password of $id", field = "New password", typed = Typed.SECRET) { password -> act("Setting the password") { it.put("access/password", "userid" to id, "password" to password); null } }
                }.takeIf { id.endsWith("@pve") },
                Act("Delete", Icons.Trash, danger = true) { confirm("Delete $id?", "", "Delete") { act("Deleting $id") { it.delete("access/users/${part(id)}"); null } } }.takeIf { id != "root@pam" },
            ),
        )
    }
}

private fun Shell.editUser(old: JsonObject?) = form(
    old?.str("userid") ?: "Add a user", "Save",
    ask = { _ ->
        listOfNotNull(
            In("userid", "Name", required = true, hint = "name@pve for a user of Proxmox, name@pam for one of the system").takeIf { old == null },
            In("password", "Password", Kind.SECRET, hint = "Only for @pve. At least 8 characters.").takeIf { old == null },
            In("firstname", "First name", value = old?.str("firstname").orEmpty()),
            In("lastname", "Last name", value = old?.str("lastname").orEmpty()),
            In("email", "Email", value = old?.str("email").orEmpty()),
            In("comment", "Comment", value = old?.str("comment").orEmpty()),
            switch("enable", "May sign in", old?.bool("enable", true) ?: true),
        )
    },
) { api, v ->
    val values = arrayOf("firstname" to v["firstname"], "lastname" to v["lastname"], "email" to v["email"], "comment" to v["comment"], "enable" to v.on("enable"))
    if (old == null) api.post("access/users", "userid" to v["userid"]!!.trim(), "password" to v.opt("password"), *values)
    else api.put("access/users/${part(old.str("userid"))}", *values)
    null
}

private fun Shell.tokens(user: String): Unit = list(
    "Tokens of $user", "tokens/$user", "This user has no API token.",
    add = listOf(
        Act("Add a token", Icons.Plus) {
            form(
                "Add a token", "Create",
                ask = { _ -> listOf(In("id", "Name", required = true), In("comment", "Comment"), switch("privsep", "Own permissions", true, "Without it the token may do all that the user may")) },
            ) { api, v ->
                val made = api.post("access/users/${part(user)}/token/${part(v["id"]!!.trim())}", "comment" to v.opt("comment"), "privsep" to v.on("privsep")).obj
                showSecret(made.str("full-tokenid"), made.str("value"))
                null
            }
        },
    ),
) { api ->
    api.get("access/users/${part(user)}/token").list.map { token ->
        val id = token.str("tokenid")
        Item(
            id, words(if (token.bool("privsep", true)) "own permissions" else "as the user", token.opt("comment")), Icons.Key,
            menu = listOf(Act("Delete", Icons.Trash, danger = true) { confirm("Delete the token $id?", "What uses it can no longer sign in.", "Delete") { act("Deleting $id") { it.delete("access/users/${part(user)}/token/${part(id)}"); null } } }),
        )
    }
}

/** A new token's secret is said only once. */
private fun Shell.showSecret(id: String, secret: String) {
    // called from where the server is asked, which is not where the screen is drawn
    app.work.launch {
        question = Question("Secret of $id", "It is shown only now:\n\n$secret", "Copy", "Close") {
            val clipboard = app.getSystemService(android.content.ClipboardManager::class.java)
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("token", secret).apply {
                description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
            })
        }
    }
}

private fun Shell.permissions() = list(
    "Permissions", "acl", "Only root may do anything.",
    add = listOf(
        Act("Add a permission", Icons.Plus) {
            form(
                "Add a permission", "Add",
                ask = { api ->
                    listOf(
                        In("path", "Path", value = "/", required = true, hint = "/, /vms/100, /storage/local, /nodes/name, /pool/name"),
                        In("users", "User", Kind.CHOICE, required = true, from = { a, _ -> a.get("access/users").list.map { Choice(it.str("userid")) }.sortedBy { it.value } }),
                        In("roles", "Role", Kind.CHOICE, required = true, choices = api.get("access/roles").list.map { Choice(it.str("roleid")) }.sortedBy { it.value }),
                        switch("propagate", "Also for what lies below", true),
                    )
                },
            ) { api, v -> api.put("access/acl", "path" to v["path"], "users" to v["users"], "roles" to v["roles"], "propagate" to v.on("propagate")); null }
        },
    ),
) { api ->
    api.get("access/acl").list.sortedBy { it.str("path") }.map { acl ->
        val who = acl.str("ugid")
        val kind = acl.str("type")
        Item(
            who, words(acl.str("path"), acl.str("roleid")), Icons.Shield,
            menu = listOf(
                Act("Remove", Icons.Trash, danger = true) {
                    confirm("Remove this permission?", "$who loses ${acl.str("roleid")} on ${acl.str("path")}.", "Remove") {
                        act("Removing the permission") { it.put("access/acl", "path" to acl.str("path"), "roles" to acl.str("roleid"), "${kind}s" to who, "delete" to 1); null }
                    }
                },
            ),
        )
    }
}

fun Shell.pools() = list(
    "Pools", "pools", "A pool groups guests and storages, e.g. to give permissions on them.",
    add = listOf(
        Act("Add a pool", Icons.Plus) {
            form("Add a pool", "Add", ask = { _ -> listOf(In("poolid", "Name", required = true), In("comment", "Comment")) }) { api, v ->
                api.post("pools", "poolid" to v["poolid"]!!.trim(), "comment" to v.opt("comment"))
                null
            }
        },
    ),
) { api ->
    api.get("pools").list.map { pool ->
        val id = pool.str("poolid")
        Item(
            id, pool.str("comment"), Icons.Folder,
            menu = listOf(
                Act("Add a guest", Icons.Plus) {
                    question = Question("Add to $id", field = "Guest ID", typed = Typed.NUMBER) { vmid -> act("Adding $vmid to $id") { it.put("pools", "poolid" to id, "vms" to vmid.trim()); null } }
                },
                Act("Members", Icons.List) {
                    list("Pool $id", "pool/$id", "The pool is empty.") { a ->
                        a.get("pools", "poolid" to id).list.flatMap { (it["members"] as? kotlinx.serialization.json.JsonArray).list() }.map { member ->
                            val guest = member.str("type") != "storage"
                            Item(
                                if (guest) "${member.str("vmid")} ${member.str("name")}" else member.str("storage"), words(member.str("type"), member.str("node")),
                                if (guest) Icons.Monitor else Icons.Disk,
                                menu = listOf(
                                    Act("Take out of the pool", Icons.Trash) {
                                        act("Taking it out") { api2 -> api2.put("pools", "poolid" to id, (if (guest) "vms" else "storage") to (if (guest) member.str("vmid") else member.str("storage")), "delete" to 1); null }
                                    },
                                ),
                            )
                        }
                    }
                },
                Act("Delete", Icons.Trash, danger = true) { confirm("Delete the pool $id?", "It has to be empty.", "Delete") { act("Deleting $id") { it.delete("pools", "poolid" to id); null } } },
            ),
        )
    }
}

private fun kotlinx.serialization.json.JsonElement?.list() = (this as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

fun Shell.clusterLog() = list("Cluster log", "log", "Nothing was logged.", every = 10000) { api ->
    api.get("cluster/log", "max" to 300).list.map {
        Item(
            readable(it.str("msg")), words(it.str("node"), it.str("user"), moment(it.long("time"))), Icons.Doc,
            if ((it.opt("pri")?.toIntOrNull() ?: 6) <= 3) Tone.BAD else Tone.PLAIN,
        )
    }
}

fun Shell.ceph() = list("Ceph", "ceph", "Ceph says nothing.", every = 8000) { api ->
    val status = api.get("cluster/ceph/status").obj
    val health = status.child("health")
    val state = health.str("status")
    val pgs = status.child("pgmap")
    val osds = status.child("osdmap").let { it.child("osdmap").ifEmpty { it } }.let { JsonObject(it) }
    listOf(
        Item(state.removePrefix("HEALTH_"), "Health of the Ceph cluster", Icons.Pulse, if (state == "HEALTH_OK") Tone.OK else if (state == "HEALTH_ERR") Tone.BAD else Tone.WARN),
        Item("Space", usage(pgs.long("bytes_used"), pgs.long("bytes_total")), Icons.Disk, share = share(pgs.long("bytes_used"), pgs.long("bytes_total"))),
        Item("OSDs", "${osds.long("num_up_osds")} up, ${osds.long("num_in_osds")} in, of ${osds.long("num_osds")}", Icons.Disk, if (osds.long("num_up_osds") < osds.long("num_osds")) Tone.WARN else Tone.OK),
    ) + health.child("checks").map { (name, check) ->
        val c = check.obj
        Item(name, c.child("summary").str("message"), Icons.Alert, if (c.str("severity") == "HEALTH_ERR") Tone.BAD else Tone.WARN, group = "Warnings")
    }
}
