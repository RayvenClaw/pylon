package at.linuxio.pylon.ui

import at.linuxio.pylon.api.text

/** The button in the middle of the bar: everything that can be added. */
fun Shell.addSomething() {
    val more = Act("Add a server", Icons.Server, "Another node, cluster or Backup Server") { go("server/new") { ServerPage(null) } }
    menu(
        "Add",
        if (backup) listOf(
            Act("Prune job", Icons.Clock, "Removes old snapshots regularly") { editJob("prune", null) },
            Act("Verify job", Icons.Check, "Checks snapshots regularly") { editJob("verify", null) },
            Act("Sync job", Icons.Copy, "Pulls from another Backup Server") { editJob("sync", null) },
            more,
        ) else listOf(
            Act("Virtual machine", Icons.Monitor) { createVm() },
            Act("Container", Icons.Cube, "Linux, from a template") { createContainer() },
            Act("Backup job", Icons.Backup, "Backs guests up regularly") { editBackupJob(null) },
            more,
        ),
    )
}

private fun nextId(api: at.linuxio.pylon.api.Api) = api.get("cluster/nextid").text.orEmpty()

private fun Shell.createVm() = form(
    "New virtual machine", "Create",
    ask = { api ->
        listOf(
            In("node", "Node", Kind.CHOICE, nodes(api).first().value, required = true, from = { a, _ -> nodes(a) }),
            number("vmid", "ID", nextId(api), required = true),
            In("name", "Name", required = true),
            In("iso", "Installation disc", Kind.CHOICE, hint = "ISO images are added under Storage", on = listOf("node"), from = { a, v -> volumes(a, v["node"]!!, "iso") }),
            choice("ostype", "System", "l26", "l26" to "Linux", "win11" to "Windows 11 / 2022 / 2025", "win10" to "Windows 10 / 2016 / 2019", "other" to "Other"),
            number("cores", "Cores", "2", required = true),
            number("sockets", "Sockets", "1", required = true),
            number("memory", "Memory in MiB", "2048", required = true),
            In("storage", "Disk on", Kind.CHOICE, required = true, on = listOf("node"), from = { a, v -> storages(a, v["node"]!!, "images") }),
            number("disk", "Disk size in GiB", "32", required = true),
            In("bridge", "Network bridge", Kind.CHOICE, "vmbr0", on = listOf("node"), from = { a, v -> bridges(a, v["node"]!!) }),
            number("tag", "VLAN tag"),
            choice("bios", "Firmware", "seabios", "seabios" to "SeaBIOS", "ovmf" to "OVMF (UEFI)"),
            switch("agent", "QEMU guest agent", true, "If it is installed inside, addresses are shown and shutdown is clean"),
            switch("onboot", "Start when the node starts", false),
            switch("start", "Start now", true),
        )
    },
) { api, v ->
    val uefi = v["bios"] == "ovmf"
    val windows = v["ostype"]!!.startsWith("win")
    api.post(
        "nodes/${v["node"]}/qemu",
        "vmid" to v["vmid"], "name" to v["name"]!!.trim(), "ostype" to v["ostype"], "cores" to v["cores"], "sockets" to v["sockets"], "memory" to v["memory"],
        "cpu" to "x86-64-v2-AES", "scsihw" to "virtio-scsi-single", "scsi0" to newDisk(api, v["node"]!!, v["storage"]!!, v["disk"]!!),
        "net0" to v.opt("bridge")?.let { "virtio,bridge=$it,firewall=1" + v.opt("tag")?.let { tag -> ",tag=$tag" }.orEmpty() },
        "ide2" to v.opt("iso")?.let { "$it,media=cdrom" },
        "boot" to "order=scsi0" + (if (v.opt("iso") != null) ";ide2" else "") + (if (v.opt("bridge") != null) ";net0" else ""),
        "bios" to v["bios"], "machine" to "q35".takeIf { uefi || windows },
        "efidisk0" to "${v["storage"]}:1,efitype=4m,pre-enrolled-keys=1".takeIf { uefi },
        "tpmstate0" to "${v["storage"]}:1,version=v2.0".takeIf { v["ostype"] == "win11" },
        "agent" to v.on("agent"), "onboot" to v.on("onboot"), "start" to v.on("start").takeIf { it },
    )
}

private fun Shell.createContainer() = form(
    "New container", "Create",
    ask = { api ->
        listOf(
            In("node", "Node", Kind.CHOICE, nodes(api).first().value, required = true, from = { a, _ -> nodes(a) }),
            number("vmid", "ID", nextId(api), required = true),
            In("hostname", "Hostname", required = true),
            In("template", "Template", Kind.CHOICE, required = true, hint = "Templates are downloaded under Storage", on = listOf("node"), from = { a, v -> volumes(a, v["node"]!!, "vztmpl") }),
            In("password", "Root password", Kind.SECRET, hint = "At least 5 characters, unless a key is given"),
            In("key", "SSH public key", Kind.LINES),
            In("storage", "Disk on", Kind.CHOICE, required = true, on = listOf("node"), from = { a, v -> storages(a, v["node"]!!, "rootdir") }),
            number("disk", "Disk size in GiB", "8", required = true),
            number("cores", "Cores", "1", required = true),
            number("memory", "Memory in MiB", "512", required = true),
            number("swap", "Swap in MiB", "512", required = true),
            In("bridge", "Network bridge", Kind.CHOICE, "vmbr0", on = listOf("node"), from = { a, v -> bridges(a, v["node"]!!) }),
            In("ip", "IPv4", value = "dhcp", hint = "dhcp, or e.g. 192.168.1.50/24"),
            In("gw", "Gateway", shown = { it["ip"] != "dhcp" }),
            number("tag", "VLAN tag"),
            switch("unprivileged", "Unprivileged", true, "Safer: its root is nobody on the node"),
            switch("nesting", "Nesting", true, "Needed by newer systems, and for Docker inside"),
            switch("onboot", "Start when the node starts", false),
            switch("start", "Start now", true),
        )
    },
) { api, v ->
    val net = v.opt("bridge")?.let { bridge ->
        "name=eth0,bridge=$bridge,firewall=1" + v.opt("ip")?.let { ",ip=$it" }.orEmpty() + v.opt("gw")?.let { ",gw=$it" }.orEmpty() + v.opt("tag")?.let { ",tag=$it" }.orEmpty()
    }
    api.post(
        "nodes/${v["node"]}/lxc",
        "vmid" to v["vmid"], "hostname" to v["hostname"]!!.trim(), "ostemplate" to v["template"], "password" to v.opt("password"),
        "ssh-public-keys" to v.opt("key")?.trim(), "rootfs" to "${v["storage"]}:${v["disk"]}", "cores" to v["cores"], "memory" to v["memory"], "swap" to v["swap"],
        "net0" to net, "unprivileged" to v.on("unprivileged"), "features" to "nesting=1".takeIf { v.on("nesting") },
        "onboot" to v.on("onboot"), "start" to v.on("start").takeIf { it },
    )
}
