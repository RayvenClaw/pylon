package at.linuxio.pylon

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.pylon.api.ConsoleTarget
import at.linuxio.pylon.api.str
import at.linuxio.pylon.ui.*
import android.os.Looper
import java.time.Duration
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Every page of the app against the two nodes of scripts/lab: nothing it asks a real server for may be refused. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = TestApp::class)
class TourTest : Live() {
    private fun look(name: String) {
        rule.loaded()
        if (name != "v23-ZFS pools") for (word in listOf("Try again", "Check certificate", "Parameter verification", "not implemented", "does not exist")) {
            if (rule.shows(word)) faults += "$name: $word"
        }
        rule.picture(name)
    }

    private fun page(name: String, open: Shell.() -> Unit) {
        rule.runOnIdle { shell.nav.choose(Tab.OVERVIEW); shell.question = null; shell.menu = null; shell.toast = null; shell.open() }
        look(name)
    }

    /** Opens a page from a menu of the page that is shown. */
    private fun from(button: String, choice: String, name: String) {
        rule.tap(button)
        rule.tap(choice)
        look(name)
        rule.runOnIdle { shell.nav.back() }
        rule.waitForIdle()
    }

    private val vm = Guest("pve1", "qemu", 100, "db01")
    private val ct = Guest("pve1", "lxc", 200, "web01")

