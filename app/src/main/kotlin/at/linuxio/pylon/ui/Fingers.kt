package at.linuxio.pylon.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch

// What fingers do besides tapping and scrolling. Each of it can be done with a button as well.

/** A finger that was there for a shorter time, in milliseconds, has thrown something. */
const val FLICK = 250L

/** From here on it goes sideways, and here it is no tap any more. */
private val BEGINS = 8.dp
private val NO_TAP = 12.dp

/** A short tremor when letting go would do something. */
@Composable
fun Tick(enough: Boolean) {
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(enough) { if (enough) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
}

/** Tells how long a finger has been there, before anything below it hears of the finger. */
fun Modifier.timed(each: (Long) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            each(change.uptimeMillis - down.uptimeMillis)
        } while (change.pressed)
    }
}

/** A finger that has moved does not tap. What scrolls has had its turn by then, so it is never held up. */
fun Modifier.steady() = pointerInput(Unit) {
    val far = NO_TAP.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var moved = false
        do {
            val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
            moved = moved || (change.position - down.position).getDistance() >= far
            if (moved) change.consume()
        } while (change.pressed)
    }
}

/**
 * A finger that goes sideways, clearly more than up or down. [onMove] is told each step, and [onLet] whether the finger was only
 * there for a moment.
 */
@Composable
fun Modifier.sideways(enabled: Boolean = true, onMove: (Float) -> Unit, onLet: (flick: Boolean) -> Unit): Modifier {
    val move by rememberUpdatedState(onMove)
    val let by rememberUpdatedState(onLet)
    if (!enabled) return this
    return pointerInput(Unit) {
        val begins = BEGINS.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var way = Offset.Zero
            var taken = false
            var millis = FLICK
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // something in it moves by itself
                    if (!taken && change.isConsumed) break
                    if (!change.pressed) {
                        if (taken) { change.consume(); millis = change.uptimeMillis - down.uptimeMillis }
                        break
                    }
                    val by = change.positionChange()
                    way += by
                    if (!taken) {
                        if (abs(way.x) > begins && abs(way.x) >= 1.5f * abs(way.y)) taken = true
                        else if (abs(way.y) > begins) break
                    }
                    if (taken) { change.consume(); move(by.x) }
                }
            } finally {
                // also if the phone has taken the finger away
                if (taken) let(millis < FLICK)
            }
        }
    }
}

/** An opened item: pushed aside, the [next] one takes its place, or the [previous] one. Without one there it only gives way a little. */
@Composable
fun Modifier.leafs(previous: (() -> Unit)?, next: (() -> Unit)?): Modifier {
    val pushed = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val far = with(density) { 90.dp.toPx() }
    val some = with(density) { 40.dp.toPx() }
    val before by rememberUpdatedState(previous)
    val after by rememberUpdatedState(next)
    fun there(at: Float) = if (at > 0) before else after
    val enough by remember(far) { derivedStateOf { abs(pushed.value) > far && there(pushed.value) != null } }
    Tick(enough)
    return sideways(
        previous != null || next != null,
        onMove = { by -> scope.launch { pushed.snapTo(pushed.value + if (there(pushed.value + by) == null) by / 4 else by) } },
        onLet = { flick ->
            val go = there(pushed.value).takeIf { abs(pushed.value) > if (flick) some else far }
            if (go != null) go() else scope.launch { pushed.animateTo(0f, tween(Motion.GO, easing = Motion.settle)) }
        },
    ).graphicsLayer { translationX = pushed.value }
}
