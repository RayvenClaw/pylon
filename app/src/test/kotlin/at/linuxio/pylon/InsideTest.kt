package at.linuxio.pylon

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.part
import at.linuxio.pylon.api.str
import at.linuxio.pylon.ui.Guest
import at.linuxio.pylon.ui.files
import at.linuxio.pylon.ui.hardware
import at.linuxio.pylon.ui.openGuest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

/** What goes on in a machine (guest 101 of scripts/lab/agent.sh), devices and disks of guest 360, and files of backups. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = TestApp::class)
class InsideTest : Live() {
    private val inside = Guest("pve1", "qemu", 101, "inside")
    private val at = "nodes/pve1/qemu/360"
    private val vm = Guest("pve1", "qemu", 360, "parts")

    private fun config() = one("$at/config")

    /** Opens a line further down. */
    private fun enter(line: String) {
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(line))
        rule.onAllNodes(hasText(line)).onFirst().performScrollTo().performClick()
    }

    private fun run(command: String) {
        open { openGuest(inside) }
        enter("Inside"); rule.loaded()
        rule.onNodeWithContentDescription("More").performClick(); sheet("Run a command"); yes(command)
        try {
            rule.waitUntil(90_000) { idle(); rule.shows("Done") || rule.shows("It ended with") }
        } catch (e: Throwable) {
            rule.picture("i09-run-failed")
            throw e
        }
    }

    @Test fun inside() {
        start()
        add(8106, "Lab", false)
        step("what the agent tells") {
            open { openGuest(inside) }
            enter("Inside"); rule.loaded()
            check(rule.shows("Alpine") && rule.shows("inside")) { "the system is not named" }
            rule.picture("i01-inside")
        }
        step("run a command") {
            run("rm -f /root/ran; echo one two; echo bad >&2; id -u >>/root/ran; sleep 2")
            check(rule.shows("one two") && rule.shows("bad") && rule.shows("Done")) { "it does not show what it said" }
            rule.picture("i02-run")
            run("wc -l </root/ran; rm /root/ran; exit 3")
            check(rule.shows("It ended with 3")) { "the code is not shown" }
            check(rule.shows("1")) { "it ran more than once" }
        }
        step("set a password") {
            fun hash(): String {
                val pid = api().post("nodes/pve1/qemu/101/agent/exec", "command" to "cat", "command" to "/etc/shadow").obj.long("pid")
                var said = ""
                rule.waitUntil(30_000) { api().get("nodes/pve1/qemu/101/agent/exec-status", "pid" to pid).obj.let { said = it.str("out-data"); it.bool("exited") } }
                return said.lines().first { it.startsWith("root:") }.split(':')[1]
            }
            val before = hash()
            open { openGuest(inside) }; enter("Inside"); rule.loaded()
            rule.onNodeWithContentDescription("More").performClick(); sheet("Set a password"); rule.loaded()
            type("New password", "new-${System.nanoTime()}"); submit("Set")
            check(hash().let { it != before && it.length > 20 }) { "the password is the old one" }
        }
        none()
    }

    @Test fun parts() {
        start()
        add(8106, "Lab", false)
        fun gone() = rows("cluster/resources", "type" to "vm").none { it.long("vmid") == 360L }
        runCatching { api().delete(at, "purge" to true) }; rule.waitUntil(60_000) { gone() }
        api().post("nodes/pve1/qemu", "vmid" to 360, "name" to "parts", "memory" to 64, "scsihw" to "virtio-scsi-single", "scsi0" to "local:1,format=qcow2,serial=abc")
        rule.waitUntil(60_000) { runCatching { "scsi0" in config() }.getOrDefault(false) }
        step("options of a disk") {
            val was = config().str("scsi0")
            open { hardware(vm) }; row("scsi0", "Options"); rule.loaded()
            pick("Cache", "Write back: fast"); toggle("Discard"); toggle("Show it as an SSD"); toggle("A thread of its own"); toggle("Part of backups"); submit("Save")
            val now = config().str("scsi0").split(',').toSet()
            check(now.containsAll(listOf("cache=writeback", "discard=on", "ssd=1", "iothread=1", "backup=0", "serial=abc"))) { "$now" }
            rule.picture("i03-hardware")
            open { hardware(vm) }; row("scsi0", "Options"); rule.loaded()
            pick("Cache", "Default"); toggle("Discard"); toggle("Show it as an SSD"); toggle("A thread of its own"); toggle("Part of backups"); submit("Save")
            check(config().str("scsi0").split(',').toSet() == was.split(',').toSet()) { "${config().str("scsi0")} was $was" }
        }
        fun more(what: String) { open { hardware(vm) }; rule.onNodeWithContentDescription("Add").performClick(); sheet(what) }
        step("serial port, USB and PCI") {
            more("Add a serial port"); done(); check(config().str("serial0") == "socket")
            val usb = rows("nodes/pve1/hardware/usb").filter { it.long("class") != 9L }
            check(usb.isNotEmpty()) { "the lab has no USB device" }
            more("Pass a USB device through"); rule.loaded(); pick("Device", ""); submit("Add")
            check(Regex("host=[0-9a-f]{4}:[0-9a-f]{4}").matches(config().str("usb0"))) { config().str("usb0") }
            val pci = rows("nodes/pve1/hardware/pci").first().str("id")
            more("Pass a PCI device through"); rule.loaded(); pick("Device", ""); toggle("All of its functions"); submit("Add")
            check(config().str("hostpci0") == pci.substringBeforeLast('.')) { config().str("hostpci0") }
            open { hardware(vm) }; rule.picture("i04-devices")
            for (key in listOf("serial0", "usb0", "hostpci0")) { row(key, "Remove"); yes(); done(); check(key !in config()) }
        }
        step("take away what was made") { api().delete(at, "purge" to true); rule.waitUntil(60_000) { gone() } }
        none()
    }

    @Test fun files() {
        start()
        add(8106, "Lab", false)
        step("files of a backup") {
            val backup = rows("nodes/pve1/storage/pbs/content", "content" to "backup").first { "/ct/" in it.str("volid") }.str("volid")
            open { files("pve1", "pbs", backup, "A backup") }
            check(rule.shows("root.pxar")) { "the archive is not shown" }
            enter("root.pxar.didx"); rule.loaded()
            check(rule.shows("etc")) { "its folders are not shown" }
            rule.picture("i05-files")
            enter("etc"); rule.loaded()
            check(rule.shows("alpine-release")) { "the files are not shown" }
            val at = "nodes/pve1/storage/pbs/file-restore"
            fun named(path: String, name: String) = rows("$at/list", "volume" to backup, "filepath" to path).first { it.str("text") == name }.str("filepath")
            val etc = named(named("/", "root.pxar.didx"), "etc")
            fun fetch(path: String) = ByteArrayOutputStream().also { api().download("$at/download", listOf("volume" to backup, "filepath" to path), it) }.toByteArray()
            check(String(fetch(named(etc, "alpine-release"))).startsWith("3."))
            val zip = File.createTempFile("apk", ".zip").apply { deleteOnExit(); writeBytes(fetch(named(etc, "apk"))) }
            check(ZipFile(zip).use { it.entries().asSequence().any { file -> file.name == "apk/repositories" && file.size > 0 } }) { "the folder is no ZIP" }
            check(runCatching { fetch("bm90aGluZw==") }.getOrNull().let { it == null || it.isEmpty() }) { "what is not there was fetched" }
        }
        none()
    }
}
