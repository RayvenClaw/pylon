<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/backup.png" width="240" alt="A Backup Server">

Add it like any [server](Adding-a-server), as *Backup Server*. Backing up and restoring guests is done on the side of Proxmox VE, see [Backups](Backups).

## Overview

How many datastores there are and how full they are, what failed in the last day, the load of the server, and its [charts](Overview-and-graphs#charts). It also leads to the **Shell**, **Updates**, **Services**, **Disks**, the **System log** and the **Remotes**. They work as on a [node](Nodes-and-storage).

## Datastores

Tap one to see its namespaces and groups, and a group to see its snapshots. A group is all that was backed up of one guest or host, such as `vm/100`.

* **A group** can be verified, pruned, or deleted with all its snapshots. For the last you type its ID.
* **A snapshot** can be verified, protected, given a comment, or deleted. Green was verified and is well, red failed.

In the menu of a datastore:

| | |
|---|---|
| History | Space and transfer as charts, and when it will be full |
| Run garbage collection | Frees the space. Pruning alone does not |
| Verify all | Checks that the data is still what was written |
| Prune | Removes old snapshots by rules |
| Garbage collection state | What the last one found and freed |

In a namespace, *Verify all* and *Prune* are about that namespace.

### Pruning

Say how many to keep: the last ones, and one each for so many hours, days, weeks, months or years. A snapshot stays if any of the rules wants it, and protected ones always stay.

**Dry run** is on at first: nothing is removed, and the task's log says what would be. Read it, then do the same with *Dry run* off.

### Why the space does not come back

Pruning and deleting remove only the list of what belongs to a snapshot. The data is shared between snapshots, and only the garbage collection finds out what nobody needs any more. It leaves what was used in the last day, so the space comes back with a later run.

## Jobs

The page **Jobs** has what the server does by itself, with the last result and the next run. The plus in the middle adds one, and the menu of a job runs, changes or deletes it.

| Job | What it does |
|---|---|
| Prune | Removes old snapshots by the rules above |
| Verify | Checks snapshots. It skips those that were verified, until so many days have passed |
| Sync | Copies from another Backup Server. *Remove what is gone there* also deletes here what was deleted there |

A schedule is written like `daily`, `hourly` or `sat 03:00`.

## Remotes

Sync jobs copy from a **remote**, another Backup Server. Add it with its address, a user or token, and its fingerprint if it signs its own certificate. *Datastores there* in its menu shows whether it answers, and what you can enter as *Its datastore* in the job.

Creating a datastore, users and permissions is left to the web interface.
