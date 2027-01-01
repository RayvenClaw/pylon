package at.linuxio.pylon.ui

import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.opt
import at.linuxio.pylon.api.str
import at.linuxio.pylon.api.text

// The hardware and the options of a guest, as its configuration says them.

/** "virtio=AA:BB,bridge=vmbr0" as parts, in their order. A first part without "=" keeps the empty name. */
fun parts(value: String): LinkedHashMap<String, String> {
    val all = LinkedHashMap<String, String>()
    for ((i, piece) in value.split(',').filter { it.isNotEmpty() }.withIndex()) {
        if ('=' in piece) all[piece.substringBefore('=')] = piece.substringAfter('=') else all[if (i == 0) "" else piece] = piece
    }
    return all
}

fun joined(parts: Map<String, String>): String = parts.entries.joinToString(",") { (key, value) -> if (key.isEmpty()) value else "$key=$value" }

private val disk = Regex("(scsi|virtio|sata|ide|efidisk|tpmstate|unused)\\d+|rootfs|mp\\d+")
private val nic = Regex("net\\d+")
private val device = Regex("(usb|hostpci|serial)\\d+")
private fun config(api: Api, guest: Guest) = api.get("${guest.path}/config").obj.mapValues { it.value.text.orEmpty() }

/** Keys whose change waits for the next start. */
private fun pending(api: Api, guest: Guest): Set<String> = runCatching {
    api.get("${guest.path}/pending").list.filter { "pending" in it || "delete" in it }.map { it.str("key") }.toSet()
}.getOrDefault(emptySet())

private fun Shell.set(guest: Guest, doing: String, vararg params: Pair<String, Any?>) = act(doing) { it.put("${guest.path}/config", *params); null }

private fun Shell.remove(guest: Guest, key: String, what: String) =
    confirm("Remove $what?", if (disk.matches(key) && !key.startsWith("unused")) "The disk is detached and stays as \"unused\". It can be deleted there." else "", "Remove") {
        set(guest, "Removing $key", "delete" to key)
    }

/** A single value of the configuration, asked in a box. */
private fun Shell.value(guest: Guest, key: String, label: String, now: String, typed: Typed = Typed.CODE) {
    question = Question(label, field = label, start = now, typed = typed) {
        // an empty value is not one: what is emptied goes away
        if (it.isNotBlank()) set(guest, "Saving $key", key to it.trim()) else if (now.isNotEmpty()) set(guest, "Saving $key", "delete" to key)
    }
}

private fun Shell.pick(guest: Guest, key: String, label: String, now: String, vararg options: Pair<String, String>) =
    menu(label, options.map { (value, name) -> Act(name, Icons.List) { set(guest, "Saving $key", key to value) } }, options.indexOfFirst { it.first == now })

