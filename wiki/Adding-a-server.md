1. Tap **Add a server**. Later you find it in the list under the title, in the settings, and behind the plus in the middle.
2. Choose *Proxmox VE*, *Backup Server* or *Unraid*.
3. Enter the [address](#the-address) and, if you like, a name.
4. Enter how to [sign in](#signing-in-to-proxmox), and tap **Connect**.
5. Compare the [certificate](#the-certificate) if the app asks.

Nothing is kept before the server has answered and accepted the sign-in.

## The address

A name or an IP address is enough, such as `pve.lan` or `192.168.1.10`. IPv6 works too. Without a port, the usual one is taken:

| Server | Port |
|---|---|
| Proxmox VE | 8006 |
| Backup Server | 8007 |
| Unraid | 443 |

For another port add it, as in `pve.lan:8443`. The connection is always HTTPS, and a path behind the address is ignored, so a reverse proxy has to offer the server under a name or port of its own.

**Of a cluster**, any one node is enough. The app learns the others from it, with their certificates. If the one you entered does not answer, it turns to them. Do not add each node by itself, or their guests are counted several times on the dashboard.

## The certificate

Proxmox and Unraid sign their own certificate unless you gave them another. The app then shows its SHA-256 fingerprint. Compare it with the one in the web interface of Proxmox (*System, Certificates* of that node), or on the server itself:

```sh
openssl x509 -in /etc/pve/local/pve-ssl.pem -noout -fingerprint -sha256      # Proxmox VE
proxmox-backup-manager cert info | grep Fingerprint                          # Backup Server
openssl x509 -in /boot/config/ssl/certs/*_unraid_bundle.pem -noout -fingerprint -sha256   # Unraid
```

If you uploaded a certificate of your own to a Proxmox VE node, it is in `/etc/pve/local/pveproxy-ssl.pem`.

Tap **It matches** only if it does. From then on, this certificate is accepted for this server. If it changes, the app asks again. A certificate that the phone trusts anyway, such as one of Let's Encrypt, is not asked about.

## Signing in to Proxmox

**With a password:** the user needs its realm, such as `root@pam` or `jane@pve`. Without one, `@pam` is added. If a second factor is set up, the app asks for the code of your authenticator, or for a recovery key. Security keys (WebAuthn) are not supported. *Remember the password* can be turned off; you are then asked for it.

**With an API token:** enter its id, like `root@pam!phone`, and the secret. A token needs no second factor, so it is the better choice for [alerts](Alerts-and-widget), but it cannot open the shell of a node. [Rights and tokens](Rights-and-tokens) shows how to make one that can only look.

If you are not sure which: a password for the server you work on, a token for one you only watch.

## Unraid

Two things have to be set in its web interface, under *Settings, Management Access*:

1. **Use SSL/TLS** is *Yes* or *Strict*. With *No* there is only plain HTTP, and the app does not send a key over that. With *Yes*, enter the address, such as `tower.local`, and compare the certificate. With *Strict*, enter the long address ending in `myunraid.net` that the browser shows. If the HTTPS port is not 443, add it to the address.
2. **API Keys** has a key for the app. Paste it into the app. See [The API key](Unraid#the-api-key).

Unraid needs a version of Pylon newer than 0.4.0.

## Several servers

Tap the name at the top of a main page to change to another one, to add one, or to go to the [dashboard](Overview-and-graphs#dashboard), which shows all of them together.

The first in that list is the one you want most often: open a server in the settings, and choose *Put it first in the list*.

## Changing or removing one

*Settings*, and tap the server. Leave the password, secret or key empty to keep the one that is stored. *Remove from this phone* deletes only what the app knows about it; nothing changes on the server.

Next: [Finding your way](Finding-your-way)
