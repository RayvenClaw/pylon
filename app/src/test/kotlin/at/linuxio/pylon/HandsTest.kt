package at.linuxio.pylon

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.pylon.ui.LEFT
import at.linuxio.pylon.ui.RIGHT
import at.linuxio.pylon.ui.WHEEL_DOWN
import at.linuxio.pylon.ui.WHEEL_UP
import at.linuxio.pylon.ui.hands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What fingers do on the screen of a machine. */
@RunWith(AndroidJUnit4::class)
@Config(application = TestApp::class)
class HandsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val taps = mutableListOf<Int>()
    private val drags = mutableListOf<Boolean>()
    private var moved = Offset.Zero
    private var zoom = 1f

    private fun hands(drag: Boolean = false, zoomed: Boolean = false, what: TouchInjectionScope.() -> Unit) {
        rule.setContent {
            Box(
                Modifier.size(300.dp).testTag("screen").hands(
                    Unit, drag, { zoomed }, { _, button -> taps += button }, { _, held -> drags += held }, { moved += it }, { _, factor, by -> zoom *= factor; moved += by },
                ),
            )
        }
        rule.onNodeWithTag("screen").performTouchInput(what)
        rule.waitForIdle()
    }

    private fun TouchInjectionScope.by(x: Float, y: Float) = Offset(x.dp.toPx(), y.dp.toPx())

    /** Two fingers that go in [steps] to other places. */
    private fun TouchInjectionScope.two(from: Pair<Offset, Offset>, to: Pair<Offset, Offset>, steps: Int = 12) {
        down(1, from.first); down(2, from.second)
        for (i in 1..steps) {
            updatePointerTo(1, from.first + (to.first - from.first) * (i / steps.toFloat()))
            updatePointerTo(2, from.second + (to.second - from.second) * (i / steps.toFloat()))
            move()
        }
        up(1); up(2)
    }

    @Test fun aTapIsTheLeftButton() {
        hands { down(center); up() }
        assertEquals(listOf(LEFT), taps)
    }

    @Test fun aFingerThatRestsIsTheRightButton() {
        hands { down(center); advanceEventTime(1000); up() }
        assertEquals(listOf(RIGHT), taps)
    }

    @Test fun twoFingersTapTheRightButton() {
        hands { down(1, center); down(2, center + by(60f, 0f)); up(1); up(2) }
        assertEquals(listOf(RIGHT), taps)
    }

    @Test fun aPinchZoomsAndIsNoTap() {
        hands { two(center - by(30f, 0f) to center + by(30f, 0f), center - by(90f, 0f) to center + by(90f, 0f)) }
        assertEquals(emptyList<Int>(), taps)
        assertTrue("$zoom", zoom > 1.5f)
    }

    @Test fun twoFingersTurnTheWheel() {
        hands { two(center - by(30f, 0f) to center + by(30f, 0f), center - by(30f, 120f) to center + by(30f, -120f)) }
        assertTrue("$taps", taps.size >= 3 && taps.all { it == WHEEL_DOWN })
        assertEquals(1f, zoom)
    }

    @Test fun andTheOtherWay() {
        hands { two(center - by(30f, 100f) to center + by(30f, -100f), center - by(30f, 0f) to center + by(30f, 0f)) }
        assertTrue("$taps", taps.size >= 2 && taps.all { it == WHEEL_UP })
    }

    @Test fun zoomedInTheyMoveThePicture() {
        hands(zoomed = true) { two(center - by(30f, 0f) to center + by(30f, 0f), center - by(30f, 120f) to center + by(30f, -120f)) }
        assertEquals(emptyList<Int>(), taps)
        assertTrue("$moved", moved.y < 0)
    }

    @Test fun aFingerDragsWithTheButtonHeld() {
        hands(drag = true) { down(center); for (i in 1..6) moveBy(by(20f, 0f)); up() }
        assertTrue(drags.first() && !drags.last() && drags.count { !it } == 1)
        assertEquals(emptyList<Int>(), taps)
    }
}
