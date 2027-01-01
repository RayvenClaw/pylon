package at.linuxio.pylon.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.part
import at.linuxio.pylon.api.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

fun Shell.storageItem(node: String, row: JsonObject): Item {
    val name = row.str("storage")
    // /cluster/resources and /nodes/…/storage name the same things differently
    val used = if ("maxdisk" in row) row.long("disk") else row.long("used")
    val total = if ("maxdisk" in row) row.long("maxdisk") else row.long("total")
    val active = row.str("status") == "available" || row.bool("active")
    val type = row.opt("plugintype") ?: row.str("type")
    val content = row.str("content")
    return Item(
        name, words(node, type, if (total > 0) usage(used, total) else if (active) null else "not available"),
        if (type == "pbs") Icons.Backup else Icons.Disk, if (active) Tone.PLAIN else Tone.OFF,
        share = if (total > 0) share(used, total) else null,
        open = { if (active) go("storage/$node/$name") { StoragePage(node, name, content) } else say("$name is not available on $node") },
    )
}

fun Shell.storages(node: String? = null) = list(
    node?.let { "Storage of $it" } ?: "Storage", "storages/${node.orEmpty()}", "No storage.",
    add = listOfNotNull(Act("Add a storage", Icons.Plus) { addStorage() }.takeIf { node == null }),
    bulk = listOf(Act("Storage configuration", Icons.Gear) { storageConfig() }),
) { api ->
    if (node != null) api.get("nodes/$node/storage").list.sortedBy { it.str("storage") }.map { storageItem(node, it) }
    else api.get("cluster/resources", "type" to "storage").list.sortedWith(compareBy({ it.str("storage") }, { it.str("node") })).map { storageItem(it.str("node"), it) }
}

/** What a storage of each kind usually holds. */
private val usual = mapOf(
    "dir" to "images,rootdir,iso,vztmpl,backup", "nfs" to "images,rootdir,iso,vztmpl,backup", "cifs" to "images,rootdir,iso,vztmpl,backup",
    "pbs" to "backup", "lvmthin" to "images,rootdir", "zfspool" to "images,rootdir",
)

private fun Shell.addStorage() = form(
    "Add a storage", "Add", note = "It is set up for the whole cluster. Nothing is formatted: the folder, share, pool or datastore has to be there.",
    ask = { _ ->
        fun only(vararg types: String): (Map<String, String>) -> Boolean = { it["type"] in types }
        listOf(
            choice("type", "Kind", "dir", "dir" to "Folder on the nodes", "nfs" to "NFS", "cifs" to "SMB/CIFS", "pbs" to "Proxmox Backup Server", "lvmthin" to "LVM thin pool", "zfspool" to "ZFS pool"),
            In("storage", "Name", required = true, hint = "Letters, digits, - and _"),
            In("path", "Folder", required = true, hint = "e.g. /mnt/data", shown = only("dir")),
            switch("is_mountpoint", "Something is mounted there", false, "Then it is used only while it is mounted", only("dir")),
            In("server", "Server", required = true, hint = "Address or name", shown = only("nfs", "cifs", "pbs")),
            In("export", "Export", required = true, hint = "e.g. /srv/pve", shown = only("nfs")),
            In("share", "Share", required = true, shown = only("cifs")),
            In("datastore", "Datastore", required = true, shown = only("pbs")),
            In("namespace", "Namespace", hint = "Empty for the root", shown = only("pbs")),
            In("username", "User", hint = "e.g. backup@pbs, or a token backup@pbs!pve", required = true, shown = only("pbs")),
            In("user", "User", hint = "Empty for a guest", shown = only("cifs")),
            In("password", "Password", Kind.SECRET, shown = only("cifs", "pbs")),
            In("fingerprint", "Fingerprint", hint = "SHA-256, if it signs its own certificate", shown = only("pbs")),
            In("vgname", "Volume group", required = true, shown = only("lvmthin")),
            In("thinpool", "Thin pool", required = true, shown = only("lvmthin")),
            In("pool", "Pool", required = true, hint = "e.g. tank or rpool/data", shown = only("zfspool")),
            In("content", "Holds", hint = "Empty: what this kind usually holds. Else some of images, rootdir, iso, vztmpl, backup, snippets, import"),
            In("nodes", "Only on these nodes", hint = "Separated by commas. Empty for all"),
        )
    },
) { api, v ->
    val type = v["type"]!!
    val asIs = listOf("storage", "path", "server", "export", "share", "datastore", "namespace", "password", "fingerprint", "vgname", "thinpool", "pool", "nodes").map { it to v.opt(it)?.trim() }
    api.post(
        "storage", "type" to type, *asIs.toTypedArray(), "username" to (v.opt("username") ?: v.opt("user")), "is_mountpoint" to v.on("is_mountpoint").takeIf { it },
        "content" to (v.opt("content") ?: usual[type]),
    )
    null
}

