package at.linuxio.pylon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.ConsoleTarget
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.child
import at.linuxio.pylon.api.children
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.num
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.part
import at.linuxio.pylon.api.str
import at.linuxio.pylon.api.text
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

fun Shell.openNode(node: String) = go("node/$node") { NodePage(node) }

fun Shell.nodeItem(row: JsonObject): Item {
    val name = row.str("node")
    val online = row.str("status") == "online"
    return Item(
        name,
        if (online) words("CPU ${percent(row.num("cpu") ?: 0.0)}", "RAM ${usage(row.long("mem"), row.long("maxmem"))}", "up ${span(row.long("uptime"))}") else row.str("status"),
        Icons.Server, if (online) Tone.OK else Tone.BAD,
        share = if (online) share(row.long("mem"), row.long("maxmem")) else null,
        open = { if (online) openNode(name) else offline(name) },
    )
}

/** A node that is off can only be woken. */
private fun Shell.offline(node: String) = menu(
    node,
    listOf(Act("Wake it over the network", Icons.Power, "Another node sends the wake-on-LAN packet") { act("Waking $node") { it.post("nodes/$node/wakeonlan"); null } }),
)

@Composable
fun Nodes() {
    val shell = shell
    val loaded = load("cluster", every = 8000, get = ::cluster)
    Screen(loaded.value?.name ?: "Nodes", loaded, main = true) { cluster ->
        items(cluster.nodes.map { shell.nodeItem(it) })
        item { Section("Storage") }
        items(cluster.storages.map { shell.storageItem(it.str("node"), it) })
    }
}

private class NodeNow(val status: JsonObject, val history: List<JsonObject>)

private val times = listOf("hour", "day", "week", "month", "year")

@Composable
fun NodePage(node: String) {
    val shell = shell
    var frame by rememberSaveable { mutableStateOf(0) }
    val loaded = load("node/$node/$frame", every = 5000) { api ->
        NodeNow(
            api.get("nodes/$node/status").obj,
            runCatching { api.get("nodes/$node/rrddata", "timeframe" to times[frame], "cf" to "AVERAGE").list }.getOrDefault(emptyList()),
        )
    }
    Screen(
        node, loaded,
        bottom = { _ ->
            ToolBar(
                listOf(
                    Tool(Icons.Terminal, "Shell") { shell.terminal(ConsoleTarget("nodes/$node"), "Shell of $node") },
                    Tool(Icons.Restart, "Reboot") { shell.nodePower(node, "reboot", "Reboot") },
                    Tool(Icons.Power, "Shut down") { shell.nodePower(node, "shutdown", "Shut down") },
                    Tool(Icons.More, "More") { shell.nodeMore(node) },
                ),
            )
        },
    ) { now ->
        val s = now.status
        item {
            Card(Modifier.padding(horizontal = Sizes.edge)) {
                val cpu = s.num("cpu") ?: 0.0
                val info = s.child("cpuinfo")
                val memory = s.child("memory")
                val root = s.child("rootfs")
                val swap = s.child("swap")
                Meter("Processor", "${percent(cpu)} of ${plural(info.long("cpus").toInt(), "core")}", cpu.toFloat())
                Meter("Memory", usage(memory.long("used"), memory.long("total")), share(memory.long("used"), memory.long("total")))
                Meter("Root file system", usage(root.long("used"), root.long("total")), share(root.long("used"), root.long("total")))
                if (swap.long("total") > 0) Meter("Swap", usage(swap.long("used"), swap.long("total")), share(swap.long("used"), swap.long("total")))
                val load = (s["loadavg"] as? JsonArray)?.joinToString(" · ") { it.text.orEmpty() }.orEmpty()
                Fact("Up", words(span(s.long("uptime")), if (load.isNotEmpty()) "load $load" else null))
                Fact("Processor model", words(info.opt("model"), info.opt("sockets")?.let { plural(it.toIntOrNull() ?: 1, "socket") }))
                Fact("Version", words(s.opt("pveversion"), s.child("current-kernel").opt("release")?.let { "kernel $it" }))
            }
        }
        item {
            Card(Modifier.padding(horizontal = Sizes.edge), spacing = 0.dp) {
                NavRow("Updates", "Packages that can be upgraded", Icons.Download) { shell.updates(node) }
                NavRow("Services", "The daemons of the node", Icons.Gear) { shell.services(node) }
                NavRow("Disks", "Health, ZFS and LVM", Icons.Disk) { shell.disks(node) }
                NavRow("Network", "Bridges, bonds and interfaces", Icons.Network) { shell.network(node) }
                NavRow("Storage", "What is on it", Icons.Folder) { shell.storages(node) }
                NavRow("Firewall", "Rules of this node", Icons.Shield) { shell.firewall("nodes/$node/firewall", "Firewall of $node") }
                NavRow("System log", "The journal", Icons.Doc) { shell.journal(node) }
                NavRow("Task history", "What was done on it", Icons.List) {
                    shell.list("Tasks of $node", "tasks/$node", "Nothing was done yet.") { api -> api.get("nodes/$node/tasks", "limit" to 200).list.map { shell.taskItem(it, node) } }
                }
                NavRow("System", "Certificates, DNS, time, subscription", Icons.Info) { shell.system(node) }
            }
        }
        item {
            val when_ = now.history.map { if (frame < 2) clock(it.long("time")) else moment(it.long("time")) }
            Card(Modifier.padding(horizontal = Sizes.edge), title = "History", spacing = 18.dp) {
                Segments(listOf("Hour", "Day", "Week", "Month", "Year"), frame) { frame = it }
                Chart("Processor", when_, listOf(Series("Used", now.history.map { it.num("cpu")?.times(100) }), Series("Waiting for disks", now.history.map { it.num("iowait")?.times(100) }))) { percent(it / 100) }
                Chart("Memory", when_, listOf(Series("Used", now.history.map { it.num("memused") }))) { size(it.toLong()) }
                Chart("Network", when_, listOf(Series("In", now.history.map { it.num("netin") }), Series("Out", now.history.map { it.num("netout") }))) { "${size(it.toLong())}/s" }
            }
        }
    }
}

