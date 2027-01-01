package at.linuxio.pylon.ui

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

// Single files out of a backup that lies on a Backup Server.

fun Shell.files(node: String, storage: String, volid: String, title: String, path: String = "/") =
    go("files/$volid/$path") { FilesPage(node, storage, volid, title, path) }

/** One folder of a backup. [path] is how the server names it, which is not how it is read. */
@Composable
private fun FilesPage(node: String, storage: String, volid: String, title: String, path: String) {
    val shell = shell
    val context = LocalContext.current
    val at = "nodes/$node/storage/$storage/file-restore"
    val loaded = load("files/$volid/$path") { api -> api.get("$at/list", "volume" to volid, "filepath" to path).list }
    // what is to be saved, while the phone asks where
    var wanted by rememberSaveable { mutableStateOf<String?>(null) }
    // how long it has to be; -1 for a folder, of which nobody knows
    var length by rememberSaveable { mutableStateOf(-1L) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val file = wanted
        val whole = length
        val server = shell.server
        wanted = null
        if (uri == null || file == null || server == null) return@rememberLauncherForActivityResult
        val resolver = context.applicationContext.contentResolver
        shell.app.work.launch {
            shell.say("Fetching the file…")
            try {
                withContext(Dispatchers.IO) {
                    var told = 0L
                    var all = 0L
                    (resolver.openOutputStream(uri, "wt") ?: throw IOException("The file cannot be written")).use { to ->
                        shell.app.hub.api(server.id).download("$at/download", listOf("volume" to volid, "filepath" to file), to) { got ->
                            all = got
                            if (got - told >= 1 shl 20) {
                                told = got
                                shell.app.work.launch { shell.say("Fetching the file: ${size(got)}…") }
                            }
                        }
                    }
                    // what the server fails to read it sends as a success, only shorter
                    if (if (whole >= 0) all != whole else all == 0L) throw IOException("The server sent only ${size(all)} of it")
                }
                shell.say("The file is saved")
            } catch (e: Exception) {
                // half a file must not pass for a whole one
                withContext(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(resolver, uri) } }
                shell.fail(e, server)
            }
        }
    }
    Screen(title, loaded) { files ->
        if (path == "/") item { Muted("A file is saved on this phone as it is, a folder as a ZIP.", Modifier.padding(horizontal = Sizes.pad)) }
        if (files.isEmpty()) item { Empty(Icons.Folder, "Nothing here", "This folder is empty.") }
        items(
            files.sortedWith(compareBy({ it.bool("leaf") }, { it.str("text").lowercase() })).map { file ->
                val name = file.str("text")
                val key = file.str("filepath")
                val leaf = file.bool("leaf")
                val plain = file.str("type") == "f"
                fun fetch(to: String) {
                    wanted = key
                    length = if (plain) file.long("size") else -1
                    runCatching { save.launch(to) }.onFailure { shell.say("No app can save files here") }
                }
                val open = { shell.files(node, storage, volid, name, key) }
                Item(
                    name, words(if (plain) size(file.long("size")) else null, file.opt("mtime")?.let { moment(file.long("mtime")) }, if (file.str("type") == "l") "link" else null),
                    if (leaf) Icons.Doc else Icons.Folder, if (leaf && !plain) Tone.OFF else Tone.PLAIN,
                    // a part of a disk is no folder of a file system, and cannot be fetched as one
                    menu = if (file.str("type") != "d") emptyList() else listOf(Act("Open", Icons.Folder, run = open), Act("Save as a ZIP", Icons.Download) { fetch("$name.zip") }),
                    open = if (!leaf) open else if (plain) ({ fetch(name) }) else null,
                )
            },
        )
    }
}
