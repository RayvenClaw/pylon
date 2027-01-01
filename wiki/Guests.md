A *guest* is a virtual machine or a container. The **Guests** page searches names, IDs and tags, and filters by state, type, node and tag.

<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/guests.png" width="240" alt="The list of guests"> <img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/guest.png" width="240" alt="A guest">

* **Tap** a guest to open it.
* **Hold** it, or tap its dots, to start, shut down, reboot, pause or stop it right there.
* **The dots at the top** of the page start, shut down, stop, back up or take a snapshot of many at once. It is done with the guests that are **shown**: search or filter first, and no others are touched. They are named before you agree.

With several clusters, *Find a guest* on the dashboard searches all of them.

*Shut down* asks the system inside to end. *Stop* is like pulling the plug.

## Adding one

The plus at the bottom adds a virtual machine or a container. For a container you need a template: open a storage, *Templates, +, Container templates*. For a virtual machine you need a disc image: *ISO images, +* uploads one from the phone or lets the node download it.

## Hardware and options

Memory, cores, disks, network cards, CD drives, the order of booting, notes, tags and more. What is marked **pending** counts after the next start.

A disk can be made larger, never smaller. *Detach* keeps it as *unused*; deleting it there destroys the data.

*Options* in the menu of a disk sets its cache, discard, SSD and whether backups take it along.

**Devices of the node** can be handed to a virtual machine with the plus: a USB device that is plugged in, or a PCI device such as a graphics card. Proxmox lets only `root@pam`, signed in with a password, do that. For PCI, IOMMU must be turned on in the node's firmware. Such a guest stays on its node.

A **serial port** is added there too. It gives the machine a terminal beside its screen, if the system in it uses one.

## Snapshots, clones, moving

* **Snapshots** keep the state of the disks, and of the memory if you want. Rolling back loses everything since. Not every storage can do it.
* **Clone** makes a copy; of a template also a linked one, which shares its disks.
* **Migrate** moves a guest to another node. A virtual machine can keep running. A container is stopped and started again.
* **Make a template** cannot be undone.

## Cloud-init

Images that set themselves up read from a small drive who may sign in and which address to take. *Hardware, +, Cloud-init* adds the drive, and sets user, password, SSH keys, DNS and addresses. It counts at the next start.

## Inside

If the guest agent is installed in a virtual machine and turned on under *Options*, **Inside** shows its system, file systems and who is signed in, and can free unused blocks. Its dots also:

* **Run a command** and show what it said. It runs with all rights, and cannot be typed to. On Windows it is PowerShell.
* **Set a password** of a user in the machine, when nobody knows the old one.
