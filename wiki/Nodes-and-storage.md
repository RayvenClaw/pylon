## Nodes

<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/nodes.png" width="240" alt="The nodes">

Tap a node to see its load, its version and its [charts](Overview-and-graphs#charts). Below the load:

| Page | What it does |
|---|---|
| Updates | Lists what can be upgraded |
| Services | Start, stop, restart, reload |
| Disks | Health with SMART; ZFS pools, LVM and thin pools in the menu |
| Network | Shows all interfaces, adds and changes bridges |
| Storage | What this node has |
| Firewall | [Rules](Cluster-firewall-and-users#firewall) of this node |
| System log, Task history | What happened |
| System | Certificates with their fingerprints, subscription; DNS and time zone can be changed |

At the bottom are its **Shell**, **Reboot** and **Shut down**. Both shut its guests down too, and ask for its name first. *More* starts, shuts down or migrates all its guests, which is handy before maintenance.

**A node that is off** can be woken over the network: tap it. Another node sends the packet, so this works only in a cluster, and wake-on-LAN has to be set up.

### Updates

1. The round arrow at the top fetches the list of packages anew.
2. *Upgrade in a terminal* in the menu runs the upgrade where you can answer its questions. This needs a sign-in with a password, not a token.
3. Reboot the node if there was a new kernel.

Stay in the app while the upgrade runs, and do not upgrade all nodes of a cluster at once.

### Network

Changes wait until you tap *Apply pending changes* in the menu; *Revert pending changes* forgets them.

> **Caution:** A mistake in the network can cut a node off, and the app with it. Have another way to it.

## Storage

*Overview, Storage* shows all of them. Tap one to see what is in it, one kind at a time. The pulse in its title shows its [history](Overview-and-graphs#when-will-it-be-full).

### Disc images and templates

Under *ISO images* and *Templates*, the plus adds a file:

* **Upload from this phone.** Keep the app open until it is done.
* **Download from a URL.** The node fetches it itself, so nothing goes over the phone. It checks the checksum if you enter one.
* **Container templates** has the list of Proxmox.

If such a tab is missing, the storage may not hold that kind. See *Change the content types* below.

### Adding a storage

The plus on the list of all storages adds one for the whole cluster. It has to exist already; nothing is formatted.

| Kind | What it asks |
|---|---|
| Folder | Its path. Turn on *Something is mounted there* if it is a mounted disk, or Proxmox fills the system disk when the mount is missing |
| NFS | Server and export |
| SMB/CIFS | Server and share; user and password if it needs them |
| Proxmox Backup Server | Server, datastore, user or token, and the fingerprint if it signs its own certificate |
| LVM thin pool | Volume group and pool |
| ZFS pool | The pool, or a dataset such as `rpool/data` |

*Holds* stays empty for what the kind usually holds. Else name some of:

| Word | What it is |
|---|---|
| `images` | Disks of virtual machines |
| `rootdir` | Disks of containers |
| `iso` | Disc images |
| `vztmpl` | Container templates |
| `backup` | Backups |
| `snippets`, `import` | Small configuration files, and disks to import |

*Storage configuration* in the menu turns a storage off, changes what it may hold, or forgets it. The data stays.
