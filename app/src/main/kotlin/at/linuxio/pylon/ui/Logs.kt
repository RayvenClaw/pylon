package at.linuxio.pylon.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import at.linuxio.pylon.api.Api

/** A long text, opened at its end. */
@Composable
fun LogPage(title: String, key: String, get: (Api) -> List<String>) {
    val shell = shell
    val loaded = load(key, get = get)
    val value = loaded.value
    val list = rememberLazyListState()
    LaunchedEffect(value != null) { if (value != null) list.scrollToItem(value.size) }
    Column(Modifier.fillMaxSize()) {
        TopBar(title, { shell.nav.back() }) { IconButton(Icons.Restart, "Load again") { shell.refresh() } }
        BusyLine(loaded.busy)
        loaded.error?.let { Failure(it) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Sizes.pad), list) {
            items(value?.size ?: 0) { Text(value!![it], style = Type.small.copy(fontFamily = FontFamily.Monospace)) }
        }
    }
}
