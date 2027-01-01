package at.linuxio.pylon

import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.pylon.api.*
import at.linuxio.pylon.ui.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** What the app can do, done: through its own menus and forms, against the nodes of scripts/lab. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = TestApp::class)
class ActionsTest : Live() {
    private val ct = Guest("pve1", "lxc", 300, "made")
    private val copy = Guest("pve1", "lxc", 302, "made-copy")
    private val vm = Guest("pve1", "qemu", 310, "machine")

    private fun exists(id: Int) = rows("cluster/resources", "type" to "vm").any { it.long("vmid") == id.toLong() }

    /** What an earlier run may have left behind. */
    private fun clean() {
        fun quietly(run: () -> Unit) { runCatching(run) }
        val api = api()
        fun finish(answer: Any?) {
            val upid = (answer as? kotlinx.serialization.json.JsonElement)?.text?.takeIf { it.startsWith("UPID:") } ?: return
            while (api.get("nodes/${upid.split(':')[1]}/tasks/${part(upid)}/status").obj.str("status") != "stopped") Thread.sleep(500)
        }
        quietly { api.delete("cluster/ha/resources/${part("ct:300")}") }
        for (guest in rows("cluster/resources", "type" to "vm").filter { it.long("vmid") >= 300 }) {
            val path = "nodes/${guest.str("node")}/${guest.str("type")}/${guest.long("vmid")}"
            quietly { finish(api.post("$path/status/stop")) }
            quietly { finish(api.delete(path, "purge" to true)) }
        }
        quietly { api.delete("pools", "poolid" to "tried", "vms" to "300") }
        quietly { api.put("pools", "poolid" to "tried", "vms" to "300", "delete" to 1) }
        quietly { api.delete("pools", "poolid" to "tried") }
        quietly { api.delete("access/users/${part("tried@pve")}") }
        for (job in rows("cluster/backup").filter { it.str("comment").startsWith("tried") }) quietly { api.delete("cluster/backup/${job.str("id")}") }
        quietly { api.delete("nodes/pve1/network") }
        if (rows("nodes/pve1/network").any { it.str("iface") == "vmbr7" }) {
            quietly { api.delete("nodes/pve1/network/vmbr7") }
            quietly { finish(api.put("nodes/pve1/network")) }
        }
        for (file in rows("nodes/pve1/storage/pbs/content", "content" to "backup").filter { it.long("vmid") >= 300 }) {
            val at = "nodes/pve1/storage/pbs/content/${part(file.str("volid"))}"
            quietly { api.put(at, "protected" to false) }
            quietly { finish(api.delete(at)) }
        }
    }