private fun Shell.nodePower(node: String, command: String, word: String) =
    confirm("$word $node?", "Its guests are shut down with it.", word, must = node) { act("$word: $node") { it.post("nodes/$node/status", "command" to command); null } }

private fun Shell.nodeMore(node: String) = menu(
    node,
    listOf(
        Act("Start all guests", Icons.Play, "Those that start with the node") { act("Starting all on $node") { it.post("nodes/$node/startall") } },
        Act("Shut down all guests", Icons.Stop, danger = true) {
            confirm("Shut down all guests on $node?", "", "Shut down all") { act("Shutting down all on $node") { it.post("nodes/$node/stopall") } }
        },
        Act("Migrate all guests", Icons.Move) {
            form(
                "Migrate all from $node", "Migrate all",
                ask = { _ -> listOf(In("target", "To node", Kind.CHOICE, required = true, from = { a, _ -> nodes(a).filter { it.value != node } })) },
            ) { api, v -> api.post("nodes/$node/migrateall", "target" to v["target"]) }
        },
    ),
)

/** Proxmox upgrades in a terminal, where its questions can be answered. */
fun Shell.upgrade(node: String) = terminal(ConsoleTarget("nodes/$node"), "Upgrade $node", command = "upgrade")

fun Shell.updates(node: String) = list(
    "Updates of $node", "updates/$node", "Everything is up to date, as far as the package list knows.",
    add = listOf(
        Act("Refresh the package list", Icons.Restart) { act("Refreshing the package list") { it.post("nodes/$node/apt/update") } },
    ),
    bulk = listOf(Act("Upgrade in a terminal", Icons.Terminal) { if (backup) terminal(ConsoleTarget("nodes/$node"), "Upgrade $node", command = "upgrade") else upgrade(node) }),
) { api ->
    api.get("nodes/$node/apt/update").list.sortedBy { it.str("Package") }.map {
        Item(it.str("Package"), words("${it.str("OldVersion").ifEmpty { "new" }} → ${it.str("Version")}", it.opt("Title")), Icons.Download)
    }
}

fun Shell.services(node: String) = list("Services of $node", "services/$node", "No services.") { api ->
    api.get("nodes/$node/services").list.sortedBy { it.str("name") }.map { service ->
        val name = service.opt("name") ?: service.str("service")
        val state = service.str("state")
        fun change(verb: String, doing: String) = act("$doing $name") { it.post("nodes/$node/services/${service.str("service")}/$verb") }
        val off = service.str("unit-state") in listOf("masked", "not-found")
        Item(
            name, words(service.opt("desc"), service.opt("unit-state")), Icons.Gear,
            if (state == "running") Tone.OK else if (service.str("active-state") == "failed") Tone.BAD else Tone.OFF,
            tag = state,
            menu = if (off) emptyList() else listOf(
                Act("Restart", Icons.Restart) { change("restart", "Restarting") },
                Act("Reload", Icons.Restart) { change("reload", "Reloading") },
                Act("Start", Icons.Play) { change("start", "Starting") },
                Act("Stop", Icons.Stop, danger = true) { confirm("Stop $name?", "Parts of the node may stop answering, this app among them.", "Stop") { change("stop", "Stopping") } },
            ),
        )
    }
}

