package at.linuxio.pylon.ui

import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.str

// What the server has to choose from.

fun nodes(api: Api): List<Choice> = api.get("cluster/resources", "type" to "node").list
    .filter { it.str("status") == "online" }.map { Choice(it.str("node")) }.sortedBy { it.value }

/** The storages of a node that may hold [content]: "images", "rootdir", "backup", "iso", "vztmpl". */
fun storages(api: Api, node: String, content: String): List<Choice> =
    api.get("nodes/$node/storage", "content" to content, "enabled" to true).list
        .filter { it.bool("active", true) }.sortedBy { it.str("storage") }
        .map { Choice(it.str("storage"), words(it.str("storage"), it.opt("avail")?.let { _ -> "${size(it.long("avail"))} free" })) }

fun volumes(api: Api, node: String, content: String): List<Choice> =
    storages(api, node, content).flatMap { storage ->
        api.get("nodes/$node/storage/${storage.value}/content", "content" to content).list
            .map { it.str("volid") }.sorted().map { Choice(it, it.substringAfter('/')) }
    }

fun bridges(api: Api, node: String): List<Choice> = api.get("nodes/$node/network", "type" to "any_bridge").list
    .sortedBy { it.str("iface") }.map { Choice(it.str("iface"), words(it.str("iface"), it.opt("comments")?.trim())) }

/** Storages that keep a disk as a file, where the format decides whether there can be snapshots. */
private val files = setOf("dir", "nfs", "cifs", "cephfs", "glusterfs", "btrfs")

/** How a new disk of a machine is asked for: on a storage of files as qcow2, as the web interface does. */
fun newDisk(api: Api, node: String, storage: String, gib: String): String {
    val type = api.get("nodes/$node/storage", "storage" to storage).list.firstOrNull { it.str("storage") == storage }?.str("type")
    return "$storage:$gib" + if (type in files && type != "btrfs") ",format=qcow2" else ""
}
