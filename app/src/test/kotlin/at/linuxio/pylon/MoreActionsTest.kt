package at.linuxio.pylon

import androidx.compose.ui.test.*
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.pylon.api.*
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.part
import at.linuxio.pylon.ui.*
import at.linuxio.pylon.ui.Tab
import at.linuxio.pylon.ui.editBackupJob
import at.linuxio.pylon.ui.ha
import at.linuxio.pylon.ui.options
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Like [ActionsTest], with things of its own (guests from 320 on), so that both can run at the same time. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = TestApp::class)
class MoreActionsTest : Live() {
    private val vm = Guest("pve1", "qemu", 320, "cloudy")
    private val at = "nodes/pve1/qemu/320"

    private fun quietly(run: () -> Unit) { runCatching(run) }

    private fun clean() {
        val api = api()
        quietly { for (rule in rows("$at/firewall/rules").sortedByDescending { it.long("pos") }) api.delete("$at/firewall/rules/${rule.long("pos")}") }
        quietly { api.delete(at, "purge" to true) }
        quietly { for (rule in rows("cluster/firewall/groups/tried").sortedByDescending { it.long("pos") }) api.delete("cluster/firewall/groups/tried/${rule.long("pos")}") }
        quietly { api.delete("cluster/firewall/groups/tried") }
        quietly { api.delete("cluster/firewall/ipset/office", "force" to true) }
        quietly { api.delete("cluster/firewall/aliases/printer") }
        quietly { api.delete("cluster/ha/rules/tried") }
        quietly { api.delete("cluster/ha/resources/vm:320") }
        quietly { rows("cluster/backup").filter { it.str("comment") == "tried" }.forEach { api.delete("cluster/backup/${it.str("id")}") } }
        quietly { api.delete("pools", "poolid" to "tried") }
        for (name in listOf("tried-dir", "tried-pbs")) quietly { api.delete("storage/$name") }
        rule.waitUntil(60_000) { rows("cluster/resources", "type" to "vm").none { it.long("vmid") == 320L } }
    }

    private fun add(what: String) { rule.onNodeWithContentDescription(what).performClick(); rule.loaded() }
    private fun more(what: String) { rule.onNodeWithContentDescription("More").performClick(); sheet(what); rule.loaded() }

