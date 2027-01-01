What the user may not do, the app cannot do either: the server decides, not the app. So give the phone only what it needs. An account of its own can also be taken away without changing anybody's password.

## Which role for what

**Proxmox VE** (*Datacenter, Permissions*):

| You want to | Role | On |
|---|---|---|
| only look, and get alerts | `PVEAuditor` | `/` |
| also start and stop guests, and use their console | `PVEVMUser` in addition | `/vms`, or `/vms/100` for a single guest |
| also create, change and delete guests | `PVEVMAdmin` in addition | `/vms` |
| also put backups and disks on a storage | `PVEDatastoreUser` in addition | `/storage`, or `/storage/name` |
| also connect guests to a network bridge | `PVESDNUser` in addition | `/sdn/zones` |
| everything | `Administrator` | `/` |

`PVEAuditor` on `/` is the least the app needs. Its overview and its list of guests ask for the state of the whole cluster, and without that right they show an error.

A few things Proxmox keeps for `root@pam`, signed in with its password: passing USB and PCI devices through, for example.

**Backup Server** (*Configuration, Access Control*): `Audit` on `/` to look, `DatastoreAdmin` on `/datastore` for the datastores, `Admin` on `/` for everything.

**Unraid**: the role *Viewer* of the API key to look, *Admin* for everything. See [Unraid](Unraid#the-api-key).

## Password or API token

| | Password | API token |
|---|---|---|
| Second factor | Asked for, and again when the sign-in has run out | Never asked for |
| [Alerts](Alerts-and-widget) | Stop when a second factor is asked for | Always work |
| Shell of a node, *Upgrade in a terminal* | Yes | No, Proxmox does not allow it |
| Devices of the node | Only as `root@pam` | No |
| If the phone is lost | Change the password | Delete the token |

For looking and for alerts, take a token. If you also need the shell of the nodes, sign in with a password.

## A token that can only look

**Proxmox VE, in the app.** You need to be signed in with an account that may manage users.

1. *Overview, Users, +*: name `pylon@pve`, and no password.
2. The dots at the top, *Permissions, +*: path `/`, user `pylon@pve`, role `PVEAuditor`.
3. Back in the list, the dots of `pylon@pve`, *API tokens, +*: name `phone`, and turn **Own permissions** off. The token then may do what the user may.
4. Copy the secret. It is shown only this once.
5. *Add a server*, *API token*: the id is `pylon@pve!phone`.

Or on a node:

```sh
pveum user add pylon@pve
pveum acl modify / --users pylon@pve --roles PVEAuditor
pveum user token add pylon@pve phone --privsep 0
```

**Own permissions** (*Privilege Separation* in the web interface) means that the token has only the rights that were given to the token itself, and none at first. The app gives permissions to users only. Do it for a token in the web interface, or with `pveum acl modify / --tokens 'pylon@pve!phone' --roles PVEAuditor`.

**Backup Server.** Here a token always needs rights of its own, besides those of its user:

```sh
proxmox-backup-manager user create pylon@pbs
proxmox-backup-manager user generate-token pylon@pbs phone
proxmox-backup-manager acl update / Audit --auth-id pylon@pbs
proxmox-backup-manager acl update / Audit --auth-id 'pylon@pbs!phone'
```

## Taking it away

Delete the token or key on the server, and it ends at once: in the app under *Overview, Users, API tokens*, or in the web interface. Removing a server from the app deletes only what the phone knows about it.

More about this: [Proxmox VE](https://pve.proxmox.com/wiki/User_Management), [Backup Server](https://pbs.proxmox.com/docs/user-management.html), [Unraid](https://docs.unraid.net/API/how-to-use-the-api).
