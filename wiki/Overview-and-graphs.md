## Dashboard

<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/dashboard.png" width="240" alt="The dashboard">

With more than one server, Pylon opens with the dashboard. It adds up all of them, Proxmox VE, Backup Servers and Unraid:

* how many guests run (containers and virtual machines, those of Unraid too) and how many nodes are online,
* processor, memory, storage and the space for backups: what there is, what is used, what is free,
* each server with its load and what is wrong with it. Tap it to go there,
* the busiest guests, wherever they are,
* processor, memory and network of everything as [charts](#charts).

The magnifying glass finds a guest on any of them.

The stack of sheets at the top of a server's pages leads back to the dashboard, and so does *back* from its overview. With a single server Pylon opens with that server's overview; the dashboard is then in the list under the title.

### How it counts

* A server that does not answer is named and left out of the sums.
* A shared storage counts once in each cluster.
* The storage that Proxmox VE has on a Backup Server counts only as space for backups.
* A Backup Server that runs as a guest of your Proxmox VE has its cores and memory counted twice: once as its own, and once as the guest's.
* An Unraid server counts as one node.

## Overview of a server

The overview of Proxmox VE shows, from the top:

* how many guests run and how many nodes are online. Tap a number to go there,
* the ways to storage, [backup jobs](Backups#jobs), and [what belongs to the whole cluster](Cluster-firewall-and-users),
* processor, memory and storage of all nodes together,
* the five *busiest guests*, by processor or by memory,
* the charts of the cluster,
* the [tasks](Finding-your-way#tasks) that run now, what failed in the last day, and nodes that are offline.

*The cluster has no quorum* means that too few nodes are online to agree. Nothing can be changed until enough are back.

Those of a [Backup Server](Backup-Server#overview) and of [Unraid](Unraid) are described on their own pages.

## Charts

<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/node-history.png" width="240" alt="Charts of a cluster"> <img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/graph.png" width="240" alt="One chart enlarged">

Nodes, guests, storages, datastores and the whole cluster have a history, at the end of their page. Choose the last hour, day, week, month or year. [Unraid](Unraid) keeps none, so its charts are live only, and it is not in the past of the dashboard.

* **Live**, for nodes, guests, the Backup Server and Unraid, measures every two seconds while you look, and shows the last three minutes. It is not kept.
* **A finger on a chart** reads that moment.
* **The dashed line** is what there is at most, such as the memory that is built in.
* **The arrows** beside the title open one chart with more room: lowest, average and highest value, the numbers as a table, and *Peaks*.

Proxmox keeps averages, and coarser ones the further back they are. A short peak is flat in the averages of a year. *Peaks* shows the highest value of each step instead.

A chart without anything measured is left out.

## Words

| Chart | What it says |
|---|---|
| Waiting for disks | How much of the time the processor had nothing to do but wait for a disk |
| Load | How many processes run or wait, on average. Above the number of cores, some wait |
| Held up | How much of the time something had to wait for the processor or the disks. Proxmox VE 9 and newer |
| Held up by memory | The same for memory. *All* means that nothing at all went on meanwhile |
| Memory on the node | What a virtual machine takes there, which can be more than is used inside |
| Swap | Memory that was moved to the disk. Some is normal; if it grows all the time, memory is short |

### Reading them

| You see | It may be |
|---|---|
| Load far above the cores, processor low | The disks are too slow. Look at *Waiting for disks* |
| *Held up by the processor* stays high | The guests have more to do than the node can |
| Memory of a guest stays at the dashed line | It may need more, or the system inside uses what is free as a cache |

## When will it be full?

A storage has a **History** (the pulse in its title), a datastore in its menu. If a storage has been growing and at least two days are known, the page says when it will be full if it goes on like that. That is a straight line through the last month, not a promise. For a datastore the Backup Server makes its own estimate.
