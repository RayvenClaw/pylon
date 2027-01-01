Tap **Add a server**. Choose *Proxmox VE*, *Backup Server* or *Unraid*, and enter the address. Without a port, 8006, 8007 or 443 is used. Of a cluster, any one node is enough.

## The certificate

Proxmox and Unraid sign their own certificate unless you gave them another. The app then shows its SHA-256 fingerprint. Compare it with the one in the web interface (*System, Certificates* of that node), or on the server itself:

```sh
openssl x509 -in /etc/pve/local/pve-ssl.pem -noout -fingerprint -sha256      # Proxmox VE
proxmox-backup-manager cert info | grep Fingerprint                          # Backup Server
openssl x509 -in /boot/config/ssl/certs/*_unraid_bundle.pem -noout -fingerprint -sha256   # Unraid
```

Tap **It matches** only if it does. From then on, only this certificate is accepted for this server. If it changes, the app asks again.

## Signing in to Proxmox

**With a password:** the user needs its realm, such as `root@pam` or `jane@pve`. If a second factor is set up, the app asks for the code of your authenticator, or for a recovery key. Security keys (WebAuthn) are not supported. *Remember the password* can be turned off; you are then asked for it.

**With an API token:** create one in the web interface (*Datacenter, Permissions, API Tokens*) or in the app under *Users*. Enter its id, like `root@pam!phone`, and the secret. A token:

* can be taken away without changing your password,
* has only the rights you give it, if *Privilege Separation* is on. Then it has none until you add a permission,
* cannot open the shell of a node, because Proxmox does not allow that,
* needs no second factor, so it is the better choice for [alerts](Alerts-and-widget).

## Unraid

Two things have to be set in its web interface, under *Settings, Management Access*:

1. **Use SSL/TLS** is *Yes* or *Strict*. With *No* there is only plain HTTP, and the app does not send a key over that. With *Yes*, enter the address, such as `tower.local`, and compare the certificate. With *Strict*, enter the long address ending in `myunraid.net` that the browser shows. If the HTTPS port is not 443, add it to the address.
2. **API Keys** has a key for the app. The role *Viewer* can only look, *Admin* can do everything the app offers. You can also choose single permissions; the app then shows what the key may see.

Paste the key into the app. It can be deleted there at any time without changing a password.

## Rights

What the user may not do, the app cannot do either. To only look, the role `PVEAuditor` on `/` is enough for Proxmox VE, `Audit` for the Backup Server, and the role *Viewer* for Unraid.

## Several servers

Tap the name at the top of a main page to change to another one, to add one, or to go to the [dashboard](Overview-and-graphs#dashboard), which shows all of them together.

The first in that list is the one you want most often: open a server in the settings, and choose *Put it first in the list*.

Of a cluster the app remembers the other nodes. If the one you entered does not answer, it turns to them.

Next: [Dashboard, overview and graphs](Overview-and-graphs)
