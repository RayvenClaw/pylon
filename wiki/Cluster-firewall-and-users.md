All of this is on the **Overview**, below the two large numbers.

## High availability

If a node fails, the cluster starts its guests elsewhere. This needs three votes and shared or replicated storage. Add a guest with the plus. *Disable* clears an error state.

**Rules** (in the menu, since Proxmox VE 9) say where guests run: *Prefer nodes* keeps them on chosen nodes, *Together or apart* puts guests on the same node or never on the same, such as two name servers.

## Replication

Copies the disks of a guest to another node on a schedule. Both need ZFS.

## Firewall

There are rules for the datacenter, for each node and for each guest. They count only where the firewall is on, **and** it is on for the datacenter.

> **Caution:** Turning on the datacenter's firewall blocks what no rule lets in. Allow SSH and port 8006 first.

The first rule that fits decides. *Move up* and *Move down* change their order. Nodes and guests have a **Log** of what was let in or turned away, if its logging is on.

In the menu of the datacenter's rules:

* **Security groups** hold rules that are used in several places. *Insert a security group* puts one among other rules.
* **IP sets** hold addresses. A rule names one with a plus: `+office`.
* **Aliases** are names for addresses.

## Users

Users, their API tokens and permissions. A new token's secret is shown only once.

## Pools, cluster log, Ceph

A pool groups guests and storages, for example to give permissions on them. Ceph appears if it is in use, to look at only.

Setting up a cluster, Ceph or software-defined networks is left to the web interface.
