package at.linuxio.pylon

import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.pylon.api.UNKNOWN
import at.linuxio.pylon.api.ApiError
import at.linuxio.pylon.api.array
import at.linuxio.pylon.api.child
import at.linuxio.pylon.api.containers
import at.linuxio.pylon.api.does
import at.linuxio.pylon.api.machines
import at.linuxio.pylon.api.notices
import at.linuxio.pylon.api.str
import at.linuxio.pylon.data.Server
import at.linuxio.pylon.ui.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Every page and action of Unraid against scripts/lab/unraid.sh: no Unraid, but something that refuses whatever the schema of
 * the real API does not have. 9443 is a new version, 9444 the oldest that is meant to work.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = TestApp::class)
class UnraidTest : Live() {
    /** What another test has changed is as it was. */
    private fun begin(port: Int) {
        start()
        val all = object : javax.net.ssl.X509TrustManager {
            override fun checkClientTrusted(chain: Array<java.security.cert.X509Certificate>, type: String) = Unit
            override fun checkServerTrusted(chain: Array<java.security.cert.X509Certificate>, type: String) = Unit
            override fun getAcceptedIssuers() = emptyArray<java.security.cert.X509Certificate>()
        }
        val context = javax.net.ssl.SSLContext.getInstance("TLS").apply { init(null, arrayOf(all), null) }
        okhttp3.OkHttpClient.Builder().sslSocketFactory(context.socketFactory, all).hostnameVerifier { _, _ -> true }.build()
            .newCall(okhttp3.Request.Builder().url("https://127.0.0.1:$port/reset").build()).execute().close()
    }

    private fun addUnraid(port: Int, name: String, key: String = "test-key") {
        rule.runOnIdle { shell.go("server/new") { ServerPage(null) } }
        rule.tap("Unraid")
        rule.picture("u00-add")
        type("Address", "127.0.0.1:$port")
        type("Name", name)
        type("API key", key)
        rule.tap("Connect")
        rule.waitUntil(60_000) { rule.shows("Is this your server?") }
        rule.tap("It matches")
    }

    private fun added(name: String) = rule.waitUntil(60_000) { shell.question == null && shell.server?.name == name && shell.nav.depth == 1 }

    private fun look(name: String, vararg has: String) {
        rule.loaded()
        for (word in listOf("Try again", "Check certificate", "cannot do that", "Sign in")) if (rule.shows(word)) faults += "$name: $word"
        for (word in has) if (!rule.shows(word)) faults += "$name: $word is not shown"
        rule.picture(name)
    }

    private fun tab(tab: Tab) { rule.runOnIdle { shell.nav.choose(tab) }; rule.loaded() }
    private fun status(name: String) = (api().containers() + api().machines()).first { it.str("name") == name }.str("status")

    private fun tour(v: String) {
        look("$v-overview", "containers running", "VMs running", "Array")
        for ((name, has) in listOf("Shares" to "appdata", "Drives" to "SMART is fine", "UPS" to "battery 100 %", "Logs" to "syslog")) {
            tab(Tab.OVERVIEW)
            rule.onNodeWithContentDescription(name).performClick()
            look("$v-$name", has)
        }
        rule.tap("syslog"); look("$v-syslog", "hello")
        tab(Tab.DOCKER); look("$v-docker", "plex", "nextcloud", "backup")
        rule.onAllNodes(hasText("nextcloud") and hasClickAction()).onFirst().performClick(); look("$v-container", "nextcloud:latest", "8081 → 80 TCP")
        tab(Tab.MACHINES); look("$v-vms", "Windows 11", "Home Assistant")
        tab(Tab.ARRAY); look("$v-array", "Stop the array", "Check parity", "disk1")
        rule.tap("Earlier checks"); look("$v-parity", "completed")
        tab(Tab.NOTICES); look("$v-notices", "disk 2 has read errors")
        rule.tap("Archive"); look("$v-archive", "Old one")
    }

    @Test fun newest() {
        begin(9443)
        addUnraid(9443, "Tower"); added("Tower")
        tour("u1")
        tab(Tab.OVERVIEW); rule.onNodeWithContentDescription("Temperatures").performClick(); look("u1-temperatures", "55 °C", "72 °C")
        tab(Tab.OVERVIEW); rule.onNodeWithContentDescription("Network").performClick(); look("u1-network", "192.168.1.5", " in, ")
        // what is measured comes by itself over a connection of its own
        tab(Tab.DOCKER); rule.waitUntil(20_000) { rule.shows("RAM 1.2GiB") }; rule.picture("u1-docker-stats")
        rule.onAllNodes(hasText("nextcloud") and hasClickAction()).onFirst().performClick()
        rule.waitUntil(20_000) { rule.shows("1.2GiB of 62.5GiB") }; rule.picture("u1-container-stats")
        rule.tap("Log"); look("u1-log", "line 3 of /nextcloud")
        tab(Tab.OVERVIEW); repeat(3) { Thread.sleep(1100); repeat(11) { idle() } }
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Live")); repeat(2) { Thread.sleep(1100); repeat(11) { idle() } }
        check(!rule.shows("Measuring")) { "nothing is measured live" }
        rule.picture("u1-live")
        none()
    }

    @Test fun oldest() {
        begin(9444)
        addUnraid(9444, "Old"); added("Old")
        tour("u2")
        step("restart without a word for it") {
            tab(Tab.DOCKER); row("nextcloud", "Restart"); yes(); done()
            assertEquals("running", status("nextcloud"))
        }
        step("what it cannot do is said") {
            assertEquals(UNKNOWN, assertThrows(ApiError::class.java) { api().does("docker", "pause", "x") }.status)
        }
        none()
    }

