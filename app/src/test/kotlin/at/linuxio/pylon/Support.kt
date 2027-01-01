package at.linuxio.pylon

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import at.linuxio.pylon.data.Vault
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage

/** The phone's key store is not there in tests. */
class TestApp : App() {
    override val vault: Vault = object : Vault {
        override fun seal(text: String) = "sealed:$text"
        override fun open(sealed: String) = sealed.removePrefix("sealed:")
    }
}

typealias Rule = AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>

private val pictures = System.getProperty("screenshots").orEmpty()

@OptIn(ExperimentalRoborazziApi::class)
fun Rule.picture(name: String) {
    waitForIdle()
    if (pictures.isNotEmpty()) captureScreenRoboImage("$pictures/$name.png")
}

/** Waits until nothing is being asked of the server any more. */
@OptIn(ExperimentalTestApi::class)
fun Rule.loaded() {
    Thread.sleep(150)
    waitForIdle()
    waitUntil(90_000) { onAllNodes(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Loading")).fetchSemanticsNodes().isEmpty() }
    waitForIdle()
}

fun Rule.tap(text: String) = onAllNodes(hasText(text) or hasContentDescription(text)).onFirst().performClick()

fun Rule.shows(text: String) = onAllNodes(hasText(text, substring = true) or hasContentDescription(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
