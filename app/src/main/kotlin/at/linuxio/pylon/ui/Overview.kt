package at.linuxio.pylon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.num
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.str
import kotlinx.serialization.json.JsonObject

/** All that the start page and the lists of guests and nodes are made of. */
class Cluster(
    /** null on a server that is alone. */
    val name: String?,
    val quorate: Boolean,
    val nodes: List<JsonObject>,
    val guests: List<JsonObject>,
    val storages: List<JsonObject>,
    val failed: List<JsonObject>,
    val running: List<JsonObject>,
)

fun cluster(api: Api): Cluster {
    val status = api.get("cluster/status").list
    val resources = api.get("cluster/resources").list
    val tasks = runCatching { api.get("cluster/tasks").list }.getOrDefault(emptyList())
    val own = status.firstOrNull { it.str("type") == "cluster" }
    val since = System.currentTimeMillis() / 1000 - 24 * 3600
    return Cluster(
        own?.str("name"),
        own?.bool("quorate") ?: true,
        resources.filter { it.str("type") == "node" }.sortedBy { it.str("node") },
        resources.filter { it.str("type") == "qemu" || it.str("type") == "lxc" }.sortedBy { it.long("vmid") },
        resources.filter { it.str("type") == "storage" }.sortedWith(compareBy({ it.str("storage") }, { it.str("node") })),
        tasks.filter { it.long("starttime") >= since && it.failed }.sortedByDescending { it.long("starttime") },
        tasks.filter { it.opt("endtime") == null }.sortedByDescending { it.long("starttime") },
    )
}

/** Over, and not well. */
val JsonObject.failed: Boolean
    get() = opt("endtime") != null && str("status").let { it.isNotEmpty() && it != "OK" && !it.startsWith("WARNINGS") }

/** A node tells the others how it is reached only by its name; its own list of addresses is kept for failover. */
private fun Shell.learn(api: Api) {
    val server = server ?: return
    val status = api.get("cluster/status").list.filter { it.str("type") == "node" }
    if (status.size < 2) return
    // a proxy in front of the cluster has a port of its own, which the nodes do not listen on
    val port = api.address.port.takeIf { it != 443 } ?: server.product.port
    val nodes = status.mapNotNull { node -> node.opt("ip")?.let { at.linuxio.pylon.data.Node(it, port) } }
    if (nodes == server.nodes) return
    // each node signs with its own certificate; the one that is asked, and trusted, says which
    val prints = if (server.pins.isEmpty()) emptyList() else status.flatMap { node ->
        runCatching { api.get("nodes/${node.str("name")}/certificates/info").list.filter { it.str("filename") == "pve-ssl.pem" || it.str("filename") == "pveproxy-ssl.pem" }.map { it.str("fingerprint").uppercase() } }.getOrDefault(emptyList())
    }
    app.store.change(server.id) { it.copy(nodes = nodes, pins = (it.pins + prints).distinct()) }
    api.addresses = app.store.settings.value.servers.first { it.id == server.id }.addresses
}

