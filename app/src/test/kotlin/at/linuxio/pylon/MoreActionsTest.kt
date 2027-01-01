package at.linuxio.pylon

import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.pylon.api.*
import at.linuxio.pylon.ui.*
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