    @Test fun virtualEnvironment() {
        start()
        add(8106, "Lab", false)
        clean()

        step("create a container") {
            open { addSomething() }; sheet("Container"); rule.loaded()
            type("ID", "300"); type("Hostname", "made"); pick("Template", "alpine"); type("Root password", "secret-123")
            pick("Disk on", "local"); type("Disk size in GiB", "1"); type("Memory in MiB", "128"); type("Swap in MiB", "0")
            type("IPv4", "10.20.0.30/24"); type("Gateway", "10.20.0.1"); toggle("Start now")
            submit("Create")
            check(exists(300)) { "not there" }
        }
        step("start") { open { openGuest(ct) }; rule.tap("Start"); done(); check(guestStatus("pve1", "lxc", 300) == "running") }
        step("shut down or stop") {
            open { openGuest(ct) }; rule.tap("Stop"); yes(); done()
            check(guestStatus("pve1", "lxc", 300) == "stopped")
        }
        step("change memory") {
            open { hardware(ct) }; rule.tap("Memory"); yes("160"); done()
            check(one("nodes/pve1/lxc/300/config").long("memory") == 160L)
        }
        step("add a mount point") {
            open { hardware(ct) }; rule.tap("Actions for rootfs"); rule.runOnIdle { shell.menu = null }
            rule.onNodeWithContentDescription("Add").performClick(); sheet("Add a disk"); rule.loaded()
            pick("Storage", "local"); type("Size in GiB", "1"); submit("Add")
            check("mp0" in one("nodes/pve1/lxc/300/config"))
        }
        step("make a disk larger") {
            open { hardware(ct) }; row("rootfs", "Make larger"); yes("1"); done()
            check("size=2G" in one("nodes/pve1/lxc/300/config").str("rootfs"))
        }
        step("change the network card") {
            open { hardware(ct) }; row("net0", "Change"); rule.loaded()
            type("VLAN tag", "5"); submit("Save")
            val net = one("nodes/pve1/lxc/300/config").str("net0")
            check("tag=5" in net && "ip=10.20.0.30/24" in net && "name=eth0" in net) { net }
        }
        step("options") {
            open { options(ct) }; rule.tap("Start when the node starts"); done()
            open { options(ct) }; rule.tap("Notes"); yes("made by a test"); done()
            val config = one("nodes/pve1/lxc/300/config")
            check(config.str("onboot") == "1" && config.str("description").trim() == "made by a test") { "$config" }
        }
        step("back up to the Backup Server") {
            open { backupNow("pve1", 300, "made") }; pick("Storage", "pbs"); pick("Mode", "Stop"); submit("Back up")
        }
        step("protect a backup and write its notes") {
            open { backups(ct) }
            val line = rows("nodes/pve1/storage/pbs/content", "content" to "backup", "vmid" to 300).single()
            val title = moment(line.long("ctime"))
            row(title, "Protect"); done()
            row(title, "Edit notes"); yes("kept"); done()
            val now = rows("nodes/pve1/storage/pbs/content", "content" to "backup", "vmid" to 300).single()
            check(now.bool("protected") && now.str("notes").trim() == "kept") { "$now" }
            row(title, "Remove protection"); done()
        }
        step("restore as another") {
            val line = rows("nodes/pve1/storage/pbs/content", "content" to "backup", "vmid" to 300).single()
            open { restore("pve1", line.str("volid"), 300, true) }; type("As ID", "301"); pick("Storage", "local"); toggle("New MAC addresses")
            submit("Restore")
            check(exists(301))
        }
        step("delete the backup") {
            open { backups(ct) }
            val line = rows("nodes/pve1/storage/pbs/content", "content" to "backup", "vmid" to 300).single()
            row(moment(line.long("ctime")), "Delete"); yes(); done()
            check(rows("nodes/pve1/storage/pbs/content", "content" to "backup", "vmid" to 300).isEmpty())
        }
        step("clone") {
            open { clone(ct, false) }; type("ID of the copy", "302"); submit("Clone")
            check(exists(302))
        }
        step("migrate to the other node") {
            open { migrate(copy, false) }; pick("To node", "pve2"); submit("Migrate")
            check(rows("cluster/resources", "type" to "vm").single { it.long("vmid") == 302L }.str("node") == "pve2")
        }
        step("delete a guest") {
            open { openGuest(copy.copy(node = "pve2")) }; rule.onNodeWithContentDescription("All actions").performClick(); sheet("Delete"); yes("302"); done()
            check(!exists(302))
        }
        step("make a template") {
            open { openGuest(Guest("pve1", "lxc", 301, "made")) }; rule.onNodeWithContentDescription("All actions").performClick(); sheet("Make a template"); yes(); done()
            // Proxmox answers before it is done
            rule.waitUntil(60_000) { one("nodes/pve1/lxc/301/config").str("template") == "1" }
        }
        step("create a virtual machine") {
            open { addSomething() }; sheet("Virtual machine"); rule.loaded()
            type("ID", "310"); type("Name", "machine"); type("Cores", "1"); type("Memory in MiB", "128"); pick("Disk on", "local"); type("Disk size in GiB", "1")
            pick("Network bridge", "vmbr0"); toggle("Start now")
            submit("Create")
            check(exists(310))
        }
        step("add a CD drive, a disk and a network card") {
            open { hardware(vm) }; rule.onNodeWithContentDescription("Add").performClick(); sheet("Add a CD drive"); rule.loaded(); submit("Save")
            open { hardware(vm) }; rule.onNodeWithContentDescription("Add").performClick(); sheet("Add a disk"); rule.loaded()
            pick("Storage", "local"); type("Size in GiB", "1"); submit("Add")
            open { hardware(vm) }; rule.onNodeWithContentDescription("Add").performClick(); sheet("Add a network card"); rule.loaded()
            pick("Bridge", "vmbr0"); submit("Save")
            val config = one("nodes/pve1/qemu/310/config")
            check("ide2" in config && "net1" in config && config.keys.count { it.startsWith("scsi") && it != "scsihw" } == 2) { "$config" }
        }
        step("move a disk and remove a card") {
            open { hardware(vm) }; row("net1", "Remove"); yes(); done()
            open { hardware(vm) }; row("scsi0", "Detach"); yes(); done()
            open { hardware(vm) }; row("unused0", "Delete the disk"); yes(); done()
            val config = one("nodes/pve1/qemu/310/config")
            check("net1" !in config && "unused0" !in config && "scsi0" !in config) { "$config" }
        }
        step("start, pause, resume and stop a machine") {
            open { openGuest(vm) }; rule.tap("Start"); done()
            open { openGuest(vm) }; rule.onNodeWithContentDescription("All actions").performClick(); sheet("Pause"); done()
            open { openGuest(vm) }; rule.tap("Resume"); done()
            open { openGuest(vm) }; rule.tap("Stop"); yes(); done()
            check(guestStatus("pve1", "qemu", 310) == "stopped")
        }
        step("roll back a snapshot") {
            open { takeSnapshot(vm) }; type("Name", "before"); submit("Take snapshot")
            open { snapshots(vm) }; row("before", "Roll back to it"); yes(); done()
            open { snapshots(vm) }; row("before", "Delete"); yes(); done()
        }
        step("high availability") {
            open { addToHa("ct:300") }; pick("Wanted state", "Stopped"); submit("Add")
            check(rows("cluster/ha/resources").any { it.str("sid") == "ct:300" })
            open { ha() }; row("ct:300", "Ignore"); done()
            open { ha() }; row("ct:300", "Remove from high availability"); yes(); done()
            check(rows("cluster/ha/resources").none { it.str("sid") == "ct:300" })
        }
        step("backup job") {
            open { editBackupJob(null) }; pick("Storage", "pbs"); type("Schedule", "03:00"); type("Their IDs", "300"); type("Keep", "keep-last=2"); type("Comment", "tried job")
            submit("Save")
            open { backupJobs() }; row("tried job", "Change"); rule.loaded(); type("Schedule", "04:00"); pick("Guests", "All"); submit("Save")
            val job = rows("cluster/backup").single { it.str("comment") == "tried job" }
            check(job.str("schedule") == "04:00" && job.str("all") == "1") { "$job" }
            open { backupJobs() }; row("tried job", "Turn off"); done()
            open { backupJobs() }; row("tried job", "Delete"); yes(); done()
            check(rows("cluster/backup").none { it.str("comment") == "tried job" })
        }
        step("firewall rule") {
            val path = "nodes/pve1/lxc/300/firewall"
            open { firewall(path, "Firewall") }; rule.onNodeWithContentDescription("Add a rule").performClick(); rule.loaded()
            type("Protocol", "tcp"); type("Destination port", "22"); type("Comment", "ssh"); submit("Save")
            check(rows("$path/rules").single().str("dport") == "22")
            open { firewall(path, "Firewall") }; row("IN · ACCEPT", "Change"); rule.loaded(); type("Destination port", ""); type("Protocol", ""); type("Macro", "SSH"); submit("Save")
            check(rows("$path/rules").single().let { it.str("macro") == "SSH" && it.opt("dport") == null }) { "${rows("$path/rules")}" }
            open { firewall(path, "Firewall") }; row("IN · ACCEPT · SSH", "Turn off"); done()
            open { firewall(path, "Firewall") }; row("IN · ACCEPT · SSH", "Delete"); yes(); done()
            check(rows("$path/rules").isEmpty())
        }
        step("firewall settings") {
            open { firewall("nodes/pve1/lxc/300/firewall", "Firewall") }; rule.onNode(hasText("The firewall is", substring = true)).performClick(); rule.loaded()
            toggle("Firewall on"); submit("Save")
        }
        step("a pool") {
            open { pools() }; rule.onNodeWithContentDescription("Add a pool").performClick(); rule.loaded(); type("Name", "tried"); submit("Add")
            open { pools() }; row("tried", "Add a guest"); yes("300"); done()
            open { pools() }; row("tried", "Members"); rule.loaded(); row("300 made", "Take out of the pool"); done()
            open { pools() }; row("tried", "Delete"); yes(); done()
            check(rows("pools").none { it.str("poolid") == "tried" })
        }
        step("a user, its password, a token and a permission") {
            open { users() }; rule.onNodeWithContentDescription("Add a user").performClick(); rule.loaded()
            type("Name", "tried@pve"); type("Password", "first-password"); type("First name", "Tried"); submit("Save")
            open { users() }; row("tried@pve", "Set the password"); yes("second-password"); done()
            open { users() }; row("tried@pve", "API tokens"); rule.loaded()
            rule.onNodeWithContentDescription("Add a token").performClick(); rule.loaded(); type("Name", "phone"); submit("Create")
            rule.waitUntil(20_000) { shell.question?.title == "Secret of tried@pve!phone" }
            rule.runOnIdle { shell.question = null }
            open { users() }; rule.onNodeWithContentDescription("More").performClick(); sheet("Permissions"); rule.loaded()
            rule.onNodeWithContentDescription("Add a permission").performClick(); rule.loaded()
            type("Path", "/vms/300"); pick("User", "tried@pve"); pick("Role", "PVEVMUser"); submit("Add")
            check(rows("access/acl").any { it.str("ugid") == "tried@pve" && it.str("path") == "/vms/300" })
            row("tried@pve", "Remove"); yes(); done()
            open { users() }; row("tried@pve", "Delete"); yes(); done()
            check(rows("access/users").none { it.str("userid") == "tried@pve" })
        }
        step("a bridge, applied") {
            open { network("pve1") }; rule.onNodeWithContentDescription("Add a Linux bridge").performClick(); rule.loaded()
            type("Name", "vmbr7"); type("IPv4 address", "10.77.0.1/24"); type("Comment", "tried"); submit("Save")
            open { network("pve1") }; rule.onNodeWithContentDescription("More").performClick(); sheet("Apply pending changes"); yes(); done()
            val made = rows("nodes/pve1/network").single { it.str("iface") == "vmbr7" }
            check(!made.bool("bridge_vlan_aware") && made.bool("autostart")) { "$made" }
            open { network("pve1") }; row("vmbr7", "Change"); rule.loaded(); toggle("Start at boot"); toggle("VLAN aware"); submit("Save")
            open { network("pve1") }; row("vmbr7", "Change"); rule.loaded(); toggle("VLAN aware"); type("Comment", ""); submit("Save")
            val changed = rows("nodes/pve1/network").single { it.str("iface") == "vmbr7" }
            check(!changed.bool("autostart") && !changed.bool("bridge_vlan_aware") && changed.opt("comments") == null) { "$changed" }
            open { network("pve1") }; row("vmbr7", "Remove"); yes(); done()
            open { network("pve1") }; rule.onNodeWithContentDescription("More").performClick(); sheet("Apply pending changes"); yes(); done()
            check(rows("nodes/pve1/network").none { it.str("iface") == "vmbr7" })
        }
        step("restart a service") { open { services("pve1") }; row("pvestatd", "Restart"); if (shell.question != null) yes(); done() }
        step("refresh the package list") { open { updates("pve1") }; rule.onNodeWithContentDescription("Refresh the package list").performClick(); done() }
        step("all guests of a node") {
            open { openNode("pve1") }; rule.tap("More"); sheet("Start all guests"); done()
        }
        step("take away what was made") { clean(); check(!exists(300) && !exists(310)) { "still there" } }
        none()
    }