fun Shell.hardware(guest: Guest) = list(
    "Hardware of ${guest.label}", "hardware/${guest.vmid}", "Nothing is configured.",
    add = listOfNotNull(
        Act("Add a disk", Icons.Disk) { addDisk(guest) },
        Act("Add a network card", Icons.Network) { editNic(guest, null, "") },
        Act("Cloud-init", Icons.Gear, "Name, keys and addresses for images that set themselves up") { cloudInit(guest) }.takeIf { guest.vm },
        Act("Pass a USB device through", Icons.Key, "Plugged into the node") { addUsb(guest) }.takeIf { guest.vm },
        Act("Pass a PCI device through", Icons.Cpu, "Such as a graphics or network card") { addPci(guest) }.takeIf { guest.vm },
        Act("Add a serial port", Icons.Terminal, "For the serial terminal") { addSerial(guest) }.takeIf { guest.vm },
        Act("Add a CD drive", Icons.Disc) { editCd(guest, "ide2", "none") }.takeIf { guest.vm },
    ),
) { api ->
    val config = config(api, guest)
    val waiting = pending(api, guest)
    fun item(key: String, title: String, hint: String, icon: androidx.compose.ui.graphics.vector.ImageVector, group: String, menu: List<Act> = emptyList(), open: (() -> Unit)? = null) =
        Item(title, hint, icon, tag = if (key in waiting) "pending" else null, menu = menu, group = group, open = open)
    val base = buildList {
        val memory = config["memory"] ?: "512"
        add(item("memory", "Memory", "$memory MiB", Icons.Memory, "Machine", open = { value(guest, "memory", "Memory in MiB", memory.substringBefore(','), Typed.NUMBER) }))
        val cores = config["cores"] ?: "1"
        add(item("cores", "Cores", cores, Icons.Cpu, "Machine", open = { value(guest, "cores", "Cores", cores, Typed.NUMBER) }))
        if (guest.vm) {
            val sockets = config["sockets"] ?: "1"
            add(item("sockets", "Sockets", sockets, Icons.Cpu, "Machine", open = { value(guest, "sockets", "Sockets", sockets, Typed.NUMBER) }))
            val cpu = config["cpu"] ?: "kvm64"
            add(item("cpu", "Processor type", cpu, Icons.Cpu, "Machine", open = { value(guest, "cpu", "Processor type", cpu) }))
            add(item("bios", "Firmware", if (config["bios"] == "ovmf") "OVMF (UEFI)" else "SeaBIOS", Icons.Cpu, "Machine", open = { pick(guest, "bios", "Firmware", config["bios"] ?: "seabios", "seabios" to "SeaBIOS", "ovmf" to "OVMF (UEFI)") }))
            add(item("balloon", "Balloon minimum", config["balloon"]?.let { "$it MiB" } ?: "as much as the memory", Icons.Memory, "Machine", open = { value(guest, "balloon", "Minimum memory in MiB, 0 for no balloon", config["balloon"] ?: "0", Typed.NUMBER) }))
        } else {
            val swap = config["swap"] ?: "512"
            add(item("swap", "Swap", "$swap MiB", Icons.Memory, "Machine", open = { value(guest, "swap", "Swap in MiB", swap, Typed.NUMBER) }))
        }
    }
    val disks = config.filterKeys { disk.matches(it) }.toSortedMap().map { (key, value) ->
        val cd = "media=cdrom" in value
        val unused = key.startsWith("unused")
        val file = value.substringBefore(',')
        item(
            key, key, value.split(',').joinToString(", "), if (cd) Icons.Disc else Icons.Disk, "Disks",
            menu = listOfNotNull(
                Act("Change the disc", Icons.Disc) { editCd(guest, key, file) }.takeIf { cd && "cloudinit" !in value },
                Act("Options", Icons.Gear, "Cache, discard, backup") { diskOptions(guest, key) }.takeIf { !cd && !unused && !key.startsWith("efi") && !key.startsWith("tpm") },
                Act("Make larger", Icons.Plus) { resize(guest, key) }.takeIf { !cd && !unused },
                Act("Move to another storage", Icons.Move) { move(guest, key) }.takeIf { !cd && !unused && !key.startsWith("efi") },
                Act(if (unused) "Delete the disk" else if (cd) "Remove the drive" else "Detach", Icons.Trash, danger = true) {
                    if (unused) confirm("Delete $file?", "The data on this disk is destroyed.", "Delete") { set(guest, "Deleting $key", "delete" to key) }
                    else remove(guest, key, key)
                }.takeIf { key != "rootfs" },
            ),
        )
    }
    val nics = config.filterKeys { nic.matches(it) }.toSortedMap().map { (key, value) ->
        item(
            key, key, value.split(',').joinToString(", "), Icons.Network, "Network",
            menu = listOf(Act("Change", Icons.Edit) { editNic(guest, key, value) }, Act("Remove", Icons.Trash, danger = true) { remove(guest, key, key) }),
        )
    }
    val devices = config.filterKeys { device.matches(it) }.toSortedMap().map { (key, value) ->
        item(
            key, key, value.split(',').joinToString(", "), if (key.startsWith("usb")) Icons.Key else if (key.startsWith("serial")) Icons.Terminal else Icons.Cpu, "Devices",
            menu = listOf(Act("Remove", Icons.Trash, danger = true) { remove(guest, key, key) }),
        )
    }
    base + disks + nics + devices
}