fun Shell.disks(node: String) = list(
    "Disks of $node", "disks/$node", "No disks found.",
    bulk = listOf(
        Act("ZFS pools", Icons.Disk) {
            list("ZFS on $node", "zfs/$node", "There is no ZFS pool.") { api ->
                api.get("nodes/$node/disks/zfs").list.map { pool ->
                    Item(
                        pool.str("name"), words(pool.str("health"), usage(pool.long("alloc"), pool.long("size"))), Icons.Disk,
                        if (pool.str("health") == "ONLINE") Tone.OK else Tone.BAD, share = share(pool.long("alloc"), pool.long("size")),
                    )
                }
            }
        },
        Act("LVM volume groups", Icons.Disk) {
            list("LVM on $node", "lvm/$node", "There is no volume group.") { api ->
                api.get("nodes/$node/disks/lvm").obj.children("children").map { group ->
                    val total = group.long("size")
                    val used = total - group.long("free")
                    Item(group.str("name"), usage(used, total), Icons.Disk, share = share(used, total))
                }
            }
        },
        Act("LVM thin pools", Icons.Disk) {
            list("Thin pools on $node", "thin/$node", "There is no thin pool.") { api ->
                api.get("nodes/$node/disks/lvmthin").list.map { pool ->
                    val total = pool.long("lv_size")
                    Item(pool.str("lv"), words(pool.opt("vg"), usage(pool.long("used"), total)), Icons.Disk, share = share(pool.long("used"), total))
                }
            }
        },
    ),
) { api ->
    api.get("nodes/$node/disks/list").list.map { disk ->
        val path = disk.str("devpath")
        val health = disk.str("health")
        Item(
            path, words(disk.opt("model"), size(disk.long("size")), disk.opt("type"), disk.opt("used"), disk.opt("wearout")?.takeIf { it != "N/A" }?.let { "$it % life left" }),
            Icons.Disk, if (health == "PASSED" || health == "OK") Tone.OK else if (health == "FAILED") Tone.BAD else Tone.PLAIN,
            tag = health.takeIf { it.isNotEmpty() && it != "UNKNOWN" },
            open = {
                list("SMART of $path", "smart/$node$path", "This disk says nothing about itself.") { a ->
                    val smart = a.get("nodes/$node/disks/smart", "disk" to path).obj
                    val summary = Item("Health", smart.str("health"), Icons.Pulse)
                    val attributes = smart.children("attributes").map {
                        Item(it.str("name").trim(), words("value ${it.str("value")}", it.opt("worst")?.let { w -> "worst $w" }, "raw ${it.str("raw")}"), Icons.Info, if (it.str("fail").let { f -> f.isEmpty() || f == "-" }) Tone.PLAIN else Tone.BAD)
                    }
                    val text = smart.opt("text")?.lines()?.filter { ':' in it }?.map { Item(it.substringBefore(':').trim(), it.substringAfter(':').trim(), Icons.Info) }.orEmpty()
                    listOf(summary) + attributes + text
                }
            },
        )
    }
}

fun Shell.network(node: String) = list(
    "Network of $node", "network/$node", "No interfaces.",
    add = listOf(Act("Add a Linux bridge", Icons.Plus) { editBridge(node, null) }),
    bulk = listOf(
        Act("Apply pending changes", Icons.Check) {
            confirm("Apply the network configuration of $node?", "A mistake in it can cut the node off, and this app with it.", "Apply") {
                act("Applying the network configuration") { it.put("nodes/$node/network") }
            }
        },
        Act("Revert pending changes", Icons.Restart) { act("Reverting") { it.delete("nodes/$node/network"); null } },
    ),
) { api ->
    api.get("nodes/$node/network").list.sortedBy { it.str("iface") }.map { nic ->
        val name = nic.str("iface")
        val type = nic.str("type")
        Item(
            name, words(type, nic.opt("cidr") ?: nic.opt("address"), nic.opt("bridge_ports")?.let { "ports $it" }, nic.opt("slaves")?.let { "of $it" }, nic.opt("comments")?.trim()),
            Icons.Network, if (nic.bool("active")) Tone.OK else Tone.OFF, tag = if (nic.opt("pending") != null) "pending" else null,
            menu = if (type == "loopback") emptyList() else listOfNotNull(
                Act("Change", Icons.Edit) { editBridge(node, nic) }.takeIf { type == "bridge" },
                Act("Remove", Icons.Trash, danger = true) {
                    confirm("Remove $name?", "It takes effect when the changes are applied.", "Remove") { act("Removing $name") { it.delete("nodes/$node/network/$name"); null } }
                }.takeIf { type != "eth" },
            ),
        )
    }
}