    @Test fun virtualEnvironment() {
        start()
        add(8106, "Lab", false)
        clean()
        api().post("nodes/pve1/qemu", "vmid" to 320, "name" to "cloudy", "memory" to 128, "net0" to "virtio,bridge=vmbr0", "agent" to 1)
        rule.waitUntil(60_000) { runCatching { one("$at/config").str("name") == "cloudy" }.getOrDefault(false) }

        step("cloud-init") {
            open { cloudInit(vm) }; rule.tap("There is no drive"); rule.loaded(); pick("Storage", "local"); submit("Add")
            check("cloudinit" in one("$at/config").str("ide2"))
            val keys = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIJ1S4rZ6m5yZpQkq3o8b9Jb1xv1xq8m4bJ8u0w7c2k9T jane+phone@home\nssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIKn0QmRr5yZpQkq3o8b9Jb1xv1xq8m4bJ8u0w7c2k9Ta two"
            open { cloudInit(vm) }; rule.tap("User"); rule.loaded()
            type("User", "jane"); type("Password", "secret-123"); type("SSH public keys", keys); type("DNS servers", "10.20.0.1")
            type("Addresses of net0", "ip=10.20.0.40/24,gw=10.20.0.1"); submit("Save")
            val config = one("$at/config")
            check(java.net.URLDecoder.decode(config.str("sshkeys"), "UTF-8").trim() == keys) { config.str("sshkeys") }
            check(config.str("ciuser") == "jane" && "cipassword" in config && config.str("ipconfig0") == "ip=10.20.0.40/24,gw=10.20.0.1") { "$config" }
            check(rule.shows("jane+phone@home")) { "the key is not named" }
            rule.picture("m01-cloud-init")
            rule.tap("User"); rule.loaded(); type("User", ""); type("DNS servers", ""); submit("Save")
            val now = one("$at/config")
            check("ciuser" !in now && "nameserver" !in now && "cipassword" in now && "sshkeys" in now) { "$now" }
            open { cloudInit(vm) }; more("Write the drive anew"); done()
        }
        step("a guest that no job backs up") {
            // the lab's own job takes all guests
            val job = rows("cluster/backup").first { it.str("comment") == "Nightly" }.str("id")
            api().put("cluster/backup/$job", "exclude" to 320)
            open { backupJobs() }
            api().put("cluster/backup/$job", "delete" to "exclude")
            check(rule.shows("Not backed up") && rule.shows("cloudy")) { "not named" }
            rule.picture("m02-backup-jobs")
        }
        step("security group") {
            open { firewall("cluster/firewall", "Datacenter firewall") }; more("Security groups")
            add("Add a group"); type("Name", "tried"); submit("Add")
            rule.tap("tried"); rule.loaded()
            add("Add a rule"); type("Macro", "SSH"); submit("Save")
            check(rows("cluster/firewall/groups/tried").single().str("macro") == "SSH")
            row("IN · ACCEPT · SSH", "Change"); rule.loaded(); type("Comment", "from anywhere"); submit("Save")
            check(rows("cluster/firewall/groups/tried").single().str("comment").trim() == "from anywhere")
            open { firewall("$at/firewall", "Firewall") }; more("Insert a security group"); pick("Group", "tried"); submit("Insert")
            check(rows("$at/firewall/rules").single().let { it.str("type") == "group" && it.str("action") == "tried" })
            row("Group tried", "Delete"); yes(); done()
            open { firewall("cluster/firewall", "Datacenter firewall") }; more("Security groups"); row("tried", "Rules"); rule.loaded()
            row("IN · ACCEPT · SSH", "Delete"); yes(); done()
            rule.runOnIdle { shell.nav.back() }; rule.loaded()
            row("tried", "Delete"); yes(); done()
            check(rows("cluster/firewall/groups").none { it.str("group") == "tried" })
        }
        step("IP set and alias") {
            open { firewall("cluster/firewall", "Datacenter firewall") }; more("IP sets")
            add("Add a set"); type("Name", "office"); submit("Add")
            rule.tap("office"); rule.loaded()
            add("Add an address"); type("Address or network", "10.20.0.0/24"); submit("Add")
            add("Add an address"); type("Address or network", "10.20.0.9"); toggle("Leave it out"); submit("Add")
            check(rows("cluster/firewall/ipset/office").map { it.str("cidr") to it.bool("nomatch") }.toSet() == setOf("10.20.0.0/24" to false, "10.20.0.9" to true))
            row("10.20.0.0/24", "Remove"); yes(); done()
            check(rows("cluster/firewall/ipset/office").size == 1)
            rule.runOnIdle { shell.nav.back() }; rule.loaded(); row("office", "Delete"); yes(); done()
            open { firewall("cluster/firewall", "Datacenter firewall") }; more("Aliases")
            add("Add an alias"); type("Name", "printer"); type("Address or network", "10.20.0.9"); submit("Save")
            row("printer", "Change"); rule.loaded(); type("Address or network", "10.20.0.8"); submit("Save")
            check(rows("cluster/firewall/aliases").single { it.str("name") == "printer" }.str("cidr").startsWith("10.20.0.8"))
            row("printer", "Delete"); yes(); done()
            check(rows("cluster/firewall/aliases").none { it.str("name") == "printer" })
        }
        step("order, source port and log of rules") {
            val path = "$at/firewall"
            fun order() = rows("$path/rules").map { it.str("macro") }
            for (macro in listOf("SSH", "Ping", "HTTP").reversed()) api().post("$path/rules", "type" to "in", "action" to "ACCEPT", "macro" to macro)
            check(order() == listOf("SSH", "Ping", "HTTP")) { "${order()}" }
            open { firewall(path, "Firewall") }
            row("IN · ACCEPT · HTTP", "Move up"); done(); check(order() == listOf("SSH", "HTTP", "Ping")) { "up: ${order()}" }
            row("IN · ACCEPT · SSH", "Move down"); done(); check(order() == listOf("HTTP", "SSH", "Ping")) { "down: ${order()}" }
            add("Add a rule"); type("Protocol", "udp"); type("Source port", "53"); submit("Save")
            check(rows("$path/rules").first().let { it.str("sport") == "53" && it.str("proto") == "udp" })
            open { firewall(path, "Firewall") }; more("Log")
            check(!rule.shows("Try again")) { "the log cannot be read" }
            for (rule in rows("$path/rules").sortedByDescending { it.long("pos") }) api().delete("$path/rules/${rule.long("pos")}")
        }
        step("high availability rules") {
            api().post("cluster/ha/resources", "sid" to "vm:320", "state" to "ignored")
            fun now() = rows("cluster/ha/rules").single { it.str("rule") == "tried" }
            open { ha() }; more("Rules"); add("Add"); sheet("Prefer nodes"); rule.loaded()
            type("Name", "tried"); type("Guests", "vm:320"); type("Nodes", "pve1:2, pve2"); toggle("Nowhere else"); type("Comment", "close by"); submit("Save")
            now().let { check(it.str("type") == "node-affinity" && it.bool("strict") && it.str("resources") == "vm:320" && "pve1:2" in it.str("nodes") && "pve2" in it.str("nodes")) { "$it" } }
            check(rule.shows("only on pve1:2")) { "it is not told" }
            rule.picture("m03-ha-rules")
            row("tried", "Change"); rule.loaded(); toggle("Nowhere else"); type("Comment", ""); submit("Save")
            now().let { check(!it.bool("strict") && "comment" !in it) { "$it" } }
            row("tried", "Turn off"); done(); check(now().bool("disable"))
            row("tried", "Turn on"); done(); check(!now().bool("disable"))
            row("tried", "Delete"); yes(); done(); check(rows("cluster/ha/rules").none { it.str("rule") == "tried" })
            api().delete("cluster/ha/resources/vm:320")
        }
        step("a backup job for a pool") {
            api().post("pools", "poolid" to "tried")
            fun job() = rows("cluster/backup").single { it.str("comment") == "tried" }
            open { editBackupJob(null) }; pick("Storage", "local"); pick("Guests", "Those of a pool"); pick("Pool", "tried"); type("Comment", "tried"); toggle("On"); submit("Save")
            check(job().let { it.str("pool") == "tried" && "vmid" !in it && !it.bool("all") }) { "${job()}" }
            val old = job()
            open { editBackupJob(old) }; type("Schedule", "22:30"); submit("Save")
            check(job().let { it.str("pool") == "tried" && it.str("schedule") == "22:30" }) { "the pool was lost: ${job()}" }
            val now = job()
            open { editBackupJob(now) }; pick("Guests", "Chosen ones"); type("Their IDs", "320"); submit("Save")
            check(job().let { "pool" !in it && it.str("vmid") == "320" }) { "${job()}" }
            api().delete("cluster/backup/${job().str("id")}"); api().delete("pools", "poolid" to "tried")
        }
        step("only the guests that are shown") {
            rule.runOnIdle { shell.nav.choose(Tab.GUESTS) }; rule.loaded()
            rule.onNode(hasSetTextAction() and hasContentDescription("Search name, ID or tag")).performTextReplacement("cloudy"); rule.loaded()
            rule.onNodeWithContentDescription("Actions for several").performClick(); rule.waitForIdle()
            check(shell.menu?.title == "For the 1 guest shown") { "${shell.menu?.title}" }
            val others = rows("cluster/resources", "type" to "vm").filter { it.long("vmid") != 320L }.associate { it.str("vmid") to rows("${it.str("node").let { n -> "nodes/$n" }}/${it.str("type")}/${it.str("vmid")}/snapshot").size }
            sheet("Take a snapshot of each"); yes("tried"); done()
            rule.waitUntil(120_000) { rows("$at/snapshot").any { it.str("name") == "tried" } && "lock" !in one("$at/config") }
            check(others == rows("cluster/resources", "type" to "vm").filter { it.long("vmid") != 320L }.associate { it.str("vmid") to rows("nodes/${it.str("node")}/${it.str("type")}/${it.str("vmid")}/snapshot").size }) { "others were touched" }
            rule.onNodeWithContentDescription("Actions for several").performClick(); sheet("Back up"); rule.loaded()
            // an earlier run has backed it up too
            fun backedUp() = rows("cluster/tasks").filter { it.str("type") == "vzdump" && it.str("id") == "320" && it.str("status") == "OK" }.map { it.str("upid") }.toSet()
            val before = backedUp()
            submit("Back up")
            rule.waitUntil(300_000) { (backedUp() - before).isNotEmpty() && "lock" !in one("$at/config") }
            api().delete("$at/snapshot/tried"); rule.waitUntil(120_000) { rows("$at/snapshot").none { it.str("name") == "tried" } }
            for (one in rows("nodes/pve1/storage/local/content", "content" to "backup", "vmid" to 320)) quietly { api().delete("nodes/pve1/storage/local/content/${part(one.str("volid"))}") }
        }
        step("emptied options go away") {
            api().put("$at/config", "startup" to "order=2")
            open { options(vm) }
            rule.onAllNodes(hasText("Start order")).onFirst().performScrollTo().performClick(); yes(""); done()
            check("startup" !in one("$at/config")) { "${one("$at/config")}" }
        }
        step("add storages") {
            open { storages() }; add("Add a storage")
            type("Name", "tried-dir"); type("Folder", "/var/lib/tried"); submit("Add")
            check(rows("storage").single { it.str("storage") == "tried-dir" }.str("path") == "/var/lib/tried")
            val pbs = rows("storage").first { it.str("type") == "pbs" && it.str("storage") != "tried-pbs" }
            open { storages() }; add("Add a storage")
            pick("Kind", "Proxmox Backup Server"); type("Name", "tried-pbs"); type("Server", pbs.str("server")); type("Datastore", pbs.str("datastore"))
            type("User", pbs.str("username")); type("Password", "pylon-lab"); type("Fingerprint", pbs.str("fingerprint")); type("Only on these nodes", "pve1"); submit("Add")
            check(rows("storage").single { it.str("storage") == "tried-pbs" }.let { it.str("content") == "backup" && it.str("nodes") == "pve1" })
            rule.waitUntil(60_000) { rows("nodes/pve1/storage", "storage" to "tried-pbs").singleOrNull()?.bool("active") == true }
            for (name in listOf("tried-dir", "tried-pbs")) { open { storages() }; more("Storage configuration"); row(name, "Remove from the configuration"); yes(); done() }
            check(rows("storage").none { it.str("storage").startsWith("tried") })
        }
        step("a storage that is too full is told") {
            app.store.change { it.copy(full = 1) }
            check(health(app, shell.server!!).troubles.values.any { "local on pve1" in it && "% full" in it }) { "${health(app, shell.server!!).troubles}" }
            app.store.change { it.copy(full = 101) }
            check(health(app, shell.server!!).troubles.values.none { "% full" in it })
            app.store.change { it.copy(full = 90) }
        }
        step("take away what was made") { clean() }
        none()
    }

    @Test fun backupServer() {
        start()
        add(8207, "Vault", true)
        quietly { api().delete("config/remote/tried") }
        step("a remote") {
            val print = rows("nodes/localhost/certificates/info").first().str("fingerprint")
            val list: () -> Unit = { open { remotes() } }
            list(); add("Add a remote")
            type("Name", "tried"); type("Address", "127.0.0.1"); type("User or token", "root@pam"); type("Password or secret", "pylon-lab"); type("Fingerprint", print); submit("Save")
            row("tried", "Datastores there"); rule.loaded()
            check(rule.shows("backups")) { "it does not say what it has" }
            list(); row("tried", "Change"); rule.loaded(); type("Comment", "itself"); type("Port", "8007"); submit("Save")
            check(rows("config/remote").single { it.str("name") == "tried" }.let { it.str("comment") == "itself" && it.str("port") == "8007" })
            row("tried", "Datastores there"); rule.loaded()
            check(rule.shows("backups")) { "the password was lost by the change" }
            list(); row("tried", "Delete"); yes(); done()
            check(rows("config/remote").none { it.str("name") == "tried" })
        }
        none()
    }
}
