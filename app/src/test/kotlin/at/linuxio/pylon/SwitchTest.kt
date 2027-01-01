package at.linuxio.pylon

import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.pylon.ui.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** From one server to another of the other kind: each is asked only for what it has. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = TestApp::class)
class SwitchTest : Live() {
    private fun to(name: String, has: String, hasNot: String) {
        rule.runOnIdle { shell.switchTo(app.store.settings.value.servers.first { it.name == name }.id) }
        rule.loaded()
        check(rule.shows(has)) { "$name: $has is not shown" }
        check(!rule.shows(hasNot)) { "$name: $hasNot is shown" }
        for (word in listOf("Try again", "not implemented", "does not exist", "not found")) check(!rule.shows(word)) { "$name: $word" }
    }

    @Test fun betweenKinds() {
        start()
        add(8106, "Lab", false)
        add(8207, "Vault", true)
        // while the overview is shown, which is the page both kinds have
        for (i in 1..3) {
            to("Lab", "online", "datastore")
            to("Vault", "datastore", "online")
        }
        // and from a page that only the one kind has
        rule.tap("Datastores"); rule.loaded()
        to("Lab", "online", "datastore")
        rule.tap("Nodes"); rule.loaded()
        to("Vault", "datastore", "online")
    }

    /** All servers together, one of them gone: the sums are those of the ones that answer. */
    @Test fun dashboard() {
        start()
        add(8106, "Lab", false)
        check(shell.nav.root() == Tab.OVERVIEW) { "one server needs no dashboard to start with" }
        add(8207, "Vault", true)
        rule.runOnIdle {
            app.store.change { it.copy(servers = it.servers + at.linuxio.pylon.data.Server(name = "Attic", host = "127.0.0.1", port = 1, user = "root@pam!t", token = true, secret = "sealed:x")) }
            shell.nav.back()
        }
        check(shell.nav.top.page.tab == Tab.DASHBOARD) { "back does not lead to it" }
        rule.waitUntil(60_000) { !rule.shows("Asking…") }
        rule.loaded(); rule.picture("d01-dashboard")
        val (ve, backup) = app.store.settings.value.servers.take(2).map { health(app, it).sums!! }
        val both = ve + backup
        check(both.cores == ve.cores + backup.cores && backup.cores > 0 && both.backup > 0 && both.storage > 0) { "the sums are wrong" }
        check(rule.shows("of ${both.cores.toInt()} cores")) { "not the cores of both" }
        check(rule.shows("of ${size(both.memory)}")) { "not the memory of both" }
        check(rule.shows("of ${size(both.backup)}")) { "not the space for backups" }
        check(rule.shows("Not reachable") && rule.shows("Without 1 server")) { "nothing is said of the one that is gone" }
        reach("Enlarge Processor"); rule.picture("d02-dashboard-charts")
        reach("Enlarge Processor").performClick(); rule.loaded(); rule.picture("d03-dashboard-chart")
        rule.runOnIdle { shell.nav.back() }
        // a line of it leads to that server
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Vault", substring = true))
        rule.onAllNodes(hasText("Vault", substring = true)).onFirst().performClick(); rule.loaded()
        check(shell.server!!.name == "Vault" && rule.shows("datastore")) { "it does not lead to the server" }
        rule.onNodeWithContentDescription("Dashboard").performClick(); rule.loaded()
        check(rule.shows("All together"))
    }
}