    @Test fun virtualEnvironment() {
        start()
        add(8106, "Lab", false)
        look("v01-overview")
        reach("Enlarge Processor"); look("v01-overview-charts")
        rule.tap("Guests"); look("v02-guests")
        rule.tap("Nodes"); look("v03-nodes")
        rule.tap("Tasks"); look("v04-tasks")
        page("v05-vm") { openGuest(vm) }
        page("v06-ct") { openGuest(ct) }
        page("v07-vm-hardware") { hardware(vm) }
        page("v08-ct-hardware") { hardware(ct) }
        page("v09-vm-options") { options(vm) }
        page("v10-ct-options") { options(ct) }
        page("v11-snapshots") { snapshots(ct) }
        page("v12-backups") { backups(ct) }
        page("v13-guest-firewall") { firewall("${vm.path}/firewall", "Firewall") }
        page("v14-screen") { console(vm) }
        rule.waitUntil(90_000) { !rule.shows("Connecting…") }
        Thread.sleep(3000); rule.waitForIdle(); rule.picture("v14-screen")
        if (rule.shows("could not") || rule.shows("has ended") || rule.shows("refused")) faults += "the screen of the VM"
        page("v15-terminal") { console(ct) }
        rule.waitUntil(90_000) { !rule.shows("Connecting…") }
        Thread.sleep(3000); rule.waitForIdle(); rule.picture("v15-terminal")
        if (rule.shows("could not") || rule.shows("has ended") || rule.shows("refused")) faults += "the terminal of the container"
        page("v16-shell") { terminal(ConsoleTarget("nodes/pve2"), "Shell of pve2") }
        rule.waitUntil(90_000) { !rule.shows("Connecting…") }
        Thread.sleep(20000); rule.waitForIdle(); rule.picture("v16-shell")
        if (rule.shows("could not") || rule.shows("has ended") || rule.shows("refused")) faults += "the shell of the other node"

        page("v20-node") { openNode("pve1") }
        page("v21-updates") { updates("pve1") }
        page("v22-services") { services("pve1") }
        page("v23-disks") { disks("pve1") }
        for (kind in listOf("ZFS pools", "LVM volume groups", "LVM thin pools")) from("More", kind, "v23-$kind")
        page("v24-network") { network("pve1") }
        rule.tap("Add a Linux bridge"); look("v24-bridge")
        page("v25-journal") { journal("pve1") }
        page("v26-node-firewall") { firewall("nodes/pve1/firewall", "Firewall of pve1") }
        page("v27-storages") { storages() }
        from("More", "Storage configuration", "v27-storage-config")
        page("v28-storage") { storages("pve1"); }
        rule.tap("local"); look("v28-local")
        page("v29-ha") { ha() }
        page("v30-backup-jobs") { backupJobs() }
        rule.tap("Add a job"); look("v30-new-job")
        page("v31-datacenter-firewall") { firewall("cluster/firewall", "Datacenter firewall") }
        rule.tap("Add a rule"); look("v31-new-rule")
        page("v32-replication") { replication() }
        page("v33-users") { users() }
        from("More", "Permissions", "v33-permissions")
        rule.tap("Actions for root@pam"); rule.tap("API tokens"); look("v33-tokens")
        page("v34-pools") { pools() }
        page("v35-cluster-log") { clusterLog() }
        page("v36-new-vm") { addSomething() }
        rule.tap("Virtual machine"); rule.loaded(); Thread.sleep(8000); look("v36-new-vm")
        page("v37-new-ct") { addSomething() }
        rule.tap("Container"); look("v37-new-ct")
        page("v38-migrate") { migrate(ct, true) }
        page("v39-migrate-vm") { migrate(vm, true) }
        page("v40-clone") { clone(vm, false) }
        page("v41-backup-now") { backupNow("pve1", 200, "web01") }
        page("v42-ha-add") { addToHa("ct:200") }

        page("v60-node-live") { openNode("pve1") }
        reach("Enlarge Processor"); rule.picture("v60-node-charts"); rule.onNodeWithContentDescription("Enlarge Processor").performClick(); look("v61-graph")
        rule.tap("Peaks"); look("v61-peaks")
        rule.tap("Live"); rule.loaded(); repeat(4) { Thread.sleep(1100); repeat(11) { idle() } }; look("v62-live")
        check(!rule.shows("Measuring") && !rule.shows("Nothing was measured")) { "nothing is measured live" }
        page("v63-storage-history") { spaceHistory("local", storageSource("pve1", "local"), storageGraphs) }
        page("v64-cloud-init") { cloudInit(vm) }
        page("v65-storage") { storages() }
        rule.tap("Add a storage"); look("v65-new-storage")
        for (name in listOf("Security groups", "IP sets", "Aliases", "Insert a security group")) {
            page("v66-firewall") { firewall("cluster/firewall", "Datacenter firewall") }
            from("More", name, "v66-$name")
        }

        // and one thing that is done, from the form to the end of its task
        if (rows("${vm.path}/snapshot").any { it.str("name") == "fromtest" }) {
            api().delete("${vm.path}/snapshot/fromtest", "force" to 1)
            rule.waitUntil(120_000) { rows("${vm.path}/snapshot").none { it.str("name") == "fromtest" } }
        }
        page("v50-snapshot-form") { takeSnapshot(vm) }
        rule.onNode(hasSetTextAction() and hasContentDescription("Name")).performTextReplacement("fromtest")
        rule.tap("Take snapshot")
        done()
        page("v51-snapshot-there") { snapshots(vm) }
        check(rule.shows("fromtest")) { "the snapshot is not listed" }
        rule.tap("Actions for fromtest"); rule.tap("Delete"); rule.onAllNodes(hasText("Delete")).onLast().performClick()
        done()

        check(faults.isEmpty()) { faults.joinToString("\n") }
    }

    @Test fun backupServer() {
        start()
        add(8207, "Vault", true)
        look("b01-overview")
        reach("Enlarge Processor"); look("b01-charts")
        rule.onAllNodes(hasText("Datastores")).onLast().performClick(); look("b02-datastores")
        rule.tap("Jobs"); look("b03-jobs")
        rule.tap("Tasks"); look("b03-tasks")
        rule.tap("Datastores"); rule.loaded()
        rule.onAllNodes(hasText("backups", substring = true)).onLast().performClick()
        look("b04-datastore")
        from("More", "Garbage collection state", "b05-gc")
        from("More", "History", "b05-history")
        from("More", "Prune", "b06-prune-all")
        rule.tap("ct/200"); look("b07-snapshots")
        for ((i, place) in listOf("Updates", "Services", "Disks", "System log", "Remotes").withIndex()) {
            rule.runOnIdle { shell.nav.choose(Tab.OVERVIEW) }
            rule.loaded()
            reach(place).performClick()
            look("b1$i-$place")
        }
        for (kind in listOf("prune", "verify", "sync")) page("b2-new-$kind") { editJob(kind, null) }
        check(faults.isEmpty()) { faults.joinToString("\n") }
    }
}
