package at.linuxio.pylon

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.pylon.data.Server
import at.linuxio.pylon.data.Theme
import at.linuxio.pylon.ui.Frame
import at.linuxio.pylon.ui.Shell
import at.linuxio.pylon.ui.SetupPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What can be seen without a server. */
@RunWith(AndroidJUnit4::class)
@Config(application = TestApp::class)
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app: App = ApplicationProvider.getApplicationContext()
    private val shell by lazy { Shell(app) }

    private fun open() = rule.setContent { Frame(shell) }

    @Test fun aServerIsAskedFor() {
        open()
        rule.picture("01-welcome")
        rule.tap("Add a server")
        rule.onNodeWithText("Connect").assertIsDisplayed()
        rule.picture("02-add")
        rule.tap("Connect")
        assertTrue(rule.shows("This is not an address"))
        rule.tap("API token")
        rule.onAllNodes(hasSetTextAction() and hasContentDescription("Address")).onFirst().performTextInput("pve.lan")
        rule.tap("Connect")
        assertTrue(rule.shows("A token id looks like"))
    }

    @Test fun settingsAndAServerThatDoesNotAnswer() {
        app.store.change { it.copy(servers = listOf(Server(name = "Attic", host = "127.0.0.1", port = 1, user = "root@pam!t", token = true, secret = "sealed:x")), theme = Theme.DARK) }
        open()
        rule.loaded()
        assertTrue(rule.shows("cannot be reached"))
        rule.picture("03-unreachable")
        rule.runOnIdle { shell.go("setup") { SetupPage() } }
        rule.picture("04-settings")
        rule.onNodeWithText("Announce failures").assertExists()
        rule.runOnIdle { shell.nav.back() }
        assertEquals(1, shell.nav.depth)
    }
}
