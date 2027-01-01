package at.linuxio.pylon

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.str
import at.linuxio.pylon.ui.*
import kotlinx.serialization.json.JsonObject
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** Driving the app against the nodes of scripts/lab, and asking them afterwards whether it happened. */
@OptIn(ExperimentalTestApi::class)
abstract class Live {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    protected val app: App = ApplicationProvider.getApplicationContext()
    protected lateinit var shell: Shell
    protected val faults = mutableListOf<String>()

    @Before fun lab() = assumeTrue(System.getProperty("lab").orEmpty().isNotEmpty())

    protected fun start() {
        shell = Shell(app)
        rule.setContent { Frame(shell) }
    }

    protected fun api(): Api = app.hub.api(shell.server!!.id)
    protected fun rows(path: String, vararg q: Pair<String, Any?>): List<JsonObject> = api().get(path, *q).list
    protected fun one(path: String): JsonObject = api().get(path).obj

    /** Adds a server with a password, comparing the certificate. */
    protected fun add(port: Int, name: String, backup: Boolean, user: String = "root@pam", password: String = "pylon-lab", code: (() -> String)? = null) {
        rule.runOnIdle { shell.go("server/new") { ServerPage(null) } }
        if (backup) rule.tap("Backup Server")
        type("Address", "127.0.0.1:$port")
        type("Name", name)
        type("User", user)
        type("Password", password)
        rule.tap("Connect")
        rule.waitUntil(60_000) { rule.shows("Is this your server?") }
        rule.tap("It matches")
        if (code != null) {
            rule.waitUntil(60_000) { shell.question?.title == "Second factor" }
            yes(code())
        }
        rule.waitUntil(60_000) { shell.question == null && shell.server?.name == name && shell.nav.depth == 1 }
    }

    protected fun open(page: Shell.() -> Unit) {
        rule.runOnIdle { shell.nav.choose(Tab.OVERVIEW); shell.question = null; shell.menu = null; shell.toast = null; shell.page() }
        rule.loaded()
    }

    protected fun type(label: String, value: String) {
        rule.waitUntil(30_000) { rule.onAllNodes(hasSetTextAction() and hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasSetTextAction() and hasContentDescription(label)).performScrollTo().performTextReplacement(value)
    }

    /** Chooses in a field of a form, once the server has said what there is. */
    protected fun pick(field: String, choice: String) = until("$field: $choice") {
        rule.onNodeWithContentDescription(field).performScrollTo().performClick()
        rule.waitForIdle()
        val act = shell.menu?.acts?.firstOrNull { it.label.startsWith(choice) }
        rule.runOnIdle { act?.run?.invoke(); shell.menu = null; shell.toast = null }
        act != null
    }

    /** Scrolls down a page until it is there: what is further down is not made yet. */
    protected fun reach(name: String): SemanticsNodeInteraction {
        val page = rule.onAllNodes(hasScrollToNodeAction()).onFirst()
        // the charts are asked for only when their place is reached
        if (name.startsWith("Enlarge")) { page.performScrollToNode(hasText("Month")); rule.loaded() }
        page.performScrollToNode(hasContentDescription(name))
        rule.loaded()
        return rule.onNodeWithContentDescription(name).performScrollTo()
    }

    protected fun toggle(label: String) = rule.onNodeWithText(label).performScrollTo().performClick()

    private fun until(what: String, check: () -> Boolean) {
        repeat(60) {
            if (check()) return
            Thread.sleep(500)
            idle()
        }
        error("never came: $what")
    }

    protected fun idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        rule.waitForIdle()
    }

    /** Chooses from the sheet that is up. */
    protected fun sheet(choice: String) {
        rule.waitUntil(20_000) { shell.menu != null }
        val act = shell.menu!!.acts.first { it.label == choice }
        rule.runOnIdle { shell.menu = null; shell.toast = null; act.run() }
        rule.waitForIdle()
    }

    /** The menu of a line of a list. */
    protected fun row(title: String, choice: String) {
        until("the line $title") { rule.onAllNodesWithContentDescription("Actions for $title").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithContentDescription("Actions for $title").onFirst().performScrollTo().performClick()
        sheet(choice)
    }

    protected fun yes(text: String = "") {
        rule.waitUntil(20_000) { shell.question != null }
        val question = shell.question!!
        rule.runOnIdle { shell.question = null; question.onYes(text) }
    }

    /** Presses the button of a form, agrees to what it asks, and waits for the server. */
    protected fun submit(button: String) {
        rule.runOnIdle { shell.toast = null }
        rule.onAllNodes(hasText(button) and hasClickAction()).onLast().performClick()
        rule.waitForIdle()
        if (shell.question != null) yes(shell.question!!.must.orEmpty())
        done()
    }

    /** Waits for the end of what was asked. It is asked after on Android's clock, which stands still unless moved on. */
    protected fun done() {
        var said = ""
        rule.waitUntil(900_000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            said = shell.toast?.text.orEmpty()
            said.isNotEmpty() && !said.endsWith("…")
        }
        rule.runOnIdle { shell.toast = null }
        println("       said: $said")
        check(": done" in said) { said }
        // the page asks again by itself; what is tapped next must be what it then shows
        idle(); rule.loaded()
    }

    /** One thing tried. What goes wrong is noted, and the next is tried all the same. */
    protected fun step(name: String, run: () -> Unit) {
        val began = System.currentTimeMillis()
        try {
            run()
            println("ok   $name (${(System.currentTimeMillis() - began) / 1000} s)")
        } catch (e: Throwable) {
            val why = "$name: ${e.message?.replace("\n", " | ")?.take(400)}"
            println("FAIL $why")
            e.stackTrace.filter { "linuxio" in it.className }.take(4).forEach { println("       at ${it.fileName}:${it.lineNumber}") }
            faults += why
            rule.runOnIdle { shell.question = null; shell.menu = null; shell.toast = null; shell.nav.choose(Tab.OVERVIEW) }
        }
    }

    protected fun none() = check(faults.isEmpty()) { faults.joinToString("\n") }

    protected fun guestStatus(node: String, kind: String, id: Int) = one("nodes/$node/$kind/$id/status/current").str("status")
}
