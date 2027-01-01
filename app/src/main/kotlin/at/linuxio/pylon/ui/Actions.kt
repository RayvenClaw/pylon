package at.linuxio.pylon.ui

import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.num
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.part
import at.linuxio.pylon.api.str
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.children
import at.linuxio.pylon.api.child

// What is done with a guest as a whole: moved, copied, saved, brought back.

fun Shell.migrate(guest: Guest, running: Boolean) = form(
    "Migrate ${guest.label}", "Migrate", "Migrating ${guest.label}",
    ask = { api ->
        val warnings = mutableListOf<String>()
        if (guest.vm) {
            val check = runCatching { api.get("${guest.path}/migrate").obj }.getOrNull()
            val disks = check?.children("local_disks").orEmpty().map { it.str("volid") }
            if (disks.isNotEmpty()) warnings += "Has disks only on ${guest.node}: ${disks.joinToString()}. They are copied, which takes a while."
            val bound = (check?.get("local_resources") as? kotlinx.serialization.json.JsonArray).orEmpty().map { it.toString().trim('"') }
            if (bound.isNotEmpty()) warnings += "Tied to hardware of this node: ${bound.joinToString()}"
        } else if (running) warnings += "A running container is stopped, moved and started again."
        listOf(
            In("target", "To node", Kind.CHOICE, required = true, hint = warnings.joinToString("\n").ifEmpty { null }, from = { a, _ -> nodes(a).filter { it.value != guest.node } }),
            switch("online", "While it keeps running", running && guest.vm) { guest.vm && running },
            switch("local", "Copy its local disks", true) { guest.vm },
            In("storage", "Storage on the target", Kind.CHOICE, hint = "For copied disks. None keeps the storage's name.", on = listOf("target"), from = { a, v ->
                v["target"].orEmpty().let { if (it.isEmpty()) emptyList() else storages(a, it, if (guest.vm) "images" else "rootdir") }
            }),
        )
    },
) { api, v ->
    if (guest.vm) api.post(
        "${guest.path}/migrate", "target" to v["target"], "online" to v.on("online").takeIf { it },
        "with-local-disks" to v.on("local").takeIf { it }, "targetstorage" to v.opt("storage"),
    ) else api.post("${guest.path}/migrate", "target" to v["target"], "restart" to running.takeIf { it }, "target-storage" to v.opt("storage"))
}

fun Shell.clone(guest: Guest, template: Boolean) = form(
    "Clone ${guest.label}", "Clone", "Cloning ${guest.label}",
    ask = { api ->
        listOf(
            number("newid", "ID of the copy", api.get("cluster/nextid").let { (it as kotlinx.serialization.json.JsonPrimitive).content }, required = true),
            In("name", if (guest.vm) "Name" else "Hostname", value = "${guest.label}-copy"),
            In("target", "On node", Kind.CHOICE, guest.node, hint = "Another node needs shared storage", required = true, from = { a, _ -> nodes(a) }),
            switch("full", "Full copy", !template, "Without it the copy shares the template's disks") { template },
            In("storage", "Storage", Kind.CHOICE, hint = "None keeps that of the original", on = listOf("target"), from = { a, v ->
                storages(a, v["target"] ?: guest.node, if (guest.vm) "images" else "rootdir")
            }, shown = { !template || it["full"] == "1" }),
        )
    },
) { api, v ->
    api.post(
        "${guest.path}/clone", "newid" to v["newid"], (if (guest.vm) "name" else "hostname") to v.opt("name"),
        "target" to v["target"].takeIf { it != guest.node }, "full" to (if (template) v.on("full") else true), "storage" to v.opt("storage"),
    )
}

fun Shell.backupNow(node: String, vmid: Long, name: String) = form(
    "Back up $name", "Back up", "Backing up $name",
    ask = { api ->
        listOf(
            In("storage", "Storage", Kind.CHOICE, required = true, from = { a, _ -> storages(a, node, "backup") }),
            choice("mode", "Mode", "snapshot", "snapshot" to "Snapshot: keeps running", "suspend" to "Suspend: a short pause", "stop" to "Stop: most consistent"),
            choice("compress", "Compression", "zstd", "zstd" to "ZSTD", "gzip" to "GZIP", "lzo" to "LZO", "0" to "None"),
            In("notes", "Notes", value = "{{guestname}}"),
            switch("protected", "Protect it from being pruned", false),
        )
    },
) { api, v ->
    api.post(
        "nodes/$node/vzdump", "vmid" to vmid, "storage" to v["storage"], "mode" to v["mode"], "compress" to v["compress"],
        "notes-template" to v.opt("notes"), "protected" to v.on("protected").takeIf { it }, "remove" to 0,
    )
}

fun Shell.takeSnapshot(guest: Guest) = form(
    "Snapshot of ${guest.label}", "Take snapshot",
    ask = { _ ->
        listOf(
            In("snapname", "Name", required = true, value = "snap${System.currentTimeMillis() / 1000 % 1_000_000}", hint = "Letters, digits, - and _"),
            In("description", "Description", Kind.LINES),
            switch("vmstate", "With the memory", false, "A running machine continues from that very moment") { guest.vm },
        )
    },
) { api, v ->
    api.post("${guest.path}/snapshot", "snapname" to v["snapname"]!!.trim(), "description" to v.opt("description"), "vmstate" to v.on("vmstate").takeIf { it })
}