    @Test fun backupServer() {
        start()
        add(8207, "Vault", true)
        val store = "admin/datastore/backups"
        fun snapshot() = rows("$store/snapshots", "backup-type" to "ct", "backup-id" to "200").maxBy { it.long("backup-time") }
        fun tree() { open { }; rule.onAllNodes(hasText("Datastores")).onLast().performClick(); rule.loaded(); rule.onAllNodes(hasText("backups", substring = true)).onLast().performClick(); rule.loaded() }
        step("verify all") { tree(); rule.onNodeWithContentDescription("More").performClick(); sheet("Verify all"); done() }
        step("garbage collection") { tree(); rule.onNodeWithContentDescription("More").performClick(); sheet("Run garbage collection"); done() }
        step("verify, protect and comment a snapshot") {
            tree(); rule.tap("ct/200"); rule.loaded()
            val title = moment(snapshot().long("backup-time"))
            row(title, "Verify"); done()
            row(title, "Protect"); done()
            row(title, "Edit the comment"); yes("kept"); done()
            val now = snapshot()
            check(now.bool("protected") && now.str("comment") == "kept" && now.child("verification").str("state") == "ok") { "$now" }
            row(title, "Remove protection"); done()
        }
        step("prune, as a dry run") {
            tree(); rule.onNodeWithContentDescription("More").performClick(); sheet("Prune"); rule.loaded()
            type("Keep last", "3"); submit("Prune")
        }
        step("prune one group") {
            tree(); row("ct/200", "Prune"); rule.loaded(); type("Keep last", "3"); toggle("Dry run"); submit("Prune")
        }
        for (kind in listOf("prune", "verify")) step("a $kind job") {
            for (job in rows("config/$kind").filter { it.str("comment").startsWith("tried") }) api().delete("config/$kind/${job.str("id")}")
            open { editJob(kind, null) }; pick("Datastore", "backups"); type("Comment", "tried $kind"); if (kind == "prune") type("Keep last", "3")
            submit("Save")
            val list: () -> Unit = { open { }; rule.onNodeWithContentDescription("${kind.replaceFirstChar { it.uppercase() }} jobs").performScrollTo().performClick(); rule.loaded() }
            list(); row("tried $kind", "Run now"); done()
            list(); row("tried $kind", "Change"); rule.loaded(); type("Schedule", "hourly"); submit("Save")
            check(rows("config/$kind").single { it.str("comment") == "tried $kind" }.str("schedule") == "hourly")
            list(); row("tried $kind", "Delete"); yes(); done()
            check(rows("config/$kind").none { it.str("comment") == "tried $kind" })
        }
        none()
    }

