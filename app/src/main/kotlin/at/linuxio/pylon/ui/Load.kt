package at.linuxio.pylon.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import at.linuxio.pylon.api.Api
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Stable
class Loaded<T : Any> {
    var value by mutableStateOf<T?>(null)
    var error by mutableStateOf<Exception?>(null)
    var busy by mutableStateOf(true)
}

/**
 * Asks the server, and again when something was done, and every [every] milliseconds while the page is looked at. What
 * was there last stays until the new has come. What is over does not change any more: [until] says when.
 */
@Composable
fun <T : Any> load(key: String, every: Long = 0, keep: Boolean = true, until: (T) -> Boolean = { false }, get: (Api) -> T): Loaded<T> {
    val shell = shell
    val server = shell.server
    val full = "${server?.id}/$key"
    @Suppress("UNCHECKED_CAST")
    val loaded = remember(full) { Loaded<T>().apply { value = if (keep) shell.cache[full] as T? else null } }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(full, shell.tick, owner) {
        if (server == null) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                loaded.busy = true
                try {
                    val value = withContext(Dispatchers.IO) { get(shell.app.hub.api(server.id)) }
                    loaded.value = value
                    loaded.error = null
                    if (keep) shell.cache[full] = value
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    loaded.error = e
                } finally {
                    loaded.busy = false
                }
                delay(every)
                // what is missing has to be given first: asking on would only lock the account
            } while (every > 0 && !(loaded.error == null && loaded.value?.let(until) == true) && loaded.error.let { it == null || shell.needs(it) == null })
        }
    }
    // asked for once by itself; after that there is a button
    val error = loaded.error
    if (error != null && server != null && shell.needs(error) != null) LaunchedEffect(error.javaClass, full) {
        if (shell.question == null) shell.solve(error, server)
    }
    return loaded
}

/** The line of 3 under a title. It always has its place, and shows only if it takes long. */
@Composable
fun BusyLine(busy: Boolean) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(busy) {
        if (busy) delay(150)
        shown = busy
    }
    // a reader of the screen, and the tests, are told at once
    Box(Modifier.fillMaxWidth().height(3.dp).then(if (busy) Modifier.semantics { stateDescription = "Loading" } else Modifier)) {
        if (shown) {
            val at by rememberInfiniteTransition(label = "busy").animateFloat(-0.3f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "at")
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                Box(Modifier.offset(maxWidth * at).fillMaxWidth(0.3f).height(3.dp).background(look.accent))
            }
        }
    }
}

/** Pulled down at its top, a page asks again. */
@Composable
private fun Modifier.pulls(onPull: () -> Unit): Modifier {
    val far = with(LocalDensity.current) { 110.dp.toPx() }
    val connection = remember(onPull) {
        object : NestedScrollConnection {
            var pulled = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) pulled = if (available.y > 0) pulled + available.y else 0f
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pulled > far) onPull()
                pulled = 0f
                return Velocity.Zero
            }
        }
    }
    return nestedScroll(connection)
}

/** What went wrong, and what to do about it. */
@Composable
fun Failure(error: Exception) {
    val shell = shell
    val server = shell.server ?: return
    val needs = shell.needs(error)
    Banner(
        error.message ?: "That did not work", Modifier.padding(horizontal = Sizes.edge), danger = needs == null,
        action = needs ?: "Try again",
    ) { if (needs != null) shell.solve(error, server) else shell.refresh() }
}

/**
 * A page that shows what was loaded: its title, a busy line, and below them the [content] as a list. On a main page
 * [main] the title is large and nothing leads back.
 */
@Composable
fun <T : Any> Screen(
    title: String, loaded: Loaded<T>?, main: Boolean = false, actions: @Composable RowScope.() -> Unit = {},
    bottom: (@Composable ColumnScope.(T) -> Unit)? = null, head: (@Composable ColumnScope.() -> Unit)? = null,
    content: LazyListScope.(T) -> Unit,
) {
    val shell = shell
    val value = loaded?.value
    Column(Modifier.fillMaxSize()) {
        if (main) MainBar(title, actions) else TopBar(title, { shell.nav.back() }, actions)
        BusyLine(loaded?.busy == true)
        head?.invoke(this)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().pulls(shell::refresh),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val error = loaded?.error
            if (error != null) item(key = "failure") { Failure(error) }
            if (value != null) content(value)
        }
        if (value != null) bottom?.invoke(this, value)
    }
}
