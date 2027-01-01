package at.linuxio.pylon.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Paint
import android.graphics.Typeface
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import at.linuxio.pylon.api.ConsoleTarget
import at.linuxio.pylon.api.Terminal
import at.linuxio.pylon.api.terminal
import com.termux.terminal.KeyHandler
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.TerminalRow
import com.termux.terminal.TerminalSessionClient
import com.termux.terminal.TextStyle
import com.termux.terminal.WcWidth
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

fun Shell.terminal(target: ConsoleTarget, title: String, command: String? = null) =
    go("terminal/${target.path}/$command") { TerminalPage(target, title, command) }

/** One terminal: what came from the node, as a screen of characters. Only the main thread touches the emulator. */
@Stable
class Session {
    @Volatile var connection: Terminal? = null
        private set
    private var closed = false
    var emulator: TerminalEmulator? = null
        private set
    /** Counts up when there is something new to draw. */
    var drawn by mutableIntStateOf(0)
        private set
    var state by mutableStateOf<String?>("Connecting…")
    var columns = 80
        private set
    var rows = 24
        private set
    /** Rows scrolled back, as a negative number. */
    var top by mutableIntStateOf(0)
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)
    /** Writing to the network does not happen on the thread that draws. */
    private val out = Executors.newSingleThreadExecutor()

    /** Whoever left while it was being opened does not want it any more, and it must not stay open. */
    @Synchronized
    fun take(opened: Terminal) {
        if (closed) opened.close() else connection = opened
    }

    fun send(bytes: ByteArray) {
        val to = connection ?: return
        if (!out.isShutdown) out.execute { runCatching { to.type(bytes) } }
    }

    private val output = object : TerminalOutput() {
        override fun write(data: ByteArray, offset: Int, count: Int) = send(data.copyOfRange(offset, offset + count))
        override fun titleChanged(oldTitle: String?, newTitle: String?) = Unit
        override fun onCopyTextToClipboard(text: String?) = Unit
        override fun onPasteTextFromClipboard() = Unit
        override fun onBell() = Unit
        override fun onColorsChanged() = Unit
    }

    private val client = object : TerminalSessionClient {
        override fun onTerminalCursorStateChange(state: Boolean) = Unit
        override fun getTerminalCursorStyle(): Int? = null
        override fun logError(tag: String?, message: String?) = Unit
        override fun logWarn(tag: String?, message: String?) = Unit
        override fun logInfo(tag: String?, message: String?) = Unit
        override fun logDebug(tag: String?, message: String?) = Unit
        override fun logVerbose(tag: String?, message: String?) = Unit
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
        override fun logStackTrace(tag: String?, e: Exception?) = Unit
    }

    fun resize(columns: Int, rows: Int) {
        if (columns < 4 || rows < 4) return
        val changed = columns != this.columns || rows != this.rows
        this.columns = columns
        this.rows = rows
        val e = emulator
        if (e == null) emulator = TerminalEmulator(output, columns, rows, 3000, client)
        else if (changed) e.resize(columns, rows)
        if (changed) tell()
        drawn++
    }

    fun tell() {
        val to = connection ?: return
        if (!out.isShutdown) out.execute { runCatching { to.resize(columns, rows) } }
    }

    fun receive(bytes: ByteArray, length: Int) {
        val e = emulator ?: return
        e.append(bytes, length)
        // somebody who reads further up stays there
        if (top < 0) top = (top - e.scrollCounter).coerceAtLeast(-e.screen.activeTranscriptRows)
        e.clearScrollCounter()
        drawn++
    }

    fun words(text: String) {
        top = 0
        var all = text
        if (ctrl && all.isNotEmpty()) {
            val c = all[0].lowercaseChar()
            val code = when (c) {
                in 'a'..'z' -> c.code - 96
                ' ', '@' -> 0
                '[' -> 27
                '\\' -> 28
                ']' -> 29
                '^' -> 30
                '_', '/' -> 31
                else -> null
            }
            if (code != null) all = code.toChar() + all.drop(1)
        }
        if (alt) all = "\u001b$all"
        ctrl = false
        alt = false
        send(all.replace('\n', '\r').encodeToByteArray())
    }

    fun key(code: Int, event: KeyEvent?) {
        top = 0
        val e = emulator ?: return
        var modifiers = 0
        if (ctrl || event?.isCtrlPressed == true) modifiers = modifiers or KeyHandler.KEYMOD_CTRL
        if (alt || event?.isAltPressed == true) modifiers = modifiers or KeyHandler.KEYMOD_ALT
        if (event?.isShiftPressed == true) modifiers = modifiers or KeyHandler.KEYMOD_SHIFT
        if (event != null && code in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z) {
            if (event.isCtrlPressed) ctrl = true
            if (event.isAltPressed) alt = true
            return words(('a' + (code - KeyEvent.KEYCODE_A)).toString())
        }
        val sequence = KeyHandler.getCode(code, modifiers, e.isCursorKeysApplicationMode, e.isKeypadApplicationMode)
        ctrl = false
        alt = false
        if (sequence != null) send(sequence.encodeToByteArray())
    }

    fun paste(text: String) {
        top = 0
        emulator?.paste(text)
    }

    @Synchronized
    fun close() {
        closed = true
        val to = connection
        connection = null
        if (!out.isShutdown) {
            out.execute { runCatching { to?.close() } }
            out.shutdown()
        }
    }
}

