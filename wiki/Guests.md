A *guest* is a virtual machine or a container. This page is about those of Proxmox VE; [Unraid](Unraid) has its own.

<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/guests.png" width="240" alt="The list of guests"> <img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/guest.png" width="240" alt="A guest">

## Finding one

The **Guests** page searches names, IDs and tags, filters by state, type, node and tag, and sorts by ID, name, processor or memory. With several servers, *Find a guest* (the magnifying glass on the dashboard) searches all of them.

## Starting and stopping

* **Tap** a guest to open it.
* **Hold** it, or tap its dots, to start, shut down, reboot, pause or stop it right there.
* **The dots at the top** of the page start, shut down, stop, back up or take a snapshot of many at once. It is done with the guests that are **shown**: search or filter first, and no others are touched. They are named before you agree.

| | |
|---|---|
| Shut down | Asks the system inside to end |
| Stop | Like pulling the plug. What was not saved is lost |
| Reset | Like the reset button. Only virtual machines |
| Pause | Holds it, with its memory kept. *Resume* goes on |
| Hibernate | Writes the memory to the disk and stops. *Start* goes on from there |

A guest that is **locked** is being backed up, moved or the like. Most actions wait until that is over.

## Adding one

The plus at the bottom adds a virtual machine or a container.

**A container** needs a template: open a storage, *Templates, +, Container templates*. Then give it a name, a password or an SSH key, disk, memory and address. *Unprivileged* is safer and right for nearly everything. *Nesting* is needed by newer systems, and for Docker inside.

**A virtual machine** needs a disc image: open a storage, *ISO images, +*, to upload one from the phone or let the node download it. After creating it, open its console to install the system.

The app takes what suits most systems: VirtIO for disk and network, and for Windows 11 also a TPM. For UEFI choose *OVMF* as firmware.

*Windows* does not see a VirtIO disk while it is installed. It needs the disc with the VirtIO drivers: when it asks for a driver, put that in with *Hardware*, the menu of `ide2`, *Change the disc*, and the one of Windows again afterwards. This was not tried with the app.

## Hardware and options

Memory, cores, disks, network cards, CD drive, the order of booting, notes, tags and more. What is marked **pending** counts after the next start. Shut the guest down and start it: a reboot from within is not enough for a virtual machine.

**Disks.** *Make larger* asks how many GiB to add; a disk can never be made smaller. Afterwards the system inside has to enlarge its partition and file system itself. In a container that happens by itself. *Detach* keeps a disk as *unused*; deleting it there destroys the data. *Move to another storage* works while the guest runs for a virtual machine. *Options* sets cache, discard, SSD and whether backups take it along. An additional disk of a container is in no backup until you turn that on.

**Devices of the node** can be handed to a virtual machine with the plus: a USB device that is plugged in, or a PCI device such as a graphics card. Proxmox lets only `root@pam`, signed in with a password, do that. For PCI, IOMMU must be turned on in the node's firmware. Such a guest stays on its node.

**A serial port** is added there too. It gives the machine a [terminal](Consoles#a-serial-terminal) beside its screen, if the system in it uses one.

**Start when the node starts** and **Protect from deletion** are under *Options*.

## Snapshots, clones, moving

* **Snapshots** keep the state of the disks, and of the memory if you want. Rolling back loses everything since. Not every storage can do it, see [A snapshot is refused](Questions-and-problems#a-snapshot-is-refused). A snapshot is no backup: it is gone with the disk.
* **Clone** makes a copy; of a template also a linked one, which shares its disks.
* **Migrate** moves a guest to another node. A virtual machine can keep running. A container is stopped and started again. Disks that lie only on this node are copied, which takes a while; the form names them.
* **Make a template** cannot be undone. The guest has to be stopped.

## Deleting

*Delete* is in the menu of a guest that is stopped. You type its ID to confirm. Its disks are destroyed, and it is taken out of backup jobs, replication and high availability. Its backups stay.

## Cloud-init

Images that set themselves up read from a small drive who may sign in and which address to take. *Hardware, +, Cloud-init*:

1. Tap *There is no drive* to add one.
2. Set user, password, SSH keys, DNS and addresses. An address is written `ip=dhcp`, or `ip=192.168.1.50/24,gw=192.168.1.1`.
3. Start the machine. If it ran already, it reads the changes at the next start.

## Inside

The **guest agent** is a small program in a virtual machine. Without it, Proxmox does not know the machine's addresses.

1. Turn on *QEMU guest agent* under *Options*.
2. Install it inside, on Debian and Ubuntu with `apt install qemu-guest-agent`. For Windows it is on the disc with the VirtIO drivers.
3. Shut the machine down and start it.

**Inside** then shows its system, file systems and who is signed in. Its dots also:

* **Run a command** and show what it said. It runs with all rights, and cannot be typed to. On Windows it is PowerShell.
* **Set a password** of a user in the machine, when nobody knows the old one.
* **Free unused blocks** gives space that was deleted inside back to the storage. The disk needs *Discard* turned on in its options.
