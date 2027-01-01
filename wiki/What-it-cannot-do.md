What the app leaves to the web interface, and what was never tried. It saves you the search.

## What it works with

| | |
|---|---|
| Phone | Android 10 or newer |
| Proxmox VE | Tested with 9.3. [Rules](Cluster-firewall-and-users#high-availability) for high availability and the charts *Held up* need version 9 |
| Backup Server | Tested as it comes from the package sources of Proxmox |
| Unraid | 7.2 or newer, or older with the plugin *Unraid Connect*. Needs a Pylon newer than 0.4.0 |

Older versions of Proxmox may work, but were not tried.

## Left to the web interface

* **Proxmox VE:** setting up a cluster, Ceph or software-defined networks. Bonds and VLAN interfaces; the app adds and changes bridges only. Groups, roles and sign-in realms. Formatting disks.
* **Backup Server:** creating a datastore, users and permissions, tape.
* **Unraid:** making containers, virtual machines and shares, changing their settings, plugins, and the screen of a virtual machine.

Not supported at all: Proxmox Mail Gateway, security keys (WebAuthn) as second factor, and SPICE consoles.

## Not tried

The [automatic tests](Building-and-testing#tests-against-real-servers) open every page and do most actions on throwaway servers. These could not be tried there:

* Unraid on a real server. It was tested against a stand-in that checks every question against the schema of the real API.
* Ceph, and real disks with SMART.
* Starting a machine with a USB or PCI device passed through.
* Windows in a virtual machine.
* Single files out of the backup of a virtual machine. Those of containers are tested.
* A node that fails, and high availability moving its guests.

If one of these works for you, or does not, [say so](Contributing).