    @Test fun actions() {
        begin(9443)
        addUnraid(9443, "Tower"); added("Tower")
        fun docker(name: String, choice: String, then: String, asked: Boolean) = step("$choice $name") {
            tab(Tab.DOCKER); row(name, choice); if (asked) yes(); done()
            assertEquals(then, status(name))
        }
        docker("nextcloud", "Stop", "stopped", true)
        docker("nextcloud", "Start", "running", false)
        docker("nextcloud", "Pause", "paused", false)
        docker("nextcloud", "Resume", "running", false)
        docker("nextcloud", "Restart", "running", true)
        step("update on its own page") {
            tab(Tab.DOCKER); rule.onAllNodes(hasText("plex") and hasClickAction()).onFirst().performClick(); rule.loaded()
            rule.tap("All actions"); sheet("Update"); yes(); done()
            check(!rule.shows("There is no container") && rule.shows("lscr.io")) { "the page lost it" }
        }
        step("update all") { tab(Tab.DOCKER); rule.tap("More"); sheet("Update all"); yes(); done() }
        step("remove") {
            tab(Tab.DOCKER); row("backup", "Remove"); yes("backup"); done()
            check(api().containers().none { it.str("name") == "backup" })
        }
        fun vm(name: String, choice: String, then: String, asked: Boolean) = step("$choice $name") {
            tab(Tab.MACHINES); row(name, choice); if (asked) yes(); done()
            assertEquals(then, status(name))
        }
        vm("Home Assistant", "Start", "running", false)
        vm("Home Assistant", "Pause", "paused", false)
        vm("Home Assistant", "Resume", "running", false)
        vm("Home Assistant", "Reboot", "running", true)
        vm("Home Assistant", "Reset", "running", true)
        vm("Home Assistant", "Shut down", "stopped", true)
        vm("Windows 11", "Force stop", "stopped", true)
        fun parity() = api().array().child("parityCheckStatus").str("status")
        step("parity") {
            tab(Tab.ARRAY); rule.tap("Check parity"); sheet("Only look for errors"); done(); assertEquals("RUNNING", parity())
            look("u3-parity-runs", "12 %"); rule.tap("Pause"); done(); assertEquals("PAUSED", parity())
            rule.tap("Resume"); done(); assertEquals("RUNNING", parity())
            rule.onAllNodes(hasText("Cancel") and hasClickAction()).onFirst().performClick(); yes(); done(); assertEquals("CANCELLED", parity())
        }
        step("array") {
            tab(Tab.ARRAY); rule.tap("Stop the array"); yes(); done(); assertEquals("STOPPED", api().array().str("state"))
            tab(Tab.OVERVIEW); look("u3-stopped", "The array is stopped")
            tab(Tab.ARRAY); rule.tap("Start the array"); rule.loaded(); type("Passphrase", "secret"); submit("Start"); assertEquals("STARTED", api().array().str("state"))
        }
        step("notices") {
            tab(Tab.NOTICES); row("Warning [TOWER] - disk 2 has read errors", "Archive"); done(); assertEquals(1, api().notices(false).size)
            rule.onAllNodes(hasText("Archive") and hasClickAction()).onFirst().performClick(); rule.loaded()
            row("Warning [TOWER] - disk 2 has read errors", "Mark as new"); done(); assertEquals(2, api().notices(false).size)
            row("Old one", "Delete"); yes(); done(); assertEquals(0, api().notices(true).size)
            tab(Tab.NOTICES); rule.onAllNodes(hasText("New") and hasClickAction()).onFirst().performClick(); rule.loaded()
            rule.tap("More"); sheet("Archive all"); done(); assertEquals(0, api().notices(false).size)
        }
        none()
    }

    @Test fun aWrongKeyIsRefused() {
        begin(9443)
        addUnraid(9443, "Tower", key = "wrong")
        rule.waitUntil(60_000) { rule.shows("The server refuses the API key") }
        check(app.store.settings.value.servers.isEmpty())
    }

    @Test fun amongOthers() {
        begin(9444)
        addUnraid(9444, "Old"); added("Old")
        val health = health(app, shell.server!!)
        println(health.line + " " + health.troubles)
        check("Array started" in health.line && "errors/disk2" in health.troubles && "full/cache" in health.troubles && health.troubles.keys.any { it.startsWith("notice/") })
        assertEquals(20.0, health.sums!!.cores, 0.0)
        assertEquals((32_000_000_000L + 1_000_000_000L) * 1000, health.sums.storage)
        rule.runOnIdle {
            app.store.change { it.copy(servers = it.servers + Server(name = "Attic", host = "127.0.0.1", port = 1, user = "root@pam!t", token = true, secret = "sealed:x")) }
            shell.nav.choose(Tab.DASHBOARD)
        }
        rule.waitUntil(60_000) { !rule.shows("Asking…") }
        rule.loaded(); rule.picture("u4-dashboard")
        check(rule.shows("guests running") && rule.shows("Array started") && rule.shows("of 20 cores")) { "the dashboard does not count it" }
        rule.tap("Find a guest"); rule.loaded()
        rule.onNode(hasSetTextAction() and hasContentDescription("Search name, ID or tag")).performTextReplacement("plex"); rule.loaded()
        check(rule.shows("plex") && !rule.shows("Windows 11")) { "the search does not search" }
        rule.onAllNodes(hasText("plex") and hasClickAction() and !hasSetTextAction()).onFirst().performClick(); rule.loaded()
        check(shell.server!!.name == "Old" && rule.shows("lscr.io")) { "it does not lead to the container" }
    }
}