/** How a disk is treated. What is not asked about stays as it was, and what is as Proxmox would have it is not named. */
private fun Shell.diskOptions(guest: Guest, key: String) = form(
    "Options of $key", "Save", note = "Some of it counts after the next start.",
    ask = { api ->
        val old = parts(config(api, guest)[key].orEmpty())
        val scsi = key.startsWith("scsi")
        if (guest.vm) listOfNotNull(
            choice("cache", "Cache", old["cache"].orEmpty(), "" to "Default (none)", "writeback" to "Write back: fast, less safe", "writethrough" to "Write through", "directsync" to "Direct sync", "unsafe" to "Write back, unsafe"),
            switch("discard", "Discard", old["discard"] == "on", "Gives space that was deleted in the machine back to the storage"),
            switch("ssd", "Show it as an SSD", old["ssd"] == "1").takeIf { !key.startsWith("virtio") },
            switch("iothread", "A thread of its own", old["iothread"] == "1", "Faster, with the VirtIO SCSI single controller").takeIf { scsi || key.startsWith("virtio") },
            switch("backup", "Part of backups", old["backup"] != "0"),
            switch("replicate", "Part of replication", old["replicate"] != "0"),
        ) else listOfNotNull(
            switch("backup", "Part of backups", old["backup"] == "1").takeIf { key != "rootfs" },
            switch("replicate", "Part of replication", old["replicate"] != "0"),
            switch("ro", "Read only", old["ro"] == "1").takeIf { key != "rootfs" },
        )
    },
) { api, v ->
    val next = parts(config(api, guest)[key] ?: throw java.io.IOException("$key is not there any more"))
    fun put(name: String, value: String?) = if (value == null) next.remove(name) else next.put(name, value)
    if ("cache" in v) put("cache", v.opt("cache"))
    if ("discard" in v) put("discard", "on".takeIf { v.on("discard") })
    for (name in listOf("ssd", "iothread", "ro")) if (name in v) put(name, "1".takeIf { v.on(name) })
    // on for the disks of machines, off for the mount points of containers
    if ("backup" in v) put("backup", if (guest.vm) "0".takeIf { !v.on("backup") } else "1".takeIf { v.on("backup") })
    if ("replicate" in v) put("replicate", "0".takeIf { !v.on("replicate") })
    api.put("${guest.path}/config", key to joined(next))
    null
}

private const val BOUND = "The guest then runs only on this node, and cannot be moved while it runs. Only root@pam may do this."

private fun free(api: Api, guest: Guest, name: String, count: Int): String {
    val used = config(api, guest).keys
    return (0 until count).map { "$name$it" }.firstOrNull { it !in used } ?: throw java.io.IOException("There is no place for another one")
}

private fun Shell.addUsb(guest: Guest) = form(
    "Pass a USB device through", "Add", note = BOUND,
    ask = { api ->
        // hubs are not things that somebody has plugged in
        val all = api.get("nodes/${guest.node}/hardware/usb").list.filter { it.long("class") != 9L }.map { usb ->
            val id = "${usb.str("vendid").removePrefix("0x")}:${usb.str("prodid").removePrefix("0x")}"
            Choice(id, words(listOfNotNull(usb.opt("manufacturer"), usb.opt("product")).joinToString(" ").ifEmpty { null }, id))
        }.distinctBy { it.value }
        if (all.isEmpty()) throw java.io.IOException("No USB device is plugged into ${guest.node}")
        listOf(In("host", "Device", Kind.CHOICE, required = true, choices = all), switch("usb3", "USB 3", false))
    },
) { api, v ->
    api.put("${guest.path}/config", free(api, guest, "usb", 5) to "host=${v["host"]}" + if (v.on("usb3")) ",usb3=1" else "")
    null
}

private fun Shell.addPci(guest: Guest) = form(
    "Pass a PCI device through", "Add", note = "$BOUND IOMMU has to be turned on in the node's firmware and kernel.",
    ask = { api ->
        val express = "q35" in config(api, guest)["machine"].orEmpty()
        val all = api.get("nodes/${guest.node}/hardware/pci").list.map { Choice(it.str("id"), words(it.opt("device_name") ?: it.opt("device"), it.opt("vendor_name"), it.str("id"), it.opt("iommugroup")?.takeIf { g -> g != "-1" }?.let { g -> "group $g" })) }
        if (all.isEmpty()) throw java.io.IOException("${guest.node} has no PCI device to give away")
        listOf(
            In("id", "Device", Kind.CHOICE, required = true, choices = all),
            switch("all", "All of its functions", false, "Such as the sound of a graphics card"),
            switch("pcie", "As PCI Express", express) { express },
            switch("gpu", "It is the main graphics card", false),
        )
    },
) { api, v ->
    val id = v["id"]!!.let { if (v.on("all")) it.substringBeforeLast('.') else it }
    api.put("${guest.path}/config", free(api, guest, "hostpci", 16) to id + (if (v.on("pcie")) ",pcie=1" else "") + if (v.on("gpu")) ",x-vga=1" else "")
    null
}

