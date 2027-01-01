No account, no advertising, no statistics. The app talks only to the servers you add.

## What is kept

Servers and settings stay on the phone, and are left out of Android's cloud backup. Passwords, token secrets, API keys and tickets are encrypted with a key that the phone's key store holds and never gives out.

If *Remember the password* is off, the password is only in memory while the app runs. The ticket that Proxmox gives for it lasts two hours and is kept, encrypted, so that you are not asked each time.

On a new phone you add your servers again.

## The connection

Always HTTPS. A certificate that the phone does not trust is accepted only after you have compared its fingerprint, and then only that one. See [Adding a server](Adding-a-server#the-certificate).

For a cluster, the app takes the fingerprints of the other nodes from the node that you have compared. So you compare one, not all.

Unraid can also be reached over plain HTTP; the app never does that, because anyone in between could read the key.

Do not open the port of your server to the internet for this app. Use a VPN.

## Lock

*Settings, Lock the app* asks for fingerprint, face or the phone's PIN, and hides the app in the list of recent ones. Screenshots of it are then not possible either. Being away for less than 30 seconds does not lock it.

It needs a screen lock on the phone. If that is removed later, the app opens without asking.

The widget and notifications are outside of the lock.

## If the phone is lost

The lock is for a phone that somebody else holds for a moment. If it was stolen:

1. Delete its API token or key on the server, or change the password of the account.
2. Look in the log of tasks whether something happened that was not you.

That is quick if the phone has an account of its own, with few rights. See [Rights and tokens](Rights-and-tokens).

## Permissions

| Permission | What for |
|---|---|
| Internet, network state, local network | Reaching your servers |
| Notifications | [Alerts](Alerts-and-widget), only if you turn them on |
| Biometrics | The lock |
| Start with the phone | Going on with alerts and widget after a restart |

It asks for no access to your files. What you upload or save, you choose each time in Android's own window.
