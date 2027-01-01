## Alerts

*Settings, Announce failures*. About every 15 minutes the phone asks your servers, and tells you once about:

* tasks that failed, such as a backup,
* nodes that went offline, and a lost quorum,
* storages, datastores and root file systems that are fuller than the limit you choose,
* guests in error under high availability.

Android decides when exactly, and waits longer when the phone rests. Do not rely on it alone for anything important; Proxmox can send mail itself (*Datacenter, Notifications*).

The phone must be able to reach the server at that time. In another network that needs a VPN that is always on.

**A server with a second factor** cannot be asked once its sign-in has run out. Use an [API token](Adding-a-server#signing-in) for it.

A server that cannot be reached is not announced, because mostly it is the phone that is in the wrong place. The widget and the dashboard say so.

## Widget

It shows each server in two lines, and the first thing that is wrong. Tapping it opens the app.
