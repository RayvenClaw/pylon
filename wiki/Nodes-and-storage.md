## Nodes

<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/nodes.png" width="240" alt="The nodes">

| Page | What it does |
|---|---|
| Updates | Lists them. *Upgrade in a terminal* runs the upgrade where you can answer its questions |
| Services | Start, stop, restart |
| Disks | Health with SMART, ZFS pools, LVM |
| Network | Bridges. Changes wait until you tap *Apply pending changes* |
| System log, Task history | What happened |
| System | Certificates, DNS, time zone, subscription |

Rebooting a node shuts its guests down, and asks for its name first. A node that is off can be woken over the network if that is set up.

> **Caution:** A mistake in the network can cut a node off, and the app with it. Have another way to it.

## Storage

*Overview, Storage* shows all of them. Tap one to see what is in it, one kind at a time. The plus there uploads a disc image or template from the phone, or lets the node download it from a URL, and checks its checksum if you enter one.

The plus on the list of storages **adds a storage**: a folder, NFS, SMB, a Proxmox Backup Server, an LVM thin pool or a ZFS pool. It has to exist already; nothing is formatted.

*Storage configuration* in the menu turns one off, changes what it may hold, or forgets it. The data stays.
