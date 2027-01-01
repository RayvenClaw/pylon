All of this is on the **Overview** of a Proxmox VE server, below the two large numbers.

## High availability

If a node fails, the cluster starts its guests elsewhere. This needs three votes, such as three nodes, and shared or replicated storage.

The plus adds a guest as `vm:100` or `ct:101`. Or open the guest, and choose *Manage by high availability* in its menu. You say what state it should be in, and how often it is tried again on the same node and on others.

| In the menu | What it does |
|---|---|
| Start, Stop | The state the cluster keeps it in |
| Disable | Stops it, and clears an error state |
| Ignore | The cluster leaves it alone for a while |
| Remove | It is no longer watched. The guest stays as it is |

**Rules** (in the menu at the top, since Proxmox VE 9) say where guests run:

* *Prefer nodes* keeps them on chosen nodes. With `pve1:2,pve2:1` the one with the higher number is taken first. *Nowhere else* keeps them from moving to any other node, even if none of these is there.
* *Together or apart* puts guests on the same node or never on the same, such as two name servers.

## Replication

Copies the disks of a guest to another node on a schedule, every 15 minutes unless you say otherwise. Both need ZFS, with the storage of the same name. If the node fails, what changed since the last copy is lost.

## Firewall

There are rules for the datacenter, for each node and for each guest. They count only where the firewall is on, **and** it is on for the datacenter. Of a guest, also *Firewall* of its network card has to be on.

> **Caution:** Turning on the datacenter's firewall blocks what no rule lets in. Allow SSH and port 8006 first.

To turn it on safely:

1. *Firewall, +*: direction *In*, action *Accept*, macro `SSH`, and as source your own network, such as `192.168.1.0/24`.
2. Another one: protocol `tcp`, destination port `8006`, the same source.
3. Tap *The firewall is off here*, and turn it on.
4. Look whether the web interface still opens in a browser, while you can still reach the node otherwise. On the node, `pve-firewall stop` ends it for the moment.

The first rule that fits decides. *Move up* and *Move down* change their order, and *Turn off* keeps a rule without using it. Instead of protocol and port, a **macro** such as `HTTP` or `Ping` can be named. Nodes and guests have a **Log** of what was let in or turned away in the last three days, if its logging is on.

In the menu of the rules:

* **Security groups** (datacenter) hold rules that are used in several places. *Insert a security group* puts one among other rules.
* **IP sets** (datacenter and guests) hold addresses. A rule names one with a plus: `+office`.
* **Aliases** (datacenter and guests) are names for addresses.

## Users

Users, their API tokens and permissions.

* **Add a user** as `name@pve` for one that only Proxmox knows, or `name@pam` for one of the Linux system. That one has to exist there.
* **API tokens** in the menu of a user. A new token's secret is shown only once.
* **Permissions** in the menu at the top: a path, a user and a role, such as `/vms/100`, `jane@pve` and `PVEVMUser`. A new user may do nothing until there is one.

Which role is right for what, and a token for the phone: [Rights and tokens](Rights-and-tokens).

## Pools, cluster log, Ceph

**A pool** groups guests and storages, for example to give permissions on them (`/pool/name`) or to back them up with one [job](Backups#jobs). It can be deleted when it is empty.

**The cluster log** says who did what on which node.

**Ceph** appears if it is in use, to look at only: health, space and warnings.

Setting up a cluster, Ceph or software-defined networks is left to the web interface.
