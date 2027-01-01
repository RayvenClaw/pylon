Add it like any [server](Adding-a-server), as *Unraid*. It needs Unraid 7.2 or newer, or an older one with the plugin *Unraid Connect*, which brings the API.

| Page | What it has |
|---|---|
| **Overview** | What is wrong, what runs, processor, memory, the array and the pools, warnings, and live charts |
| **Docker** | Containers with their processor and memory: start, stop, restart, pause, update, remove, and their log |
| **VMs** | Start, shut down, reboot, pause, reset, force stop |
| **Array** | Its disks and pools, starting and stopping it, parity checks and the earlier ones |
| **Notices** | What Unraid tells: read, archive, delete |

The overview also leads to shares, drives with SMART, temperatures, network, the UPS and the logs.

## Good to know

* **Shut down** asks the system inside a virtual machine to end. Unraid switches the machine off if that takes longer than 10 seconds.
* **Stopping the array** stops every container and virtual machine, and no share can be reached until it is started again. If its disks are encrypted, the app asks for the passphrase when you start it.
* **Update** fetches the newest image and makes the container anew from it. *Remove* keeps the image, and what the container has in shares.
* **No past.** Unraid keeps no measurements that the app could ask for, so its charts are live only. For a virtual machine there is no processor or memory to see at all.
* **Older versions know less.** What a version has no word for is missing in the app, or the app says so: pausing, updating and removing containers, their log and load, network and temperatures came one after another.

Left to the web interface: making containers, virtual machines and shares, changing their settings, plugins, and the screen of a virtual machine.
