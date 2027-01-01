package at.linuxio.pylon.ui

import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.part
import at.linuxio.pylon.api.text
import java.net.URLDecoder

// Images that set themselves up when they start for the first time read from a small drive what to become.

private val nic = Regex("net(\\d+)")

fun Shell.cloudInit(guest: Guest) = list(
    "Cloud-init of ${guest.label}", "cloud/${guest.vmid}", "",
    bulk = listOf(
        Act("Write the drive anew", Icons.Restart, "With what is set here. The machine reads it at its next start") { act("Writing the cloud-init drive") { it.put("${guest.path}/cloudinit"); null } },
    ),
) { api ->
    val config = api.get("${guest.path}/config").obj.mapValues { it.value.text.orEmpty() }
    val drive = config.entries.firstOrNull { "cloudinit" in it.value.substringBefore(',') }
    val keys = config["sshkeys"]?.let { URLDecoder.decode(it, "UTF-8") }.orEmpty().lines().filter { it.isNotBlank() }
    val edit = { editCloud(guest) }
    listOf(
        if (drive != null) Item("Drive ${drive.key}", drive.value.substringBefore(','), Icons.Disc, Tone.OK, group = "Drive")
        else Item("There is no drive", "Without one the machine does not get to know any of this", Icons.Disc, Tone.WARN, group = "Drive", open = { addCloudDrive(guest) }),
        Item("User", config["ciuser"] ?: "that of the image", Icons.Users, group = "Settings", open = edit),
        Item("Password", if ("cipassword" in config) "set" else "none", Icons.Key, group = "Settings", open = edit),
        Item("SSH keys", if (keys.isEmpty()) "none" else keys.joinToString("\n") { key -> key.split(' ').let { it.getOrNull(2) ?: it.first() } }, Icons.Key, group = "Settings", open = edit),
        Item("DNS", words(config["searchdomain"], config["nameserver"]).ifEmpty { "that of the node" }, Icons.Network, group = "Settings", open = edit),
        Item("Upgrade packages at the first start", if (config["ciupgrade"] == "0") "no" else "yes", Icons.Download, group = "Settings", open = edit),
    ) + config.keys.mapNotNull { nic.matchEntire(it)?.groupValues?.get(1) }.sortedBy { it.toInt() }.map {
        Item("net$it", config["ipconfig$it"]?.replace(",", ", ") ?: "no address is set", Icons.Network, group = "Addresses", open = edit)
    }
}

private fun Shell.addCloudDrive(guest: Guest) = form(
    "Add a cloud-init drive", "Add",
    ask = { _ -> listOf(In("storage", "Storage", Kind.CHOICE, required = true, from = { a, _ -> storages(a, guest.node, "images") })) },
) { api, v ->
    val used = api.get("${guest.path}/config").obj.keys
    val free = listOf("ide2", "ide0", "ide1", "ide3", "scsi1", "scsi2", "scsi3").first { it !in used }
    api.put("${guest.path}/config", free to "${v["storage"]}:cloudinit")
    null
}

private fun Shell.editCloud(guest: Guest) = form(
    "Cloud-init", "Save", note = "It counts when the machine starts the next time.",
    ask = { api ->
        val config = api.get("${guest.path}/config").obj.mapValues { it.value.text.orEmpty() }
        listOf(
            In("ciuser", "User", value = config["ciuser"].orEmpty(), hint = "Empty for that of the image"),
            In("cipassword", "Password", Kind.SECRET, hint = if ("cipassword" in config) "Empty keeps the one that is set" else null),
            In("sshkeys", "SSH public keys", Kind.LINES, config["sshkeys"]?.let { URLDecoder.decode(it, "UTF-8") }.orEmpty().trim(), "One in each line"),
            In("searchdomain", "Search domain", value = config["searchdomain"].orEmpty()),
            In("nameserver", "DNS servers", value = config["nameserver"].orEmpty(), hint = "Separated by spaces"),
        ) + config.keys.mapNotNull { nic.matchEntire(it)?.groupValues?.get(1) }.sortedBy { it.toInt() }.map {
            In("ipconfig$it", "Addresses of net$it", value = config["ipconfig$it"].orEmpty(), hint = "ip=dhcp, or ip=192.168.1.50/24,gw=192.168.1.1")
        } + switch("ciupgrade", "Upgrade packages at the first start", config["ciupgrade"] != "0")
    },
) { api, v ->
    val before = api.get("${guest.path}/config").obj.keys
    val kept = v.keys - "ciupgrade"
    val gone = kept.filter { it != "cipassword" && v.opt(it) == null && it in before }
    val values = kept.map { key -> key to v.opt(key)?.trim()?.let { if (key == "sshkeys") part(it) else it } }.toTypedArray()
    api.put("${guest.path}/config", *values, "ciupgrade" to v.on("ciupgrade"), "delete" to gone.joinToString(",").ifEmpty { null })
    null
}
