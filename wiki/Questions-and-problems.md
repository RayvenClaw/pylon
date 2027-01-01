## It cannot reach the server

* Does `https://address:8006` (Backup Server: `8007`) open in the phone's browser?
* Is the phone in the same network, or is the VPN on?
* On Android 17 and newer, has the app the permission for the local network? *Android settings, Apps, Pylon, Permissions*.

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

Open an [issue](https://github.com/RayvenClaw/pylon/issues) with the version of Pylon (*Settings, About*) and of Proxmox, the phone, what you did and what the app said. Leave out addresses, tokens and names you do not want to publish.