private fun Shell.addSerial(guest: Guest) = act("Adding a serial port") { api -> api.put("${guest.path}/config", free(api, guest, "serial", 4) to "socket"); null }

private fun Shell.resize(guest: Guest, key: String) {
    question = Question("Make $key larger", "A disk cannot be made smaller again.", "Resize", field = "Add how many GiB", typed = Typed.NUMBER) { more ->
        val add = more.trim().toIntOrNull() ?: return@Question say("Enter a whole number")
        act("Resizing $key") { it.put("${guest.path}/resize", "disk" to key, "size" to "+${add}G") }
    }
}

private fun Shell.move(guest: Guest, key: String) = form(
    "Move $key", "Move", "Moving $key",
    ask = { _ ->
        listOf(
            In("storage", "To storage", Kind.CHOICE, required = true, from = { a, _ -> storages(a, guest.node, if (guest.vm) "images" else "rootdir") }),
            switch("delete", "Delete the old disk afterwards", false),
        )
    },
) { api, v ->
    api.post(
        "${guest.path}/${if (guest.vm) "move_disk" else "move_volume"}", (if (guest.vm) "disk" else "volume") to key,
        "storage" to v["storage"], "delete" to v.on("delete").takeIf { it },
    )
}

private fun Shell.addDisk(guest: Guest) = form(
    "Add a disk", "Add", "Adding a disk",
    ask = { api ->
        val used = config(api, guest).keys
        val free = if (guest.vm) listOf("scsi", "virtio", "sata").flatMap { bus -> (0..5).map { "$bus$it" } }.filter { it !in used } else (0..9).map { "mp$it" }.filter { it !in used }
        listOfNotNull(
            In("key", if (guest.vm) "As" else "Mount point", Kind.CHOICE, free.first(), required = true, choices = free.map { Choice(it) }),
            In("storage", "Storage", Kind.CHOICE, required = true, from = { a, _ -> storages(a, guest.node, if (guest.vm) "images" else "rootdir") }),
            number("size", "Size in GiB", "8", required = true),
            In("path", "Path inside", value = "/mnt/data", required = true).takeIf { !guest.vm },
        )
    },
) { api, v ->
    val spec = if (guest.vm) newDisk(api, guest.node, v["storage"]!!, v["size"]!!) else "${v["storage"]}:${v["size"]},mp=${v["path"]}"
    api.put("${guest.path}/config", v["key"]!! to spec)
    null
}

private fun Shell.editCd(guest: Guest, key: String, now: String) = form(
    "CD drive $key", "Save",
    ask = { _ -> listOf(In("iso", "Disc image", Kind.CHOICE, now.takeIf { it != "none" }.orEmpty(), hint = "None empties the drive", from = { a, _ -> volumes(a, guest.node, "iso") })) },
) { api, v ->
    api.put("${guest.path}/config", key to "${v.opt("iso") ?: "none"},media=cdrom")
    null
}

