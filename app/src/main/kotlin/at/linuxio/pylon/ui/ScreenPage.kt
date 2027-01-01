package at.linuxio.pylon.ui

import android.content.ClipboardManager
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import at.linuxio.pylon.api.ConsoleTarget
import at.linuxio.pylon.api.Pipe
import at.linuxio.pylon.api.Rfb
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.screen
import at.linuxio.pylon.api.str
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A container has a terminal, a virtual machine a screen (and perhaps a serial port). */
fun Shell.console(guest: Guest) {
    if (guest.vm) go("screen/${guest.vmid}") { ScreenPage(guest) } else terminal(ConsoleTarget(guest.path), "${guest.vmid} ${guest.name}")
}

private val keysyms = mapOf(
    KeyEvent.KEYCODE_ESCAPE to 0xff1b, KeyEvent.KEYCODE_TAB to 0xff09, KeyEvent.KEYCODE_ENTER to 0xff0d, KeyEvent.KEYCODE_NUMPAD_ENTER to 0xff0d,
    KeyEvent.KEYCODE_DEL to 0xff08, KeyEvent.KEYCODE_FORWARD_DEL to 0xffff, KeyEvent.KEYCODE_INSERT to 0xff63,
    KeyEvent.KEYCODE_DPAD_LEFT to 0xff51, KeyEvent.KEYCODE_DPAD_UP to 0xff52, KeyEvent.KEYCODE_DPAD_RIGHT to 0xff53, KeyEvent.KEYCODE_DPAD_DOWN to 0xff54,
    KeyEvent.KEYCODE_MOVE_HOME to 0xff50, KeyEvent.KEYCODE_MOVE_END to 0xff57, KeyEvent.KEYCODE_PAGE_UP to 0xff55, KeyEvent.KEYCODE_PAGE_DOWN to 0xff56,
    KeyEvent.KEYCODE_SPACE to 0x20,
) + (0..11).associate { KeyEvent.KEYCODE_F1 + it to 0xffbe + it }

private const val CTRL = 0xffe3
private const val ALT = 0xffe9
private const val SHIFT = 0xffe1

/** The picture of one virtual machine, and what is sent to it. */
@Stable
class Remote {
    var rfb: Rfb? = null
    var pipe: Pipe? = null
    var bitmap: Bitmap? = null
    var drawn by mutableIntStateOf(0)
    var size by mutableStateOf(IntSize.Zero)
    var state by mutableStateOf<String?>("Connecting…")
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)
    private val out = Executors.newSingleThreadExecutor()

    private fun send(what: Rfb.() -> Unit) {
        val to = rfb ?: return
        if (!out.isShutdown) out.execute { runCatching { to.what() } }
    }

    private fun held(shift: Boolean = false, press: Rfb.() -> Unit) {
        val down = listOfNotNull(CTRL.takeIf { ctrl }, ALT.takeIf { alt }, SHIFT.takeIf { shift })
        ctrl = false
        alt = false
        send {
            down.forEach { key(it, true) }
            press()
            down.asReversed().forEach { key(it, false) }
        }
    }

    fun words(text: String) = held { text.codePoints().forEach { press(Rfb.keysym(it)) } }

    fun key(code: Int, event: KeyEvent?) {
        if (event?.isCtrlPressed == true) ctrl = true
        if (event?.isAltPressed == true) alt = true
        val sym = keysyms[code]
            ?: (code - KeyEvent.KEYCODE_A).takeIf { code in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z }?.let { 'a'.code + it }
            ?: event?.getUnicodeChar(0)?.takeIf { it >= 32 }?.let(Rfb::keysym)
            ?: return
        held(event?.isShiftPressed == true) { press(sym) }
    }

    fun click(x: Int, y: Int, button: Int) = send {
        pointer(x, y, 0)
        pointer(x, y, button)
        pointer(x, y, 0)
    }

    fun point(x: Int, y: Int, buttons: Int) = send { pointer(x, y, buttons) }

    fun ctrlAltDelete() = send {
        key(CTRL, true); key(ALT, true); press(0xffff); key(ALT, false); key(CTRL, false)
    }

    fun close() {
        val to = pipe
        pipe = null
        rfb = null
        if (!out.isShutdown) {
            out.execute { to?.close() }
            out.shutdown()
        }
    }
}

