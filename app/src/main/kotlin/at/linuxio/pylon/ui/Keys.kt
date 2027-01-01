package at.linuxio.pylon.ui

import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** What a keyboard says: either a key, or words. */
class Typist(val key: (code: Int, event: KeyEvent?) -> Unit, val words: (String) -> Unit)

/** Nothing to see; it is there so that the keyboard of the phone has somewhere to type into. */
class KeyCatcher(context: Context) : View(context) {
    var typist: Typist? = null

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    fun toggle() {
        val input = context.getSystemService(InputMethodManager::class.java)
        requestFocus()
        val up = androidx.core.view.ViewCompat.getRootWindowInsets(this)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
        if (up) input.hideSoftInputFromWindow(windowToken, 0)
        else input.showSoftInput(this, 0)
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(out: EditorInfo): InputConnection {
        // a password that is seen: keyboards then neither guess nor hold words back
        out.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        out.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, false) {
            private var composing = ""

            /** Takes back what was sent of a word that is still being written, and sends what it is now. */
            private fun put(text: String) {
                val same = composing.commonPrefixWith(text).length
                repeat(composing.length - same) { typist?.key?.invoke(KeyEvent.KEYCODE_DEL, null) }
                if (text.length > same) typist?.words?.invoke(text.substring(same))
            }

            override fun commitText(text: CharSequence, position: Int): Boolean {
                put(text.toString())
                composing = ""
                return true
            }

            override fun setComposingText(text: CharSequence, position: Int): Boolean {
                put(text.toString())
                composing = text.toString()
                return true
            }

            override fun finishComposingText(): Boolean {
                composing = ""
                return true
            }

            override fun deleteSurroundingText(before: Int, after: Int): Boolean {
                repeat(before) { typist?.key?.invoke(KeyEvent.KEYCODE_DEL, null) }
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) onKeyDown(event.keyCode, event)
                return true
            }
        }
    }

    override fun onKeyDown(code: Int, event: KeyEvent): Boolean {
        if (code == KeyEvent.KEYCODE_BACK || KeyEvent.isModifierKey(code) || code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) return super.onKeyDown(code, event)
        val typist = typist ?: return false
        // with Ctrl or Alt it is the key that counts, not the letter on it
        val letter = event.unicodeChar
        if (letter >= 32 && !event.isCtrlPressed && !event.isAltPressed) typist.words(String(Character.toChars(letter))) else typist.key(code, event)
        return true
    }
}

/** The keys that the keyboard of a phone does not have. Ctrl and Alt stay down for the next key. */
@Composable
fun KeyRow(ctrl: Boolean, alt: Boolean, onCtrl: () -> Unit, onAlt: () -> Unit, key: (Int) -> Unit, more: List<Pair<String, () -> Unit>> = emptyList()) =
    Row(Modifier.fillMaxWidth().background(look.surface).horizontalScroll(rememberScrollState()).padding(4.dp), Arrangement.spacedBy(4.dp)) {
        @Composable
        fun cap(text: String, held: Boolean = false, onTap: () -> Unit) = Box(
            Modifier.height(Sizes.control).widthIn(min = 48.dp).tap(Shapes.small, if (held) look.accent else look.surface2, onTap = onTap).semantics { selected = held }.padding(horizontal = 10.dp),
            Alignment.Center,
        ) { Text(text, color = if (held) look.onAccent else look.text, style = Type.chip, maxLines = 1) }
        cap("Esc") { key(KeyEvent.KEYCODE_ESCAPE) }
        cap("Tab") { key(KeyEvent.KEYCODE_TAB) }
        cap("Ctrl", ctrl, onCtrl)
        cap("Alt", alt, onAlt)
        cap("←") { key(KeyEvent.KEYCODE_DPAD_LEFT) }
        cap("↑") { key(KeyEvent.KEYCODE_DPAD_UP) }
        cap("↓") { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        cap("→") { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        cap("Enter") { key(KeyEvent.KEYCODE_ENTER) }
        for ((text, onTap) in more) cap(text, onTap = onTap)
        cap("Home") { key(KeyEvent.KEYCODE_MOVE_HOME) }
        cap("End") { key(KeyEvent.KEYCODE_MOVE_END) }
        cap("PgUp") { key(KeyEvent.KEYCODE_PAGE_UP) }
        cap("PgDn") { key(KeyEvent.KEYCODE_PAGE_DOWN) }
        cap("Del") { key(KeyEvent.KEYCODE_FORWARD_DEL) }
        for (n in 1..12) cap("F$n") { key(KeyEvent.KEYCODE_F1 + n - 1) }
    }
