## Alerts

*Settings, Announce failures*. About every 15 minutes the phone asks your servers, and tells you once about:

* tasks that failed, such as a backup,
* nodes that went offline, and a lost quorum,
* storages, datastores and root file systems that are fuller than the limit you choose,
* guests in error under high availability,
* on Unraid: an array that is not started, disks that are missing, disabled or have read errors, a failed parity check, pools that are too full, and its own unread warnings and alerts.

Android decides when exactly, and waits longer when the phone rests. Do not rely on it alone for anything important; Proxmox can send mail itself (*Datacenter, Notifications*), and so can Unraid (*Settings, Notification Settings*).

The phone must be able to reach the server at that time. In another network that needs a VPN that is always on.

**A server with a second factor** cannot be asked once its sign-in has run out. Use an [API token](Adding-a-server#signing-in) for it.

**A server that does not answer** is not announced at first, because mostly it is the phone that is in the wrong place. Turn on *Also servers that do not answer* if the phone reaches them from everywhere. It is told after two tries in a row, and again when the server is back. The widget and the dashboard say it in any case.

Tapping a message opens the server it is about.

## Widget

It shows each server in two lines, and the first thing that is wrong. Tapping it opens the app.
