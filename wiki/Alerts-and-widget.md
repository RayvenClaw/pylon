## Alerts

Turn on *Settings, Announce failures*, and allow notifications when Android asks. About every 15 minutes the phone then asks your servers, and tells you about:

| Server | What is told |
|---|---|
| Proxmox VE | Tasks that failed in the last day, such as a backup. Nodes that are offline, and a lost quorum. Storages and root file systems that are too full. Guests in error under high availability |
| Backup Server | Tasks that failed in the last day. Datastores that are too full |
| Unraid | An array that is not started. Disks that are missing, disabled or have read errors. A failed parity check. An array or pools that are too full. Its own unread warnings and alerts |

Each is told once, and again only if it was gone in between. What is too full you say under *Call a storage full from*: 90 % unless you change it.

Tapping a message opens the server it is about. On a locked phone Android can hide what it says, if its own settings say so.

### So that it works

* **The phone must reach the server at that time.** In another network that needs a VPN that is always on.
* **Use an [API token](Rights-and-tokens#a-token-that-can-only-look) if the account has a second factor.** Otherwise the server cannot be asked any more once the sign-in has run out, and the widget says *Open Pylon to sign in*. The same goes for a password that is not remembered.
* **Android decides when exactly**, and waits longer when the phone rests. If nothing comes for hours, take Pylon out of the battery saving in Android's settings.

Do not rely on it alone for anything important. Proxmox can send mail itself (*Datacenter, Notifications*), and so can Unraid (*Settings, Notification Settings*).

### Servers that do not answer

They are not announced at first, because mostly it is the phone that is in the wrong place. Turn on *Also servers that do not answer* if the phone reaches them from everywhere. It is told after two tries in a row, and again when the server is back. The widget and the dashboard say it in any case.

## Widget

Hold an empty place on the home screen, choose *Widgets*, and look for Pylon. It can be made larger.

It shows each server with how it is, the first thing that is wrong and how many more there are, and when it last looked. It is renewed about every 15 minutes, also without alerts. Tapping it opens the app.

| It says | Meaning |
|---|---|
| Not reachable | The phone has no way to the server, or it is off |
| Open Pylon to sign in | The password or a second factor is needed |
| Refuses the sign-in | The password, token or key does not count any more |
| Its certificate is not known | It has a new one. Open the server in the app and [compare it](Questions-and-problems#it-asks-for-the-certificate-again) |
| The API key may not look at anything | The key of Unraid has no permissions |

What the widget shows can be read without unlocking the app.
