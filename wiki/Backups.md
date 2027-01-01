## One guest

Open the guest, *Backups*, and the plus. Choose the storage, and the mode:

| Mode | Meaning |
|---|---|
| Snapshot | The guest keeps running |
| Suspend | A short pause |
| Stop | It is shut down for it. The most consistent |

*Protect it from being pruned* keeps this backup until you remove the protection. A backup made by hand removes no older ones.

**Several at once:** on the page **Guests**, search or filter, then the dots at the top and *Back up*. It needs a storage that all their nodes have.

If there is no storage to choose, none of the node may hold backups. Add one, or allow it under *Storage configuration, Change the content types*, see [Storage](Nodes-and-storage#storage).

## Restoring

Tap a backup, *Restore*. You find it under *Backups* of the guest, or, if the guest is gone, in the storage under *Backups*.

| You want | How |
|---|---|
| a copy beside the original | Another ID, and *New MAC addresses* on |
| the guest as it was | The same ID, and *Overwrite if the ID is taken* on. Shut the guest down first |
| back a guest that was deleted | The ID as it stands there |

> **Caution:** *Overwrite* replaces the guest with that ID, and its disks. What is newer than the backup is lost.

Without a storage it is restored to where it was. Restore one now and then just to see that it works.

## Single files

Of a backup that lies on a **Backup Server**, *Single files* in its menu opens it like a folder. Tap a file to save it on the phone; the menu of a folder saves all of it as a ZIP. Keep the app open until it says that the file is saved.

For a virtual machine the node starts a small helper to read the disks, so the first look takes a while. First you see its disks and their partitions, and the files below them.

## Jobs

*Overview, Backup jobs* lists what is backed up by itself, and below it every guest that is **in no job**. The plus adds one:

* **Schedule**: `21:00` every day, `mon..fri 02:00`, `sat 03:00`, or `*/6:00` for every six hours.
* **Guests**: all, except those you leave out; chosen ones by their IDs; or those of a [pool](Cluster-firewall-and-users#pools-cluster-log-ceph). With *All* and with a pool, new guests are in it by themselves.
* **Keep**: how many to keep, like `keep-last=3,keep-weekly=2`. Empty follows what the storage says.

The menu of a job turns it off and on, changes it, or does it at once with *Run now*.

A job that is there has not necessarily worked. Turn on [alerts](Alerts-and-widget) to be told when one fails.

What has to do with the Backup Server itself, such as pruning and verifying there, is on the page [Backup Server](Backup-Server).