@Composable
fun Overview() {
    val shell = shell
    val loaded = load("cluster", every = 8000) { api ->
        cluster(api).also { if (it.name != null) runCatching { shell.learn(api) } }
    }
    Screen(shell.server?.name.orEmpty(), loaded, main = true) { cluster ->
        val offline = cluster.nodes.filter { it.str("status") != "online" }
        val up = cluster.guests.count { it.str("status") == "running" }
        if (!cluster.quorate) item { Box(Modifier.padding(horizontal = Sizes.edge)) { Notice("The cluster has no quorum: nothing can be changed until enough nodes are back.", danger = true) } }
        item {
            Row(Modifier.padding(horizontal = Sizes.edge), Arrangement.spacedBy(10.dp)) {
                Figure(
                    "$up", "of ${plural(cluster.guests.count { !it.bool("template") }, "guest")} running",
                    Modifier.weight(1f), strong = offline.isEmpty(),
                ) { shell.nav.choose(Tab.GUESTS) }
                Figure(
                    "${cluster.nodes.size - offline.size}/${cluster.nodes.size}",
                    if (cluster.name != null) "nodes of ${cluster.name} online" else "node online",
                    Modifier.weight(1f), strong = offline.isNotEmpty(), bad = offline.isNotEmpty(),
                ) { shell.nav.choose(Tab.NODES) }
            }
        }
        item { Quick(cluster) }
        item {
            Card(Modifier.padding(horizontal = Sizes.edge), title = "Load") {
                val online = cluster.nodes - offline.toSet()
                val cores = online.sumOf { it.long("maxcpu") }
                val busy = online.sumOf { (it.num("cpu") ?: 0.0) * it.long("maxcpu") }
                val mem = online.sumOf { it.long("mem") }
                val most = online.sumOf { it.long("maxmem") }
                Meter("Processor", "${percent(if (cores > 0) busy / cores else 0.0)} of ${plural(cores.toInt(), "core")}", if (cores > 0) (busy / cores).toFloat() else 0f)
                Meter("Memory", usage(mem, most), share(mem, most))
                // a shared storage is listed once by every node, but is there once
                val stores = cluster.storages.filter { it.str("status") == "available" }.distinctBy { if (it.bool("shared")) it.str("storage") else it.str("id") }
                val used = stores.sumOf { it.long("disk") }
                val room = stores.sumOf { it.long("maxdisk") }
                Meter("Storage", usage(used, room), share(used, room))
            }
        }
        item { shell.server?.let { server -> Busiest(cluster.guests.filter { it.str("status") == "running" }.map { server to it }) } }
        if (cluster.nodes.size > offline.size) item { History(clusterSource((cluster.nodes - offline.toSet()).map { it.str("node") }), clusterGraphs) }
        if (cluster.running.isNotEmpty()) {
            item { Section("Running now") }
            items(cluster.running.take(5).map { shell.taskItem(it) })
        }
        if (cluster.failed.isNotEmpty()) {
            item { Section("Failed in the last day") }
            items(cluster.failed.take(5).map { shell.taskItem(it) })
        }
        if (offline.isNotEmpty()) {
            item { Section("Offline") }
            items(offline.map { shell.nodeItem(it) })
        }
    }
}

/** A large number with what it counts. The one card of a page that stands out is [strong]. */
@Composable
fun Figure(number: String, word: String, modifier: Modifier = Modifier, strong: Boolean = false, bad: Boolean = false, onClick: () -> Unit) {
    val ground = if (bad) look.dangerBg else if (strong) look.header else look.surface
    val ink = if (bad) look.danger else if (strong) Color.White else look.text
    Column(modifier.tap(Shapes.round, ground, onTap = onClick).semantics { contentDescription = "$number $word" }.padding(Sizes.pad)) {
        Text(number, color = ink, style = Type.figure, maxLines = 1)
        Text(word, color = if (bad || strong) ink else look.muted, style = Type.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Quick(cluster: Cluster) {
    val shell = shell
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = Sizes.edge), Arrangement.SpaceEvenly, Arrangement.spacedBy(8.dp), maxItemsInEachRow = 4) {
        Shortcut(Icons.Disk, "Storage") { shell.storages() }
        Shortcut(Icons.Backup, "Backup jobs") { shell.backupJobs() }
        Shortcut(Icons.Pulse, "High availability") { shell.ha() }
        Shortcut(Icons.Shield, "Firewall") { shell.firewall("cluster/firewall", "Datacenter firewall") }
        Shortcut(Icons.Copy, "Replication") { shell.replication() }
        Shortcut(Icons.Users, "Users") { shell.users() }
        Shortcut(Icons.Folder, "Pools") { shell.pools() }
        Shortcut(Icons.Doc, "Cluster log") { shell.clusterLog() }
        if (cluster.storages.any { it.str("plugintype") == "rbd" || it.str("plugintype") == "cephfs" }) Shortcut(Icons.Disc, "Ceph") { shell.ceph() }
    }
}

@Composable
fun Shortcut(icon: ImageVector, label: String, onClick: () -> Unit) = Column(
    Modifier.widthIn(min = 80.dp, max = 92.dp).tap(Shapes.radius, onTap = onClick).semantics { contentDescription = label }.padding(vertical = 4.dp),
    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
) {
    Box(Modifier.size(56.dp).background(look.accentSoft, RoundedCornerShape(18.dp)), Alignment.Center) { Pic(icon, look.accentText) }
    Text(label, color = look.text, style = Type.tag, textAlign = TextAlign.Center, maxLines = 2)
}
