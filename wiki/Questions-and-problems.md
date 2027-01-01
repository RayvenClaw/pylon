## It cannot reach the server

* Does `https://address:8006` (Backup Server: `8007`, Unraid: `https://address`) open in the phone's browser?
* Is the phone in the same network, or is the VPN on?
* On Android 17 and newer, has the app the permission for the local network? *Android settings, Apps, Pylon, Permissions*.

## Unraid: nothing answers, or it is no Unraid API

* *Settings, Management Access, Use SSL/TLS* has to be *Yes* or *Strict*. With *No* there is no HTTPS, and the app uses nothing else.
* The API is part of Unraid 7.2 and newer. Older versions need the plugin *Unraid Connect*.
* After a start of the server it takes a while until the API runs.

## Unraid: "The API key has no right to this"

The key lacks a permission. Give it one under *Settings, Management Access, API Keys*, or the role *Admin*.

## It asks for the certificate again

The server has a new one, for example after it was renewed or the node set up anew. Compare the fingerprint again. If you did not expect it, find out why before you agree.

## "Permission check failed"

The user or token may not do this. A token with *Privilege Separation* has no rights until you give it some. See [Adding a server](Adding-a-server#rights).

## The screen of a machine is black

It may be asleep: tap it. A machine whose display is set to *serial terminal* or *none* has no screen; use *Serial terminal* in the menu.

## Shut down does nothing

The system inside has to listen. Install the guest agent, or use *Stop*.

## A snapshot is refused

The storage must be able to do it. On a folder, NFS or SMB a virtual disk has to be `qcow2`, and a container cannot be snapshotted at all.

## A chart is empty

Nothing was measured: the guest was off, or the server is new. *Live* measures at once.

## "cluster not ready - no quorum"

Too few nodes are online to agree. Bring the others back first.

## Telling us

Open an [issue](https://github.com/RayvenClaw/pylon/issues) with the version of Pylon (*Settings, About*) and of Proxmox or Unraid, the phone, what you did and what the app said. Leave out addresses, tokens, keys and names you do not want to publish.