    /** RFC 6238, to be the authenticator app. */
    private fun totp(base32: String): String {
        val bits = base32.map { "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(it).toString(2).padStart(5, '0') }.joinToString("")
        val key = ByteArray(bits.length / 8) { bits.substring(it * 8, it * 8 + 8).toInt(2).toByte() }
        val step = System.currentTimeMillis() / 30_000
        val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(key, "HmacSHA1")) }.doFinal(ByteArray(8) { (step shr (56 - 8 * it)).toByte() })
        val at = mac.last().toInt() and 15
        val number = (0..3).fold(0) { sum, i -> (sum shl 8) or (mac[at + i].toInt() and 255) } and 0x7fffffff
        return (number % 1_000_000).toString().padStart(6, '0')
    }

    @Test fun signingIn() {
        start()
        add(8106, "Root", false)
        val root = api()
        runCatching { root.delete("access/users/${part("second@pve")}") }
        runCatching { root.delete("access/users/${part("root@pam")}/token/phone") }
        root.post("access/users", "userid" to "second@pve", "password" to "second-password")
        root.put("access/acl", "path" to "/", "users" to "second@pve", "roles" to "PVEAuditor")
        val secret = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP"
        root.post(
            "access/tfa/${part("second@pve")}", "type" to "totp", "totp" to "otpauth://totp/lab:second?secret=$secret&issuer=lab&algorithm=SHA1&digits=6&period=30",
            "value" to totp(secret), "password" to "pylon-lab", "description" to "test",
        )
        val token = root.post("access/users/${part("root@pam")}/token/phone", "privsep" to false).obj.str("value")

        step("a password and a code") {
            // the code that set it up is used up: the next one has to be waited for
            Thread.sleep(30_500 - System.currentTimeMillis() % 30_000)
            add(8106, "Second", false, "second@pve", "second-password") { totp(secret) }
            open { }
            check(rule.shows("pylab") || rule.shows("guests")) { "nothing is shown" }
        }
        step("a wrong password is said") {
            rule.runOnIdle { shell.go("server/new") { ServerPage(null) } }
            type("Address", "127.0.0.1:8106"); type("User", "root@pam"); type("Password", "wrong")
            rule.tap("Connect")
            rule.waitUntil(60_000) { rule.shows("Is this your server?") }
            rule.tap("It matches")
            rule.waitUntil(60_000) { rule.shows("authentication failure") || rule.shows("wrong") }
            rule.picture("x-wrong-password")
        }
        step("an API token") {
            rule.runOnIdle { shell.nav.choose(Tab.OVERVIEW); shell.go("server/new") { ServerPage(null) } }
            type("Address", "127.0.0.1:8106"); type("Name", "Token"); rule.tap("API token")
            type("Token id", "root@pam!phone"); type("Secret", token)
            rule.tap("Connect")
            rule.waitUntil(60_000) { rule.shows("Is this your server?") }
            rule.tap("It matches")
            rule.waitUntil(60_000) { shell.server?.name == "Token" && shell.nav.depth == 1 }
            rule.loaded()
            check(!rule.shows("Try again")) { "the overview fails with a token" }
            rule.picture("x-token")
        }
        root.delete("access/users/${part("second@pve")}")
        root.delete("access/users/${part("root@pam")}/token/phone")
        none()
    }
}
