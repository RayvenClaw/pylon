No account, no advertising, no statistics. The app talks only to the servers you add.

## What is kept

Servers and settings stay on the phone, and are left out of Android's cloud backup. Passwords, token secrets, API keys and tickets are encrypted with a key that the phone's key store holds and never gives out.

On a new phone you add your servers again.

## The connection

Always HTTPS. A certificate that the phone does not trust is accepted only after you have compared its fingerprint, and then only that one. See [Adding a server](Adding-a-server#the-certificate).

Unraid can also be reached over plain HTTP; the app never does that, because anyone in between could read the key.

Do not open the port of your server to the internet for this app. Use a VPN.

## Lock

*Settings, Lock the app* asks for fingerprint, face or the phone's PIN, and hides the app in the list of recent ones. Being away for less than 30 seconds does not lock it.

The lock is for a phone that somebody else holds. For one that could be stolen, use an API token or key with few rights, and delete it if it happens.

## Permissions

| Permission | What for |
|---|---|
| Internet, network state, local network | Reaching your servers |
| Notifications | [Alerts](Alerts-and-widget), only if you turn them on |
| Biometrics | The lock |
| Start with the phone | Going on with alerts and widget after a restart |
