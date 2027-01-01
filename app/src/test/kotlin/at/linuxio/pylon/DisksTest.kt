package at.linuxio.pylon

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.part
import at.linuxio.pylon.api.str
import at.linuxio.pylon.ui.Guest
import at.linuxio.pylon.ui.backupNow
import at.linuxio.pylon.ui.disks
import at.linuxio.pylon.ui.hardware
import at.linuxio.pylon.ui.migrate
import at.linuxio.pylon.ui.replication
import at.linuxio.pylon.ui.snapshots
import at.linuxio.pylon.ui.storages
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** ZFS, LVM, NFS and SMB, which scripts/lab/disks.sh sets up in files, and what only works with them: replication. Guest 340. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = TestApp::class)
class DisksTest : Live() {
    private val names = listOf("disk-zfs", "disk-lvm", "disk-nfs", "disk-smb")

    private fun where() = rows("cluster/resources", "type" to "vm").firstOrNull { it.long("vmid") == 340L }?.str("node")
    private fun guest() = Guest(where()!!, "lxc", 340, "mover")
    private fun config() = one("nodes/${where()}/lxc/340/config")
    private fun unlocked() = rule.waitUntil(300_000) { runCatching { "lock" !in config() }.getOrDefault(false) }

    private fun clean() {
        for (job in rows("cluster/replication").filter { it.long("guest") == 340L }) runCatching { api().delete("cluster/replication/${job.str("id")}", "force" to true) }
        rule.waitUntil(120_000) { rows("cluster/replication").none { it.long("guest") == 340L } }
        where()?.let { api().delete("nodes/$it/lxc/340", "purge" to true) }
        rule.waitUntil(120_000) { where() == null }
        for (name in names) if (rows("storage").any { it.str("storage") == name }) {
            // a job that is ended by force leaves its copy on the other node
            if (name == "disk-zfs") for (node in listOf("pve1", "pve2")) for (copy in rows("nodes/$node/storage/$name/content").filter { it.long("vmid") == 340L }) {
                runCatching { api().delete("nodes/$node/storage/$name/content/${part(copy.str("volid"))}") }
                rule.waitUntil(60_000) { rows("nodes/$node/storage/$name/content").none { it.str("volid") == copy.str("volid") } }
            }
            if (name == "disk-nfs" || name == "disk-smb") for (file in rows("nodes/pve1/storage/$name/content")) runCatching { api().delete("nodes/pve1/storage/$name/content/${part(file.str("volid"))}") }
            api().delete("storage/$name")
        }
    }

    private fun storage(kind: String, name: String, more: () -> Unit) {
        open { storages() }
        rule.onNodeWithContentDescription("Add a storage").performClick(); rule.loaded()
        pick("Kind", kind); type("Name", name); more(); submit("Add")
        rule.waitUntil(90_000) { rows("nodes/pve1/storage", "storage" to name).singleOrNull()?.bool("active") == true }
    }

    @Test fun disks() {
        start()
        add(8106, "Lab", false)
        clean()
        step("add ZFS, LVM thin, NFS and SMB") {
            storage("ZFS pool", "disk-zfs") { type("Pool", "tank") }
            storage("LVM thin pool", "disk-lvm") { type("Volume group", "labvg"); type("Thin pool", "thin"); type("Only on these nodes", "pve1") }
            storage("NFS", "disk-nfs") { type("Server", "10.10.0.1"); type("Export", "/srv/nfs") }
            storage("SMB", "disk-smb") { type("Server", "10.10.0.1"); type("Share", "lab"); type("User", "lab"); type("Password", "pylon-lab") }
        }
        step("what the node has") {
            for ((page, has) in listOf("ZFS pools" to "tank", "LVM volume groups" to "labvg", "LVM thin pools" to "thin")) {
                open { disks("pve1") }
                rule.onNodeWithContentDescription("More").performClick(); sheet(page); rule.loaded()
                check(rule.shows(has)) { "$page does not show $has" }
                rule.picture("z-${page.substringBefore(' ')}-$has")
            }
        }
        step("from LVM to ZFS") {
            val template = rows("nodes/pve1/storage/local/content", "content" to "vztmpl").first().str("volid")
            api().post("nodes/pve1/lxc", "vmid" to 340, "hostname" to "mover", "ostemplate" to template, "rootfs" to "disk-lvm:1", "memory" to 64, "unprivileged" to true)
            rule.waitUntil(300_000) { where() != null && runCatching { "rootfs" in config() }.getOrDefault(false) }; unlocked()
            open { hardware(guest()) }; row("rootfs", "Move to another storage"); rule.loaded(); pick("To storage", "disk-zfs"); toggle("Delete the old disk afterwards"); submit("Move")
            check(config().str("rootfs").startsWith("disk-zfs:")) { config().str("rootfs") }
        }
        step("snapshot and back on ZFS") {
            open { snapshots(guest()) }; rule.onNodeWithContentDescription("Take a snapshot").performClick(); rule.loaded(); type("Name", "before"); submit("Take snapshot")
            api().put("nodes/pve1/lxc/340/config", "cores" to 2)
            open { snapshots(guest()) }; row("before", "Roll back to it"); yes(); done()
            check("cores" !in config()) { "it is as it was after" }
            row("before", "Delete"); yes(); done()
        }
        for (share in listOf("disk-nfs", "disk-smb")) step("back up to $share") {
            open { backupNow("pve1", 340, "mover") }; pick("Storage", share); pick("Mode", "Stop"); submit("Back up")
            check(rows("nodes/pve1/storage/$share/content", "content" to "backup").any { it.long("vmid") == 340L })
        }
        step("replicate to the other node") {
            open { replication() }; rule.onNodeWithContentDescription("Add a job").performClick(); rule.loaded()
            type("Guest ID", "340"); pick("To node", "pve2"); type("Schedule", "*/15"); submit("Add")
            rule.waitUntil(120_000) { rows("nodes/pve1/replication").any { it.long("guest") == 340L } }
            open { replication() }; row("Guest 340 to pve2", "Run now"); done()
            rule.waitUntil(300_000) { rows("nodes/pve1/replication").single { it.long("guest") == 340L }.let { check(it.str("error").isEmpty()) { it.str("error") }; it.long("last_sync") > 0 } }
            check(rows("nodes/pve2/storage/disk-zfs/content").any { it.long("vmid") == 340L }) { "there is no copy" }
            open { replication() }; check(rule.shows("last ")) { "the last time is not shown" }
            rule.picture("z-replication")
        }
        step("move to the node with the copy") {
            // while it is copied it cannot be moved
            rule.waitUntil(300_000) { rows("nodes/pve1/replication").single { it.long("guest") == 340L }.let { "pid" !in it && it.long("next_sync") > System.currentTimeMillis() / 1000 + 20 } }
            open { migrate(guest(), false) }; pick("To node", "pve2"); submit("Migrate")
            rule.waitUntil(60_000) { where() == "pve2" }
            // the job turns round by itself
            check(rows("cluster/replication").single { it.long("guest") == 340L }.str("target") == "pve1")
        }
        step("end the replication") {
            open { replication() }; row("Guest 340 to pve1", "Delete"); yes(); done()
            rule.waitUntil(180_000) { rows("cluster/replication").none { it.long("guest") == 340L } }
        }
        step("take away what was made") { clean() }
        none()
    }
}
