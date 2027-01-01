## Dashboard

<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/dashboard.png" width="240" alt="The dashboard">

With more than one server, Pylon opens with the dashboard. It adds up all of them, Proxmox VE, Backup Servers and Unraid:

* how many guests run (containers and virtual machines, those of Unraid too) and how many nodes are online,
* processor, memory, storage and the space for backups: what there is, what is used, what is free,
* each server with its load and what is wrong with it. Tap it to go there,
* the busiest guests, wherever they are,
* processor, memory and network of everything as [charts](#charts).

The stack of sheets at the top of a server's pages leads back to it, and so does *back* from its overview. With a single server Pylon opens with that server's overview; the dashboard is then in the list under the title.

A server that does not answer is named and left out of the sums. A shared storage counts once in each cluster. The storage that Proxmox VE has on a Backup Server counts only as space for backups. A Backup Server that runs as a guest of your Proxmox VE has its cores and memory counted twice: once as its own, and once as the guest's.

## Overview of a server

The overview shows what runs, how busy everything is, which tasks run now, and what failed in the last day. Pull a page down to ask the server again; it also does that by itself.

*Busiest guests* lists the five that take the most processor or memory.

## Charts

<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/node-history.png" width="240" alt="Charts of a cluster"> <img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/graph.png" width="240" alt="One chart enlarged">

Nodes, guests, storages, datastores and the whole cluster have a history. Choose the last hour, day, week, month or year. [Unraid](Unraid) keeps none, so its charts are live only, and it is not in the past of the dashboard.

* **Live**, for nodes, guests, the Backup Server and Unraid, measures every two seconds while you look. It is not kept.
* **A finger on a chart** reads that moment.
* **The dashed line** is what there is at most, such as the memory that is built in.
* **The arrows** beside the title open one chart with more room: lowest, average and highest value, the numbers as a table, and *Peaks*.

Proxmox keeps averages, and coarser ones the further back they are. A short peak is flat in the averages of a year. *Peaks* shows the highest value of each step instead.

## Words

| Chart | What it says |
|---|---|
| Waiting for disks | How much of the time the processor had nothing to do but wait for a disk |
| Load | How many processes run or wait, on average. Above the number of cores, some wait |
| Held up | How much of the time something had to wait for the processor or the disks. Proxmox VE 9 and newer |
| Memory on the node | What a virtual machine takes there, which can be more than is used inside |

## When will it be full?

A storage has a **History** (the pulse in its title), a datastore in its menu. If it has been growing for at least two days, the page says when it will be full if it goes on like that. That is a straight line through the last month, not a promise.
