package at.linuxio.pylon.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.dp
import kotlin.math.abs

const val LEFT = 1
const val RIGHT = 4
const val WHEEL_UP = 8
const val WHEEL_DOWN = 16

/**
 * What fingers do on the screen of a machine. One taps for the left button, and for the right one if it rests; moved, it
 * moves the picture, or with [drags] holds the left button. Two tap for the right button, pinch, and turn the wheel as
 * long as the whole picture is seen and there is nothing to move.
 */
fun Modifier.hands(
    key: Any, drags: Boolean, zoomed: () -> Boolean,
    tap: (at: Offset, button: Int) -> Unit, drag: (at: Offset, held: Boolean) -> Unit,
    move: (by: Offset) -> Unit, pinch: (about: Offset, factor: Float, by: Offset) -> Unit,
) = pointerInput(key, drags) {
    val slop = viewConfiguration.touchSlop
    val notch = 24.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown()
        var at = down.position
        var fingers = 1
        var travelled = 0f
        var spread = 0f
        var turned = 0f
        /** null until it is clear what two fingers want. */
        var wheel: Boolean? = null
        var held = false
        var rested = false
        while (true) {
            val event = if (travelled < slop && fingers == 1 && !rested && !drags) {
                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { awaitPointerEvent() }
            } else awaitPointerEvent()
            if (event == null) {
                rested = true
                tap(at, RIGHT)
                continue
            }
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            fingers = maxOf(fingers, pressed.size)
            val by = event.calculatePan()
            travelled += by.getDistance()
            at = pressed.first().position
            if (pressed.size > 1) {
                val factor = event.calculateZoom()
                // fingers that go apart evenly do not travel, and yet it is no tap
                spread += abs(factor - 1) * event.calculateCentroidSize(useCurrent = false)
                if (wheel == null && maxOf(travelled, spread) >= slop) wheel = !zoomed() && travelled > spread
                if (wheel == true) {
                    turned += by.y
                    while (abs(turned) >= notch) {
                        tap(at, if (turned > 0) WHEEL_UP else WHEEL_DOWN)
                        turned -= if (turned > 0) notch else -notch
                    }
                } else if (wheel == false) event.calculateCentroid(useCurrent = false).let { if (it.isSpecified) pinch(it, factor, by) }
            } else if (fingers == 1 && travelled >= slop) {
                if (drags) {
                    if (!held) drag(down.position, true)
                    held = true
                    drag(at, true)
                } else move(by)
            }
            event.changes.forEach { if (it.positionChanged()) it.consume() }
        }
        if (held) drag(at, false)
        else if (!rested && wheel == null && travelled < slop) tap(at, if (fingers > 1) RIGHT else LEFT)
    }
}