@Composable
fun TerminalPage(target: ConsoleTarget, title: String, command: String?) {
    val shell = shell
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    val session = remember(attempt) { Session() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var font by remember { mutableFloatStateOf(13f) }
    var keys by remember { mutableStateOf<KeyCatcher?>(null) }
    val density = LocalDensity.current
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE } }
    paint.textSize = with(density) { font.sp.toPx() }
    val wide = paint.measureText("M")
    val high = kotlin.math.ceil(paint.fontSpacing)
    LaunchedEffect(session, size, font) {
        if (size.width > 0) session.resize((size.width / wide).toInt(), (size.height / high).toInt())
    }
    DisposableEffect(session) { onDispose { session.close() } }
    LaunchedEffect(session) {
        val server = shell.server ?: return@LaunchedEffect
        try {
            val connection = withContext(Dispatchers.IO) { shell.app.hub.api(server.id).terminal(target, command).also(session::take) }
            session.state = null
            session.tell()
            val buffer = ByteArray(8192)
            while (true) {
                val n = withContext(Dispatchers.IO) { connection.input.read(buffer) }
                if (n < 0) break
                session.receive(buffer, n)
            }
            session.state = "The terminal has ended."
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            session.state = e.message ?: "The terminal could not be opened"
            if (shell.needs(e) != null) shell.solve(e, server)
        }
    }
    LaunchedEffect(session) {
        while (true) {
            delay(25_000)
            val c = session.connection ?: continue
            withContext(Dispatchers.IO) { runCatching { c.ping() } }
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(title, { shell.nav.back() }) {
            IconButton(Icons.Keyboard, "Keyboard") { keys?.toggle() }
            IconButton(Icons.More, "Terminal actions") {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                shell.menu(
                    title,
                    listOf(
                        Act("Paste", Icons.Doc) { clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.let { session.paste(it.toString()) } },
                        Act("Copy everything", Icons.Copy) {
                            session.emulator?.let { clipboard.setPrimaryClip(ClipData.newPlainText("terminal", it.screen.transcriptText)) }
                        },
                        Act("Larger letters", Icons.Plus) { font = (font + 2).coerceAtMost(28f) },
                        Act("Smaller letters", Icons.Down) { font = (font - 2).coerceAtLeast(7f) },
                        Act("Connect again", Icons.Restart) { attempt++ },
                    ),
                )
            }
        }
        session.state?.let { Muted(it, Modifier.padding(horizontal = Sizes.pad, vertical = 4.dp)) }
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black).padding(horizontal = 4.dp)) {
            AndroidView({ KeyCatcher(it).also { view -> keys = view } }, Modifier.size(1.dp)) { it.typist = Typist(session::key, session::words) }
            Canvas(
                Modifier.fillMaxSize().onSizeChanged { size = it }
                    .semantics { contentDescription = "Terminal. " + session.drawn.let { session.emulator?.screen?.transcriptText?.takeLast(300).orEmpty() } }
                    .pointerInput(session) { detectTapGestures { keys?.toggle() } }
                    .pointerInput(session, high) {
                        var carried = 0f
                        detectTransformGestures { _, pan, zoom, _ ->
                            if (zoom != 1f) font = (font * zoom).coerceIn(7f, 28f)
                            carried += pan.y
                            val rows = (carried / high).toInt()
                            if (rows != 0) {
                                carried -= rows * high
                                session.top = (session.top - rows).coerceIn(-(session.emulator?.screen?.activeTranscriptRows ?: 0), 0)
                            }
                        }
                    },
            ) {
                session.drawn // drawn again when it counts up
                val emulator = session.emulator ?: return@Canvas
                drawIntoCanvas { draw(it.nativeCanvas, emulator, session.top, paint, wide, high) }
            }
        }
        KeyRow(session.ctrl, session.alt, { session.ctrl = !session.ctrl }, { session.alt = !session.alt }, { session.key(it, null) })
    }
}

