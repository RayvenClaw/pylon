# Pylon

A free Android app to manage Proxmox VE, its clusters, and Proxmox Backup Server. No account, no ads, no tracking.
It talks to your servers and to nothing else. GPL-3.0-only.

| | | | |
|---|---|---|---|
| ![Overview](docs/overview.png) | ![A guest](docs/guest.png) | ![Nodes](docs/nodes.png) | ![Console](docs/console.png) |

Not made or endorsed by Proxmox Server Solutions GmbH. Proxmox is their trademark.

## What it does

**Proxmox VE, one node or a cluster**

- Overview of the load, what runs, and what failed. Guests with search and filters, and actions on many at once.
- Virtual machines and containers: start, shut down, stop, reboot, pause, hibernate, reset. Create, clone, migrate,
  turn into a template, delete. Hardware, options, disks, network cards. Charts.
- Consoles inside the app: the screen of a machine (VNC) and terminals of containers, serial ports and nodes.
- Snapshots, backups, restore, backup jobs.
- Nodes: updates, services, disks with SMART, ZFS and LVM, network bridges, firewall, system log, wake-on-LAN.
- Storage: content, upload, download from a URL, container templates.
- High availability, replication, firewall, users, API tokens, permissions, pools, cluster log, Ceph status.

**Proxmox Backup Server**

- Datastores, namespaces, backup groups and snapshots: verify, protect, comment, delete.
- Prune, garbage collection, and prune, verify and sync jobs.

**On the phone**

- Several servers. In a cluster the app turns to another node if the one you entered does not answer.
- Sign in with a password (with TOTP or a recovery key) or an API token.
- A server's own certificate is accepted only after you have compared its fingerprint, and then only that one.
- Passwords and tokens are encrypted with a key of the phone's keystore. App lock with fingerprint or PIN.
- A widget, and notifications when a node, a guest or a task has trouble (looked at every 15 minutes).
- Android 10 or newer. Light and dark.

Not in it: Proxmox Mail Gateway, security keys (WebAuthn) as second factor, and setting up a cluster, Ceph, SDN or
sync remotes; the web interface does those.

## How far it is tested

Against Proxmox VE 9.3 (two nodes in a cluster) and a Proxmox Backup Server, all of them throwaway machines on one
computer: every page is opened and most actions are done through the app's own forms
(`app/src/test/kotlin/at/linuxio/pylon/TourTest.kt`, `ActionsTest.kt`). These run on the computer with Robolectric.

The signed APK was also tried in an Android 14 emulator: adding a server and comparing its certificate, the overview,
guests, the screen of a machine, and typing into a container's terminal.

**Not yet tried on a real phone.** Not tried anywhere: gestures and typing on the screen of a virtual machine, the app
lock, the widget and the notifications. Not tried because the test machines cannot: ZFS, replication, Ceph, real disks
with SMART, passing hardware through, and a node failing over under high availability.

Take care with it the first time, as with any tool that can delete your machines.

## Installing

Android 10 or newer. Get `pylon-v….apk` from the [releases](https://github.com/RayvenClaw/pylon/releases/latest), copy it
to the phone and open it.

## Building

Only Docker is needed.

```sh
sh scripts/check.sh                                    # tests and lint
sh scripts/new-signing-key.sh ~/pylon-key              # once
KEY=~/pylon-key sh scripts/build-apk.sh 0.1.0          # pylon-v0.1.0.apk
```

For the tests against real servers, `scripts/lab` sets them up in QEMU (about 10 GB of disk; slow without KVM):

```sh
sh scripts/lab/lab.sh up && sh scripts/lab/lab.sh provision && sh scripts/lab/data.sh
PYLON_LAB=1 sh scripts/gradle.sh :app:testDebugUnitTest
sh scripts/lab/lab.sh down
```

## Releasing

A `v*` tag builds, signs and attaches the APK (`.github/workflows/apk.yaml`). It needs the repository secrets
`ANDROID_KEYSTORE_BASE64` (`base64 -w0 pylon.p12`) and `ANDROID_KEYSTORE_PASSWORD`.

## Licence

GPL-3.0-only, see [LICENSE](LICENSE). What else is in the app and under which terms: [docs/licences.md](docs/licences.md).
