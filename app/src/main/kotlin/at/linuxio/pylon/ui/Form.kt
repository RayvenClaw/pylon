package at.linuxio.pylon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.linuxio.pylon.api.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class Choice(val value: String, val label: String = value)

enum class Kind { TEXT, NUMBER, SECRET, LINES, SWITCH, CHOICE }

/** One thing a form asks. */
class In(
    val key: String,
    val label: String,
    val kind: Kind = Kind.TEXT,
    val value: String = "",
    val hint: String? = null,
    val required: Boolean = false,
    val choices: List<Choice> = emptyList(),
    /** Choices that the server knows. Asked again when one of the answers named in [on] changes. */
    val from: ((Api, Map<String, String>) -> List<Choice>)? = null,
    val on: List<String> = emptyList(),
    val shown: (Map<String, String>) -> Boolean = { true },
)

fun number(key: String, label: String, value: String = "", hint: String? = null, required: Boolean = false) = In(key, label, Kind.NUMBER, value, hint, required)
fun switch(key: String, label: String, value: Boolean, hint: String? = null, shown: (Map<String, String>) -> Boolean = { true }) =
    In(key, label, Kind.SWITCH, if (value) "1" else "0", hint, shown = shown)
fun choice(key: String, label: String, value: String, vararg choices: Pair<String, String>) =
    In(key, label, Kind.CHOICE, value, choices = choices.map { Choice(it.first, it.second) })

/** The answers that are given and shown. An empty one is null, so it is not sent. */
class Answers(private val all: Map<String, String>) : Map<String, String> by all {
    fun opt(key: String): String? = all[key]?.takeIf { it.isNotBlank() }
    fun on(key: String): Boolean = all[key] == "1"
}

/**
 * A page that asks and then tells the server. [send] may answer with a task, which is then watched.
 * [ask] loads what the form is made of.
 */
fun Shell.form(
    title: String, submit: String, doing: String = title, note: String? = null, danger: Boolean = false, confirm: String? = null,
    ask: (Api) -> List<In>, send: (Api, Answers) -> Any?,
) = go("form/$title") { FormPage(title, submit, doing, note, danger, confirm, ask, send) }

@Composable
private fun FormPage(
    title: String, submit: String, doing: String, note: String?, danger: Boolean, confirm: String?,
    ask: (Api) -> List<In>, send: (Api, Answers) -> Any?,
) {
    val shell = shell
    val spot = LocalSpot.current
    // never from the cache: two things may have forms of the same title, and one must not be filled with the other's values
    val asked = load("form/$title", keep = false, get = ask)
    val inputs = asked.value
    val answers = remember { mutableStateMapOf<String, String>() }
    var missing by remember { mutableStateOf(false) }
    // what was sent once must not be sent again by a second tap
    var sending by remember { mutableStateOf(false) }
    if (inputs != null) for (input in inputs) if (input.key !in answers) answers[input.key] = input.value
    Column(Modifier.fillMaxSize()) {
        TopBar(title, { shell.nav.back() })
        BusyLine(asked.busy || sending)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Sizes.pad, vertical = 8.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            asked.error?.let { Failure(it) }
            if (note != null) Muted(note)
            inputs?.filter { it.shown(answers) }?.forEach { input ->
                androidx.compose.runtime.key(input.key) {
                    InputView(input, answers, if (missing && input.required && answers[input.key].isNullOrBlank()) "This is needed" else null)
                }
            }
        }
        if (inputs != null) BottomAction {
            Button(submit, Modifier.weight(1f), primary = !danger, danger = danger, enabled = !sending) {
                val shown = inputs.filter { it.shown(answers) }
                if (shown.any { it.required && answers[it.key].isNullOrBlank() }) {
                    missing = true
                    shell.say("Fill in what is marked")
                    return@Button
                }
                val given = Answers(shown.associate { it.key to answers[it.key].orEmpty() })
                val go = {
                    if (!sending) {
                        sending = true
                        shell.act(doing, then = { shell.nav.leave(spot) }, over = { sending = false }) { send(it, given) }
                    }
                }
                if (confirm != null) shell.confirm(title, confirm, submit, danger) { go() } else go()
            }
        }
    }
}

@Composable
private fun InputView(input: In, answers: MutableMap<String, String>, error: String?) {
    val shell = shell
    val value = answers[input.key].orEmpty()
    when (input.kind) {
        Kind.SWITCH -> Toggle(input.label, value == "1", hint = input.hint) { answers[input.key] = if (it) "1" else "0" }
        Kind.CHOICE -> {
            var choices by remember { mutableStateOf(input.choices) }
            var trouble by remember { mutableStateOf<String?>(null) }
            var asking by remember { mutableStateOf(input.from != null) }
            val from = input.from
            if (from != null) LaunchedEffect(input.on.map { answers[it] }) {
                try {
                    val given = Answers(answers.toMap())
                    choices = withContext(Dispatchers.IO) { from(shell.api, given) }
                    trouble = null
                    asking = false
                    // what no longer fits is replaced by the first that does
                    if (choices.none { it.value == answers[input.key] }) answers[input.key] = if (input.required) choices.firstOrNull()?.value.orEmpty() else ""
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    trouble = e.message
                    asking = false
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PickField(input.label, choices.firstOrNull { it.value == value }?.label ?: value.ifEmpty { null }, Icons.List) {
                    val all = if (input.required) choices else listOf(Choice("", "None")) + choices
                    if (asking) shell.say("Still asking the server")
                    else if (all.isEmpty()) shell.say("There is nothing to choose from")
                    else shell.menu(input.label, all.map { choice -> Act(choice.label, Icons.Check) { answers[input.key] = choice.value } }, all.indexOfFirst { it.value == value })
                }
                (error ?: trouble)?.let { Muted(it, Modifier.padding(horizontal = 14.dp), look.danger) }
                if (input.hint != null) Muted(input.hint, Modifier.padding(horizontal = 14.dp))
            }
        }
        else -> Field(
            value, { answers[input.key] = it }, input.label, hint = input.hint, error = error,
            typed = when (input.kind) {
                Kind.NUMBER -> Typed.NUMBER
                Kind.SECRET -> Typed.SECRET
                else -> Typed.CODE
            },
            lines = if (input.kind == Kind.LINES) 4 else 1,
        )
    }
}