/** Row by row, in runs of the same colours. */
private fun draw(canvas: android.graphics.Canvas, emulator: TerminalEmulator, top: Int, paint: Paint, wide: Float, high: Float) {
    val screen = emulator.screen
    val colours = emulator.mColors.mCurrentColors
    val ascent = -paint.fontMetrics.ascent
    val fill = Paint()
    fun colour(value: Int) = if (value and 0xff000000.toInt() == 0xff000000.toInt()) value else colours[value]
    for (y in 0 until emulator.mRows) {
        val row = y + top
        if (row < -screen.activeTranscriptRows) continue
        val line: TerminalRow = screen.allocateFullLineIfNecessary(screen.externalToInternalRow(row))
        val cursor = if (emulator.isCursorEnabled && row == emulator.cursorRow) emulator.cursorCol else -1
        var column = 0
        var index = 0
        val used = line.spaceUsed
        while (column < emulator.mColumns && index < used) {
            val first = line.mText[index]
            val pair = Character.isHighSurrogate(first) && index + 1 < used
            val point = if (pair) Character.toCodePoint(first, line.mText[index + 1]) else first.code
            val length = if (pair) 2 else 1
            val cells = WcWidth.width(point)
            if (cells <= 0) {
                index += length
                continue
            }
            val style = line.getStyle(column)
            val effect = TextStyle.decodeEffect(style)
            var fore = TextStyle.decodeForeColor(style)
            val bold = effect and TextStyle.CHARACTER_ATTRIBUTE_BOLD != 0
            if (bold && fore in 0..7) fore += 8
            var ink = colour(fore)
            var ground = colour(TextStyle.decodeBackColor(style))
            val inverse = (effect and TextStyle.CHARACTER_ATTRIBUTE_INVERSE != 0) xor (column == cursor) xor emulator.isReverseVideo
            if (inverse) ink = ground.also { ground = ink }
            val x = column * wide
            if (ground != colours[TextStyle.COLOR_INDEX_BACKGROUND]) {
                fill.color = ground
                canvas.drawRect(x, y * high, x + cells * wide + 0.5f, (y + 1) * high, fill)
            }
            if (point > 32 && effect and TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE == 0) {
                paint.color = ink
                paint.isFakeBoldText = bold
                paint.isUnderlineText = effect and TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE != 0
                canvas.drawText(line.mText, index, length, x, y * high + ascent, paint)
            }
            column += cells
            index += length
        }
        if (cursor >= column && cursor < emulator.mColumns) {
            fill.color = colours[TextStyle.COLOR_INDEX_CURSOR]
            canvas.drawRect(cursor * wide, y * high, (cursor + 1) * wide, (y + 1) * high, fill)
        }
    }
}