/** What the datacenter has set up, as opposed to what is in it. */
private fun Shell.storageConfig() = list("Storage configuration", "storageConfig", "No storage is set up.") { api ->
    api.get("storage").list.map { s ->
        val name = s.str("storage")
        val off = s.bool("disable")
        Item(
            name, words(s.str("type"), s.str("content"), s.opt("path") ?: s.opt("server") ?: s.opt("vgname") ?: s.opt("pool"), s.opt("nodes")?.let { "only $it" }),
            Icons.Disk, if (off) Tone.OFF else Tone.PLAIN, tag = if (off) "disabled" else null,
            menu = listOf(
                Act(if (off) "Enable" else "Disable", Icons.Power) { act("Changing $name") { it.put("storage/$name", "disable" to !off); null } },
                Act("Change the content types", Icons.List) {
                    question = Question("Content of $name", field = "Types, separated by commas", start = s.str("content"), typed = Typed.CODE) { content ->
                        act("Changing $name") { it.put("storage/$name", "content" to content.trim()); null }
                    }
                },
                Act("Remove from the configuration", Icons.Trash, danger = true) {
                    confirm("Remove the storage $name?", "The data on it stays; the cluster only forgets it.", "Remove") { act("Removing $name") { it.delete("storage/$name"); null } }
                },
            ),
        )
    }
}

private val contents = listOf("backup" to "Backups", "iso" to "ISO images", "vztmpl" to "Templates", "images" to "VM disks", "rootdir" to "Containers", "import" to "Imports", "snippets" to "Snippets")

