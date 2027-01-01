package at.linuxio.pylon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.linuxio.pylon.api.Api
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
import kotlinx.serialization.json.JsonObject

fun Shell.openGuest(guest: Guest) = go("guest/${guest.type}/${guest.vmid}") { GuestPage(guest) }

private class Now(val guest: Guest, val status: JsonObject, val config: JsonObject, val addresses: List<String>, val ha: JsonObject?)

/** A guest moves between nodes; it is looked for where it is now. */
private fun find(api: Api, guest: Guest): Guest = api.get("cluster/resources", "type" to "vm").list
    .firstOrNull { it.long("vmid") == guest.vmid }?.let(::guestOf) ?: guest

private fun addresses(api: Api, guest: Guest): List<String> = runCatching {
    val found = if (guest.vm) api.get("${guest.path}/agent/network-get-interfaces").obj.children("result").flatMap { it.children("ip-addresses").map { a -> a.str("ip-address") } }
    else api.get("${guest.path}/interfaces").list.flatMap { listOfNotNull(it.opt("inet")?.substringBefore('/'), it.opt("inet6")?.substringBefore('/')) }
    found.filter { it != "127.0.0.1" && it != "::1" && !it.startsWith("fe80") }.distinct()
}.getOrDefault(emptyList())

/** Whether the machine is said to have the guest agent in it. */
private fun agent(config: JsonObject) = config.str("agent").let { it.startsWith("1") || "enabled=1" in it }

/** What the guest agent tells about the system in the machine. */
private fun Shell.inside(guest: Guest) = list(
    "Inside ${guest.label}", "inside/${guest.vmid}", "The guest agent says nothing. Is qemu-guest-agent installed and running in the machine?",
    bulk = listOf(
        Act("Free unused blocks (fstrim)", Icons.Disk, "Gives space that was deleted in the machine back to the storage") { act("Trimming ${guest.label}") { it.post("${guest.path}/agent/fstrim"); null } },
    ),
) { api ->
    fun ask(what: String) = runCatching { api.get("${guest.path}/agent/$what").obj["result"] }.getOrNull()
    val os = ask("get-osinfo").obj
    val host = ask("get-host-name").obj
    listOfNotNull(
        os.opt("pretty-name")?.let { Item(it, words(os.opt("kernel-release")?.let { k -> "kernel $k" }, os.opt("machine")), Icons.Info, group = "System") },
        host.opt("host-name")?.let { Item(it, "Its name for itself", Icons.Monitor, group = "System") },
    ) + ask("get-fsinfo").list.filter { it.long("total-bytes") > 0 }.map {
        val used = it.long("used-bytes")
        val total = it.long("total-bytes")
        Item(it.str("mountpoint"), words(it.opt("type"), usage(used, total)), Icons.Disk, share = share(used, total), group = "File systems")
    } + ask("get-users").list.map { Item(it.str("user"), "since ${moment(it.long("login-time"))}", Icons.Users, group = "Signed in") }
}