/** A network card: what the form does not ask about stays as it was. */
private fun Shell.editNic(guest: Guest, key: String?, value: String) {
    val old = parts(value)
    val models = listOf("virtio", "e1000", "rtl8139", "vmxnet3")
    val model = models.firstOrNull { it in old } ?: "virtio"
    form(
        if (key == null) "Add a network card" else "Network card $key", "Save",
        ask = { _ ->
            listOfNotNull(
                In("model", "Model", Kind.CHOICE, model, choices = models.map { Choice(it) }, required = true).takeIf { guest.vm },
                In("bridge", "Bridge", Kind.CHOICE, old["bridge"].orEmpty(), required = true, from = { a, _ -> bridges(a, guest.node) }),
                number("tag", "VLAN tag", old["tag"].orEmpty()),
                number("rate", "Limit in MB/s", old["rate"].orEmpty()),
                switch("firewall", "Firewall", if (key == null) true else old["firewall"] == "1"),
                switch("down", "Disconnected", old["link_down"] == "1") { guest.vm },
                In("ip", "IPv4", value = old["ip"] ?: "dhcp", hint = "dhcp, manual or e.g. 192.168.1.50/24").takeIf { !guest.vm },
                In("gw", "Gateway", value = old["gw"].orEmpty()).takeIf { !guest.vm },
                In("ip6", "IPv6", value = old["ip6"].orEmpty(), hint = "auto, dhcp or an address").takeIf { !guest.vm },
                In("mac", "MAC address", value = (if (guest.vm) old[model] else old["hwaddr"]).orEmpty(), hint = "Empty makes one up"),
            )
        },
    ) { api, v ->
        val used = config(api, guest).keys
        val at = key ?: (0..31).map { "net$it" }.first { it !in used }
        val next = LinkedHashMap(old)
        fun put(name: String, value: String?) = if (value == null) next.remove(name) else next.put(name, value)
        if (guest.vm) {
            models.forEach(next::remove)
            next.remove("macaddr")
            put("link_down", if (v.on("down")) "1" else null)
        } else {
            next.putIfAbsent("name", "eth${at.drop(3)}")
            put("ip", v.opt("ip"))
            put("gw", v.opt("gw"))
            put("ip6", v.opt("ip6"))
            put("hwaddr", v.opt("mac"))
        }
        put("bridge", v["bridge"])
        put("tag", v.opt("tag"))
        put("rate", v.opt("rate"))
        put("firewall", if (v.on("firewall")) "1" else "0")
        val card = if (!guest.vm) emptyMap() else v.opt("mac")?.let { mapOf(v["model"]!! to it) } ?: mapOf("model" to v["model"]!!)
        api.put("${guest.path}/config", at to joined(card + next))
        null
    }
}

fun Shell.options(guest: Guest) = list("Options of ${guest.label}", "options/${guest.vmid}", "Nothing to set.") { api ->
    val config = config(api, guest)
    val waiting = pending(api, guest)
    fun item(key: String, title: String, hint: String, open: () -> Unit) = Item(title, hint, Icons.Gear, tag = if (key in waiting) "pending" else null, open = open)
    fun flag(key: String, title: String, preset: Boolean = false): Item {
        val on = config[key]?.let { it.startsWith("1") || "enabled=1" in it } ?: preset
        return item(key, title, if (on) "Yes" else "No") { set(guest, "Saving $key", key to !on) }
    }
    fun text(key: String, title: String, preset: String = "") = item(key, title, config[key] ?: preset) { value(guest, key, title, config[key].orEmpty()) }
    listOfNotNull(
        text(if (guest.vm) "name" else "hostname", if (guest.vm) "Name" else "Hostname"),
        item("description", "Notes", config["description"]?.trim().orEmpty()) { value(guest, "description", "Notes", config["description"].orEmpty().trim(), Typed.TEXT) },
        item("tags", "Tags", config["tags"]?.replace(";", ", ").orEmpty()) { value(guest, "tags", "Tags, separated by ;", config["tags"].orEmpty()) },
        flag("onboot", "Start when the node starts"),
        text("startup", "Start order", "any"),
        flag("protection", "Protect from deletion"),
        item("ostype", "System type", config["ostype"].orEmpty()) {
            pick(guest, "ostype", "System type", config["ostype"].orEmpty(), "l26" to "Linux", "win11" to "Windows 11 / 2022 / 2025", "win10" to "Windows 10 / 2016 / 2019", "win8" to "Windows 8 / 2012", "solaris" to "Solaris", "other" to "Other")
        }.takeIf { guest.vm },
        text("boot", "Boot order", "default").takeIf { guest.vm },
        flag("agent", "QEMU guest agent").takeIf { guest.vm },
        flag("tablet", "Tablet for the pointer", true).takeIf { guest.vm },
        flag("acpi", "ACPI", true).takeIf { guest.vm },
        text("hotplug", "Hotplug", "disk,network,usb").takeIf { guest.vm },
        text("features", "Features", "none").takeIf { !guest.vm },
        text("nameserver", "DNS server", "as the node").takeIf { !guest.vm },
        text("searchdomain", "DNS domain", "as the node").takeIf { !guest.vm },
        item("vga", "Display", config["vga"] ?: "default") {
            pick(guest, "vga", "Display", config["vga"] ?: "std", "std" to "Standard VGA", "virtio" to "VirtIO GPU", "qxl" to "SPICE", "serial0" to "Serial terminal", "none" to "None")
        }.takeIf { guest.vm },
    )
}