/** What lies on a storage, one kind at a time. */
@Composable
fun StoragePage(node: String, storage: String, holds: String) {
    val shell = shell
    val context = LocalContext.current
    val kinds = contents.filter { holds.isEmpty() || it.first in holds.split(',') }
    var at by rememberSaveable { mutableStateOf(0) }
    val kind = kinds.getOrNull(at)?.first ?: "backup"
    val loaded = load("content/$node/$storage/$kind", every = 15000) { api ->
        api.get("nodes/$node/storage/$storage/content", "content" to kind).list.sortedByDescending { it.long("ctime") }
    }
    var sent by remember { mutableStateOf<Float?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val server = shell.server ?: return@rememberLauncherForActivityResult
        val (name, length) = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) (it.getString(0) ?: "") to it.getLong(1) else null
        } ?: return@rememberLauncherForActivityResult shell.say("This file cannot be read")
        val resolver = context.applicationContext.contentResolver
        sent = 0f
        shell.app.work.launch {
            try {
                val api = shell.app.hub.api(server.id)
                withContext(Dispatchers.IO) {
                    api.upload("nodes/$node/storage/$storage/upload", listOf("content" to kind), name, length, { resolver.openInputStream(uri)!! }) { done ->
                        sent = if (length > 0) done.toFloat() / length else 0f
                    }
                }
                shell.say("$name uploaded")
                shell.refresh()
            } catch (e: Exception) {
                shell.fail(e, server)
            } finally {
                sent = null
            }
        }
    }
    Screen(
        storage, loaded,
        actions = {
            IconButton(Icons.Pulse, "History") { shell.spaceHistory(storage, storageSource(node, storage), storageGraphs) }
            if (kind == "iso" || kind == "vztmpl") IconButton(Icons.Plus, "Add a file") {
                shell.menu(
                    "Add to $storage",
                    listOfNotNull(
                        Act("Upload from this phone", Icons.Upload) { pick.launch(arrayOf("*/*")) },
                        Act("Download from a URL", Icons.Download, "The node fetches it") { shell.downloadUrl(node, storage, kind) },
                        Act("Container templates", Icons.Cube, "From the list of Proxmox") { shell.templates(node, storage) }.takeIf { kind == "vztmpl" },
                    ),
                )
            }
        },
        head = {
            if (kinds.size > 1) Tabs(kinds.map { it.second }, at) { at = it }
            sent?.let { Muted("Uploading ${percent(it.toDouble())}. Keep the app open.", Modifier.padding(horizontal = Sizes.pad)); Meterline(it) }
        },
    ) { files ->
        if (files.isEmpty()) item { Empty(Icons.Folder, "Nothing here", "There is no file of this kind on $storage.") }
        items(
            files.map { file ->
                val volid = file.str("volid")
                val name = volid.substringAfter(':').substringAfter('/')
                if (kind == "backup") shell.backupItem(node, storage, file)
                else Item(
                    name, words(size(file.long("size")), file.opt("vmid")?.let { "guest $it" }, file.opt("ctime")?.let { moment(file.long("ctime")) }),
                    if (kind == "iso") Icons.Disc else if (kind == "vztmpl") Icons.Cube else Icons.Disk,
                    // disks are deleted from the guest they belong to
                    menu = if (kind == "images" || kind == "rootdir") emptyList() else listOf(
                        Act("Delete", Icons.Trash, danger = true) {
                            shell.confirm("Delete $name?", "From $storage.", "Delete") { shell.act("Deleting $name") { it.delete("nodes/$node/storage/$storage/content/${part(volid)}") } }
                        },
                    ),
                )
            },
        )
    }
}

private fun Shell.downloadUrl(node: String, storage: String, kind: String) = form(
    "Download from a URL", "Download", "Downloading to $storage",
    ask = { _ ->
        listOf(
            In("url", "URL", required = true),
            In("filename", "Save as", hint = "Empty takes the name from the URL"),
            choice("algorithm", "Checksum", "", "" to "None", "sha256" to "SHA-256", "sha512" to "SHA-512", "sha1" to "SHA-1", "md5" to "MD5"),
            In("checksum", "Expected checksum", shown = { !it["algorithm"].isNullOrEmpty() }, required = true),
        )
    },
) { api, v ->
    val url = v["url"]!!.trim()
    api.post(
        "nodes/$node/storage/$storage/download-url", "url" to url, "content" to kind,
        "filename" to (v.opt("filename") ?: url.substringBefore('?').trimEnd('/').substringAfterLast('/')),
        "checksum-algorithm" to v.opt("algorithm"), "checksum" to v.opt("checksum"),
    )
}

private fun Shell.templates(node: String, storage: String) = list("Container templates", "aplinfo/$node", "The list is empty. The node fetches it once a day.") { api ->
    api.get("nodes/$node/aplinfo").list.sortedWith(compareBy({ it.str("section") }, { it.str("template") })).map { t ->
        val template = t.str("template")
        Item(
            t.str("package"), words(t.str("version"), t.opt("headline")), Icons.Cube, group = t.str("section"),
            open = { confirm("Download $template?", "To $storage on $node.", "Download", danger = false) { act("Downloading $template") { it.post("nodes/$node/aplinfo", "storage" to storage, "template" to template) } } },
        )
    }
}
