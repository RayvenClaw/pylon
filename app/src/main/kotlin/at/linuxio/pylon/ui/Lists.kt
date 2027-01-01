package at.linuxio.pylon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.linuxio.pylon.api.Api

/** What a thing is like, which gives its colour. */
enum class Tone { PLAIN, OK, WARN, BAD, OFF }

val Tone.ink: Color
    @Composable @ReadOnlyComposable get() = when (this) {
        Tone.PLAIN -> look.accent
        Tone.OK -> look.ok
        Tone.WARN -> look.warn
        Tone.BAD -> look.danger
        Tone.OFF -> look.muted
    }

/** One line of a list. */
class Item(
    val title: String,
    val hint: String = "",
    val icon: ImageVector,
    val tone: Tone = Tone.PLAIN,
    val tag: String? = null,
    val share: Float? = null,
    val menu: List<Act> = emptyList(),
    /** Above which others it stands. */
    val group: String? = null,
    val open: (() -> Unit)? = null,
)

@Composable
fun ItemRow(item: Item, modifier: Modifier = Modifier) {
    val shell = shell
    val open = item.open ?: if (item.menu.isNotEmpty()) ({ shell.menu(item.title, item.menu) }) else null
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp)
            .then(if (open != null) Modifier.tap(onHold = if (item.menu.isNotEmpty()) ({ shell.menu(item.title, item.menu) }) else null, onTap = open) else Modifier.semantics(mergeDescendants = true) { })
            .padding(vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        IconTile(item.icon, tint = item.tone.ink)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(item.title, style = Type.row, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.hint.isNotEmpty()) Text(item.hint, color = look.muted, style = Type.small, maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (item.share != null) Meterline(item.share)
        }
        if (item.tag != null) Tag(item.tag, look.tile(item.tone.ink), if (item.tone == Tone.OFF) look.muted else item.tone.ink)
        if (item.menu.isNotEmpty()) IconButton(Icons.More, "Actions for ${item.title}", tint = look.muted) { shell.menu(item.title, item.menu) }
        else if (item.open != null) Pic(Icons.Next, look.muted, 18.dp)
    }
}

/** The items as rows of one card per group, as far down as they are looked at. */
fun LazyListScope.items(items: List<Item>) {
    var i = 0
    while (i < items.size) {
        val group = items[i].group
        var end = i
        while (end < items.size && items[end].group == group) end++
        if (group != null) item { CardTitle(group, Modifier.padding(horizontal = Sizes.edge)) }
        val from = i
        val last = end - 1
        item {
            Column(Modifier.padding(horizontal = Sizes.edge).fillMaxWidth().background(look.surface, Shapes.round).padding(horizontal = Sizes.pad, vertical = 4.dp)) {
                CompositionLocalProvider(LocalOnCard provides true) {
                    for (at in from..last) ItemRow(items[at], Modifier.divided(at < last, 54.dp))
                }
            }
        }
        i = end
    }
}

/**
 * A page that is nothing but a list: most of what a server manages is one. [add] stands at the top, [bulk] below
 * the list.
 */
fun Shell.list(
    title: String, key: String, empty: String, add: List<Act> = emptyList(), bulk: List<Act> = emptyList(), every: Long = 0, load: (Api) -> List<Item>,
) = go("list/$key") { ListScreen(title, key, empty, add, bulk, every, load) }

@Composable
private fun ListScreen(title: String, key: String, empty: String, add: List<Act>, bulk: List<Act>, every: Long, get: (Api) -> List<Item>) {
    val shell = shell
    val loaded = load("list/$key", every, get = get)
    Screen(
        title, loaded,
        actions = {
            if (add.size == 1) IconButton(add[0].icon, add[0].label, onClick = add[0].run)
            else if (add.isNotEmpty()) IconButton(Icons.Plus, "Add") { shell.menu("Add", add) }
            if (bulk.isNotEmpty()) IconButton(Icons.More, "More") { shell.menu(title, bulk) }
        },
    ) { items ->
        if (items.isEmpty()) item { Empty(Icons.List, "Nothing here", empty) }
        items(items)
    }
}