private fun Shell.editBridge(node: String, old: JsonObject?) {
    val name = old?.str("iface")
    form(
        name?.let { "Bridge $it" } ?: "Add a bridge", "Save", note = "Changes wait until they are applied from the network page.",
        ask = { api ->
            val used = api.get("nodes/$node/network").list.map { it.str("iface") }
            listOfNotNull(
                In("iface", "Name", value = (0..99).map { "vmbr$it" }.first { it !in used }, required = true).takeIf { old == null },
                In("cidr", "IPv4 address", value = old?.str("cidr").orEmpty(), hint = "e.g. 192.168.1.2/24, or empty"),
                In("gateway", "Gateway", value = old?.str("gateway").orEmpty()),
                In("bridge_ports", "Ports", value = old?.str("bridge_ports").orEmpty(), hint = "e.g. eno1, or empty"),
                switch("autostart", "Start at boot", old?.bool("autostart") ?: true),
                switch("bridge_vlan_aware", "VLAN aware", old?.bool("bridge_vlan_aware") ?: false),
                In("comments", "Comment", value = old?.str("comments")?.trim().orEmpty()),
            )
        },
    ) { api, v ->
        val values = arrayOf(
            "type" to "bridge", "cidr" to v.opt("cidr"), "gateway" to v.opt("gateway"), "bridge_ports" to v.opt("bridge_ports"),
            // Proxmox turns these on when they are named at all, so off is said by leaving them out
            "autostart" to v.on("autostart").takeIf { it }, "bridge_vlan_aware" to v.on("bridge_vlan_aware").takeIf { it }, "comments" to v.opt("comments"),
        )
        if (name == null) api.post("nodes/$node/network", "iface" to v["iface"], *values)
        else {
            // and what was turned off or emptied has to be named to go away
            val gone = listOf("cidr", "gateway", "bridge_ports", "comments").filter { v.opt(it) == null && old.opt(it) != null } +
                listOf("autostart", "bridge_vlan_aware").filter { !v.on(it) && old.bool(it) }
            api.put("nodes/$node/network/$name", *values, "delete" to gone.joinToString(",").ifEmpty { null })
        }
        null
    }
}

fun Shell.journal(node: String) = go("journal/$node") { LogPage("System log of $node", "journal/$node") { api -> lines(api.get("nodes/$node/journal", "lastentries" to 500)) } }

private fun lines(data: kotlinx.serialization.json.JsonElement) = (data as? JsonArray)?.mapNotNull { it.text }.orEmpty()

private fun Shell.system(node: String) = list("System of $node", "system/$node", "Nothing to show.") { api ->
    fun get(path: String) = runCatching { api.get("nodes/$node/$path") }.getOrNull()
    val certificates = get("certificates/info").list.map {
        Item(it.str("filename"), words(it.opt("subject"), "until ${moment(it.long("notafter"))}", it.opt("fingerprint")), Icons.Key, group = "Certificates")
    }
    val dns = get("dns").obj
    val time = get("time").obj
    val subscription = get("subscription").obj
    certificates + listOf(
        Item("DNS", words(dns.opt("search"), dns.opt("dns1"), dns.opt("dns2"), dns.opt("dns3")), Icons.Network, group = "Settings", open = {
            form(
                "DNS of $node", "Save",
                ask = { _ -> listOf(In("search", "Search domain", value = dns.str("search"), required = true), In("dns1", "Server 1", value = dns.str("dns1")), In("dns2", "Server 2", value = dns.str("dns2")), In("dns3", "Server 3", value = dns.str("dns3"))) },
            ) { a, v -> a.put("nodes/$node/dns", "search" to v["search"], "dns1" to v.opt("dns1"), "dns2" to v.opt("dns2"), "dns3" to v.opt("dns3")); null }
        }),
        Item("Time zone", time.str("timezone"), Icons.Clock, group = "Settings", open = {
            question = Question("Time zone", field = "e.g. Europe/Vienna", start = time.str("timezone"), typed = Typed.CODE) { zone -> act("Saving the time zone") { it.put("nodes/$node/time", "timezone" to zone.trim()); null } }
        }),
        Item("Subscription", words(subscription.opt("status"), subscription.opt("productname")), Icons.Info, group = "Settings"),
    )
}
