* **Connecting:** [It cannot reach the server](#it-cannot-reach-the-server) · [Certificate](#it-asks-for-the-certificate-again) · [Signing in](#it-does-not-accept-the-password) · [Unraid](#unraid)
* **Rights:** [Permission check failed](#permission-check-failed) · [No storage to choose](#there-is-nothing-to-choose-from)
* **Guests:** [Black screen](#the-screen-of-a-machine-is-black) · [Shut down](#shut-down-does-nothing) · [Snapshot](#a-snapshot-is-refused) · [Addresses](#the-addresses-of-a-machine-are-missing)
* **Other:** [No alerts](#no-alerts-come) · [Empty chart](#a-chart-is-empty) · [Quorum](#cluster-not-ready---no-quorum) · [Update](#the-update-cannot-be-installed)

## Connecting

### It cannot reach the server

* Does `https://address:8006` (Backup Server: `8007`, Unraid: `https://address`) open in the phone's browser? If not, it is the network, not the app.
* Is the phone in the same network, or is the VPN on? A guest Wi-Fi often keeps devices apart.
* Does the IP address work where the name does not? Then the phone does not know the name, which is frequent over a VPN.
* On Android 17 and newer, has the app the permission for the local network? *Android settings, Apps, Pylon, Permissions*.

### It asks for the certificate again

The server has a new one, for example after it was renewed or the node set up anew. Compare the fingerprint again, as [the first time](Adding-a-server#the-certificate). If you did not expect it, find out why before you agree.

### It does not accept the password

* Is the realm right? `root` of the system is `root@pam`; a user that was made in Proxmox is `name@pve`, on a Backup Server `name@pbs`.
* The code of the authenticator is refused? Then the clock of the phone or of the server is wrong.
* A security key (WebAuthn) cannot be used. Set up an authenticator or recovery keys besides, or use an [API token](Rights-and-tokens).

### It asks for the code again and again

The sign-in lasts two hours unless the app renews it meanwhile. An [API token](Rights-and-tokens#password-or-api-token) needs no code.

## Unraid

### Nothing answers, or it is no Unraid API

* *Settings, Management Access, Use SSL/TLS* has to be *Yes* or *Strict*. With *No* there is no HTTPS, and the app uses nothing else.
* The API is part of Unraid 7.2 and newer. Older versions need the plugin *Unraid Connect*.
* After a start of the server it takes a while until the API runs.
* *The server sends on to …*: enter the address that it names.

### "The API key has no right to this"

The key lacks a permission. Give it one under *Settings, Management Access, API Keys*, or the role *Admin*.

### The choice "Unraid" is not there

Your version of Pylon is too old: it came after 0.4.0. See [Installing](Installing#updating).

## Rights

### "Permission check failed"

The user or token may not do this. The message names the path and the right that is missing. Two frequent reasons:

* A token with *Privilege Separation* has no rights until you give it some.
* The user has rights on its guests only. The overview and the guests need `PVEAuditor` on `/`.

See [Rights and tokens](Rights-and-tokens).

### There is nothing to choose from

A form offers only what fits. If *Storage* is empty, no storage of that node may hold this kind of thing, or you have no right to it. Look at *Change the content types* under [Storage](Nodes-and-storage#adding-a-storage). If *Template* or *Installation disc* is empty, [download one](Nodes-and-storage#disc-images-and-templates) first.

## Guests

### The screen of a machine is black

It may be asleep: tap it. A machine whose display is set to *serial terminal* or *none* has no screen; use *Serial terminal* in the menu.

### Shut down does nothing

The system inside has to listen. Install the [guest agent](Guests#inside), or use *Stop*.

### A snapshot is refused

The storage must be able to do it. On a folder, NFS or SMB a virtual disk has to be `qcow2`, and a container cannot be snapshotted at all. ZFS and LVM thin can do both.

### The addresses of a machine are missing

Proxmox knows them only from the [guest agent](Guests#inside). Containers need none.

### It says "Locked"

Something is being done with the guest, such as a backup. Look under [Tasks](Finding-your-way#tasks). If nothing runs any more, because the node was switched off in the middle of it, `qm unlock 100` on the node frees it, for a container `pct unlock 100`. Do that only if you are sure.

### It cannot be deleted

Stop it first: *Delete* is only in the menu of a guest that is stopped. If it is refused, *Protect from deletion* is on under *Options*.

## Other things

### No alerts come

* Is *Announce failures* on, and may Pylon show notifications in Android's settings?
* What does the widget or the dashboard say about the server? If the phone does not reach it, nothing can be told.
* Each thing is told once. What was wrong before does not come again.

More under [So that it works](Alerts-and-widget#so-that-it-works).

### A chart is empty

Nothing was measured: the guest was off, or the server is new. *Live* measures at once.

### "cluster not ready - no quorum"

Too few nodes are online to agree. Bring the others back first. In a cluster of two nodes, one that is off is enough.

### The update cannot be installed

The app that is there was signed with another key, for example because you built it yourself. Remove it first, and add your servers again.

## Telling us

Open an [issue](https://github.com/RayvenClaw/pylon/issues) with the version of Pylon (*Settings, About*) and of Proxmox or Unraid, the phone, what you did and what the app said. Leave out addresses, tokens, keys and names you do not want to publish.