@Composable
fun GuestPage(was: Guest) {
    val shell = shell
    val loaded = load("guest/${was.vmid}", every = 4000) { api ->
        val guest = find(api, was)
        val status = api.get("${guest.path}/status/current").obj
        val config = api.get("${guest.path}/config").obj
        val running = status.str("status") == "running"
        Now(
            guest, status, config, if (running && (!guest.vm || agent(config))) addresses(api, guest) else emptyList(),
            status.child("ha").takeIf { it.bool("managed") },
        )
    }
    val now = loaded.value
    val guest = now?.guest ?: was
    val state = now?.status?.let { it.opt("qmpstatus") ?: it.str("status") }.orEmpty()
    val template = now?.config?.bool("template") == true
    Screen(
        "${guest.vmid} ${guest.name}", loaded,
        actions = { IconButton(Icons.More, "All actions") { now?.let { shell.menu(guest.label, shell.all(it.guest, state, template, it.ha != null)) } } },
        bottom = if (template) null else { _ ->
            val power = shell.power(guest, state)
            val tools = listOfNotNull(
                power.firstOrNull { it.label == "Start" || it.label == "Resume" }?.let { Tool(it.icon, it.label, onClick = it.run) },
                power.firstOrNull { it.label == "Shut down" }?.let { Tool(it.icon, it.label, onClick = it.run) },
                power.firstOrNull { it.label == "Reboot" }?.let { Tool(it.icon, it.label, onClick = it.run) },
                power.firstOrNull { it.label == "Stop" }?.let { Tool(it.icon, it.label, onClick = it.run) },
                Tool(Icons.Terminal, "Console") { shell.console(guest) },
            )
            ToolBar(tools.takeLast(4))
        },
    ) { g ->
        val running = g.status.str("status") == "running"
        item {
            Card(Modifier.padding(horizontal = Sizes.edge)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    IconTile(if (guest.vm) Icons.Monitor else Icons.Cube, tint = tone(state).ink)
                    androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                        Text(if (template) "Template" else state.replaceFirstChar { it.uppercase() }, style = Type.row)
                        Muted(words(if (guest.vm) "Virtual machine" else "Container", "on ${guest.node}", if (running) "up ${span(g.status.long("uptime"))}" else null))
                    }
                }
                g.status.opt("lock")?.let { lock ->
                    Notice("Locked: $lock. Most actions wait until that is over.", title = null)
                }
                if (running) {
                    val cpu = g.status.num("cpu") ?: 0.0
                    Meter("Processor", "${percent(cpu)} of ${plural(g.status.long("cpus").toInt(), "core")}", cpu.toFloat())
                    Meter("Memory", usage(g.status.long("mem"), g.status.long("maxmem")), share(g.status.long("mem"), g.status.long("maxmem")))
                }
                if (!guest.vm) Meter("Root disk", usage(g.status.long("disk"), g.status.long("maxdisk")), share(g.status.long("disk"), g.status.long("maxdisk")))
                if (g.addresses.isNotEmpty()) Fact("Addresses", g.addresses.joinToString("\n"))
                if (g.ha != null) Fact("High availability", words(g.ha.opt("state"), g.ha.opt("group")).ifEmpty { "managed" })
                g.config.opt("description")?.let { Fact("Notes", it.trim()) }
                g.config.opt("tags")?.let { Fact("Tags", it.replace(";", ", ")) }
            }
        }
        item {
            Card(Modifier.padding(horizontal = Sizes.edge), spacing = 0.dp) {
                NavRow("Hardware", words(plural(g.config.long("cores").coerceAtLeast(1).toInt(), "core"), "${g.config.long("memory").takeIf { it > 0 } ?: 512} MiB"), Icons.Cpu) { shell.hardware(guest) }
                NavRow("Options", words(g.config.opt("ostype"), if (g.config.bool("onboot")) "starts with the node" else null), Icons.Gear) { shell.options(guest) }
                if (!template) NavRow("Snapshots", "Moments to return to", Icons.Camera2) { shell.snapshots(guest) }
                NavRow("Backups", "Back up now and restore", Icons.Backup) { shell.backups(guest) }
                if (guest.vm && agent(g.config) && running) NavRow("Inside", "System, file systems and who is signed in", Icons.Info) { shell.inside(guest) }
                NavRow("Firewall", "Rules of this guest", Icons.Shield) { shell.firewall("${guest.path}/firewall", "Firewall of ${guest.label}") }
                NavRow("Task history", "What was done with it", Icons.List) {
                    shell.list("Tasks of ${guest.label}", "tasks/${guest.vmid}", "Nothing was done with it yet.") { api ->
                        api.get("nodes/${guest.node}/tasks", "vmid" to guest.vmid, "limit" to 100).list.map { shell.taskItem(it, guest.node) }
                    }
                }
            }
        }
        if (!template) item { History(guestSource(guest), guestGraphs(guest)) }
    }
}

/** Everything that can be done with a guest. */
private fun Shell.all(guest: Guest, state: String, template: Boolean, managed: Boolean): List<Act> {
    val name = guest.label
    return (if (template) emptyList() else power(guest, state)) + listOfNotNull(
        Act("Migrate", Icons.Move, "To another node") { migrate(guest, state == "running") },
        Act("Clone", Icons.Copy) { clone(guest, template) },
        Act("Back up now", Icons.Backup) { backupNow(guest.node, guest.vmid, name) },
        Act("Take a snapshot", Icons.Camera2) { takeSnapshot(guest) }.takeIf { !template },
        Act("Manage by high availability", Icons.Pulse) { addToHa("${if (guest.vm) "vm" else "ct"}:${guest.vmid}") }.takeIf { !managed && !template },
        Act("Remove from high availability", Icons.Pulse) {
            act("Removing $name from high availability") { it.delete("cluster/ha/resources/${part("${if (guest.vm) "vm" else "ct"}:${guest.vmid}")}"); null }
        }.takeIf { managed },
        Act("Make a template", Icons.Doc, "Cannot be started any more", danger = true) {
            confirm("Make $name a template?", "A template cannot be started and cannot be turned back. New guests are cloned from it.", "Make template") {
                act("Making $name a template") { it.post("${guest.path}/template") }
            }
        }.takeIf { !template && state == "stopped" },
        Act("Delete", Icons.Trash, "With all of its disks", danger = true) {
            confirm("Delete ${guest.vmid} ${guest.name}?", "Its configuration and disks are destroyed. This cannot be undone. Backups stay.", "Delete", must = "${guest.vmid}") {
                val spot = nav.top
                act("Deleting $name", then = { nav.leave(spot) }) { it.delete(guest.path, "purge" to true, "destroy-unreferenced-disks" to true) }
            }
        }.takeIf { state == "stopped" },
    )
}