@Composable
fun ScreenPage(guest: Guest) {
    val shell = shell
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    val remote = remember(attempt) { Remote() }
    var view by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var dragging by remember { mutableStateOf(false) }
    var keys by remember { mutableStateOf<KeyCatcher?>(null) }
    val serial = load("serial/${guest.vmid}") { api -> api.get("${guest.path}/config").obj.str("serial0") }.value == "socket"
    DisposableEffect(remote) { onDispose { remote.close() } }
    LaunchedEffect(remote) {
        val server = shell.server ?: return@LaunchedEffect
        try {
            withContext(Dispatchers.IO) {
                val (pipe, password) = shell.app.hub.api(server.id).screen(ConsoleTarget(guest.path))
                remote.pipe = pipe
                val rfb = Rfb(pipe.input, pipe::write, password, changed = { screen ->
                    var bitmap = remote.bitmap
                    if (bitmap == null || bitmap.width != screen.width || bitmap.height != screen.height) {
                        bitmap = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
                        remote.bitmap = bitmap
                        remote.size = IntSize(screen.width, screen.height)
                    }
                    bitmap.setPixels(screen.pixels, 0, screen.width, 0, 0, screen.width, screen.height)
                    remote.state = null
                    remote.drawn++
                })
                remote.rfb = rfb
                rfb.run()
            }
            remote.state = "The console has ended."
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            remote.state = e.message ?: "The console could not be opened"
            if (shell.needs(e) != null) shell.solve(e, server)
        }
    }

    /** Screen pixels per pixel of the guest, and where its corner lies. */
    fun scale() = if (remote.size.width == 0) 1f else minOf(view.width.toFloat() / remote.size.width, view.height.toFloat() / remote.size.height) * zoom
    fun corner(): Offset {
        val s = scale()
        return Offset((view.width - remote.size.width * s) / 2, (view.height - remote.size.height * s) / 2) + pan
    }
    fun there(at: Offset): Pair<Int, Int> {
        val p = (at - corner()) / scale()
        return p.x.toInt() to p.y.toInt()
    }
    fun within(next: Offset): Offset {
        val s = scale()
        val x = ((remote.size.width * s - view.width) / 2).coerceAtLeast(0f)
        val y = ((remote.size.height * s - view.height) / 2).coerceAtLeast(0f)
        return Offset(next.x.coerceIn(-x, x), next.y.coerceIn(-y, y))
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("${guest.vmid} ${guest.name}", { shell.nav.back() }) {
            IconButton(Icons.Keyboard, "Keyboard") { keys?.toggle() }
            IconButton(Icons.More, "Console actions") {
                shell.menu(
                    "Console",
                    listOfNotNull(
                        Act("Send Ctrl+Alt+Del", Icons.Restart) { remote.ctrlAltDelete() },
                        Act(if (dragging) "Move the picture with one finger" else "Drag with the left button", Icons.Move) { dragging = !dragging },
                        Act("Type the clipboard", Icons.Doc, "As if it were typed") {
                            context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(context)?.let { remote.words(it.toString().replace("\r", "")) }
                        },
                        Act("Fit the screen", Icons.Monitor) {
                            zoom = 1f
                            pan = Offset.Zero
                        },
                        Act("Serial terminal", Icons.Terminal) { shell.terminal(ConsoleTarget(guest.path, "serial0"), "Serial port of ${guest.label}") }.takeIf { serial },
                        Act("Connect again", Icons.Restart) { attempt++ },
                    ),
                )
            }
        }
        remote.state?.let { Muted(it, Modifier.padding(horizontal = Sizes.pad, vertical = 4.dp)) }
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
            AndroidView({ KeyCatcher(it).also { v -> keys = v } }, Modifier.size(1.dp)) { it.typist = Typist(remote::key, remote::words) }
            Canvas(
                Modifier.fillMaxSize().onSizeChanged { view = it }.semantics { contentDescription = "Screen of ${guest.label}" }
                    .pointerInput(remote, dragging) {
                        // one finger taps, or moves; two zoom, or tap for the right button; a finger that rests is it too
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            var travelled = 0f
                            var fingers = 1
                            var at = down.position
                            var held = false
                            var rested = false
                            while (true) {
                                val event = if (travelled < viewConfiguration.touchSlop && fingers == 1 && !rested && !dragging) {
                                    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { awaitPointerEvent() }
                                } else awaitPointerEvent()
                                if (event == null) {
                                    rested = true
                                    val (x, y) = there(at)
                                    remote.click(x, y, 4)
                                    continue
                                }
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                fingers = maxOf(fingers, pressed.size)
                                val moved = event.calculatePan()
                                travelled += moved.getDistance()
                                at = pressed.first().position
                                if (pressed.size > 1) {
                                    val factor = event.calculateZoom()
                                    zoom = (zoom * factor).coerceIn(1f, 6f)
                                    pan = within(pan * factor + moved)
                                } else if (fingers == 1 && travelled >= viewConfiguration.touchSlop) {
                                    if (dragging) {
                                        val (x, y) = there(at)
                                        if (!held) {
                                            val (fromX, fromY) = there(down.position)
                                            remote.point(fromX, fromY, 1)
                                            held = true
                                        }
                                        remote.point(x, y, 1)
                                    } else pan = within(pan + moved)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                            val (x, y) = there(at)
                            if (held) remote.point(x, y, 0)
                            else if (travelled < viewConfiguration.touchSlop * fingers && !rested) remote.click(x, y, if (fingers > 1) 4 else 1)
                        }
                    },
            ) {
                remote.drawn
                val bitmap = remote.bitmap ?: return@Canvas
                val s = scale()
                val c = corner()
                clipRect {
                    withTransform({
                        translate(c.x, c.y)
                        scale(s, s, Offset.Zero)
                    }) { drawImage(bitmap.asImageBitmap(), filterQuality = FilterQuality.Medium) }
                }
            }
        }
        KeyRow(
            remote.ctrl, remote.alt, { remote.ctrl = !remote.ctrl }, { remote.alt = !remote.alt }, { remote.key(it, null) },
        )
    }
}