fun Shell.snapshots(guest: Guest) = list(
    "Snapshots of ${guest.label}", "snapshots/${guest.vmid}", "A snapshot keeps the state of the disks, to return to it.",
    add = listOf(Act("Take a snapshot", Icons.Plus) { takeSnapshot(guest) }),
) { api ->
    api.get("${guest.path}/snapshot").list.filter { it.str("name") != "current" }.sortedByDescending { it.long("snaptime") }.map { snap ->
        val name = snap.str("name")
        Item(
            name, words(moment(snap.long("snaptime")), if (snap.bool("vmstate")) "with memory" else null, snap.opt("description")?.trim()), Icons.Camera2,
            menu = listOf(
                Act("Roll back to it", Icons.Restart, danger = true) {
                    confirm("Roll back to $name?", "Everything since ${moment(snap.long("snaptime"))} is lost.", "Roll back") {
                        act("Rolling back ${guest.label}") { it.post("${guest.path}/snapshot/$name/rollback") }
                    }
                },
                Act("Delete", Icons.Trash, danger = true) {
                    confirm("Delete the snapshot $name?", "The guest stays as it is.", "Delete") { act("Deleting $name") { it.delete("${guest.path}/snapshot/$name") } }
                },
            ),
        )
    }
}

/** The backups of one guest, on all storages of its node. */
fun Shell.backups(guest: Guest) = list(
    "Backups of ${guest.label}", "backups/${guest.vmid}", "There is no backup of this guest yet.",
    add = listOf(Act("Back up now", Icons.Plus) { backupNow(guest.node, guest.vmid, guest.label) }),
) { api ->
    storages(api, guest.node, "backup").flatMap { storage ->
        api.get("nodes/${guest.node}/storage/${storage.value}/content", "content" to "backup", "vmid" to guest.vmid).list.map { storage.value to it }
    }.sortedByDescending { it.second.long("ctime") }.map { (storage, file) -> backupItem(guest.node, storage, file) }
}

fun Shell.backupItem(node: String, storage: String, file: kotlinx.serialization.json.JsonObject): Item {
    val volid = file.str("volid")
    val vmid = file.long("vmid")
    val protected = file.bool("protected")
    val at = "nodes/$node/storage/$storage/content/${part(volid)}"
    val container = file.str("subtype") == "lxc" || "lxc" in file.str("format") || "/ct/" in volid || "vzdump-lxc" in volid
    return Item(
        moment(file.long("ctime")), words("${if (container) "CT" else "VM"} $vmid", size(file.long("size")), storage, file.opt("notes")?.trim(), file.child("verification").opt("state")?.let { "verify $it" }),
        Icons.Backup, tag = if (protected) "protected" else null,
        menu = listOfNotNull(
            Act("Restore", Icons.Restart) { restore(node, volid, vmid, container) },
            Act("Single files", Icons.Folder, "Look into it and save files on this phone") { files(node, storage, volid, moment(file.long("ctime"))) }.takeIf { file.str("format").startsWith("pbs") },
            Act(if (protected) "Remove protection" else "Protect", Icons.Shield) { act("Changing the protection") { it.put(at, "protected" to !protected); null } },
            Act("Edit notes", Icons.Edit) {
                question = Question("Notes", field = "Notes", start = file.str("notes")) { text -> act("Saving the notes") { it.put(at, "notes" to text); null } }
            },
            Act("Delete", Icons.Trash, danger = true) {
                confirm("Delete this backup?", volid, "Delete") { act("Deleting the backup") { it.delete(at) } }
            },
        ),
    )
}

fun Shell.restore(node: String, volid: String, vmid: Long, container: Boolean) = form(
    "Restore", "Restore", "Restoring $vmid", note = volid,
    ask = { api ->
        listOf(
            number("vmid", "As ID", "$vmid", required = true),
            In("storage", "Storage", Kind.CHOICE, hint = "None restores to where it was", from = { a, _ -> storages(a, node, if (container) "rootdir" else "images") }),
            switch("force", "Overwrite if the ID is taken", false, "The guest with this ID and its disks are replaced"),
            switch("unique", "New MAC addresses", false, "For a copy that runs beside the original"),
            switch("start", "Start afterwards", false),
        )
    },
) { api, v ->
    val common = arrayOf("vmid" to v["vmid"], "storage" to v.opt("storage"), "force" to v.on("force").takeIf { it }, "unique" to v.on("unique").takeIf { it }, "start" to v.on("start").takeIf { it })
    if (container) api.post("nodes/$node/lxc", "ostemplate" to volid, "restore" to 1, *common)
    else api.post("nodes/$node/qemu", "archive" to volid, *common)
}

fun Shell.addToHa(sid: String) = form(
    "High availability", "Add", "Adding $sid to high availability", note = "The cluster restarts it on another node if its node fails.",
    ask = { _ ->
        listOf(
            In("sid", "Resource", value = sid, required = true, hint = "vm:ID or ct:ID"),
            choice("state", "Wanted state", "started", "started" to "Started", "stopped" to "Stopped", "ignored" to "Ignored", "disabled" to "Disabled"),
            number("max_restart", "Restarts on the same node", "1"),
            number("max_relocate", "Moves to other nodes", "1"),
            In("comment", "Comment"),
        )
    },
) { api, v ->
    api.post("cluster/ha/resources", "sid" to v["sid"], "state" to v["state"], "max_restart" to v.opt("max_restart"), "max_relocate" to v.opt("max_relocate"), "comment" to v.opt("comment"))
}
