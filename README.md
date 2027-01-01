# Pylon

A free Android app to manage Proxmox VE, its clusters, Proxmox Backup Server and Unraid: one dashboard for all of them, graphs, guests,
consoles, backups and alerts. No account, no ads, no tracking. It talks to your servers and to nothing else. GPL-3.0-only.

| | | | |
|---|---|---|---|
| ![Dashboard](docs/dashboard.png) | ![A guest](docs/guest.png) | ![Charts](docs/graphs.png) | ![Console](docs/console.png) |

**How to use it** is in the [wiki](https://github.com/RayvenClaw/pylon/wiki): adding a server, guests, consoles, backups, alerts, and what to do if something does not work.

Not made or endorsed by Proxmox Server Solutions GmbH or Lime Technology, Inc. Proxmox and Unraid are their trademarks.

## What it does

**Proxmox VE, one node or a cluster**

- Overview of the load, the busiest guests, what runs, and what failed. Guests with search and filters, and actions on many at once.
- Charts of nodes, guests, storages and the whole cluster, from live to a year, with limits, peaks, and when a storage will be full.
- Virtual machines and containers: start, shut down, stop, reboot, pause, hibernate, reset. Create, clone, migrate,
  turn into a template, delete. Hardware, options, disks, network cards, cloud-init, and USB
  and PCI devices of the node. Through the guest agent: what it knows, running a command, setting a password.
- Consoles inside the app: the screen of a machine (VNC) and terminals of containers, serial ports and nodes.
- Snapshots, backups, restore, single files out of a backup, backup jobs, and which guests no job backs up.
- Nodes: updates, services, disks with SMART, ZFS and LVM, network bridges, firewall, system log, wake-on-LAN.
- Storage: add one (folder, NFS, SMB, Backup Server, LVM thin, ZFS), content, upload, download from a URL, container templates.
- High availability with its rules, replication, users, API tokens, permissions, pools, cluster log, Ceph status. Firewall with security groups,
  IP sets and aliases.

**Proxmox Backup Server**

- Datastores, namespaces, backup groups and snapshots: verify, protect, comment, delete. Charts of space and transfer.
- Prune, garbage collection, prune, verify and sync jobs, and the remotes they copy from.

**Unraid** 7.2 or newer, or older with the plugin Unraid Connect

- Docker containers with their load and log: start, stop, restart, pause, update, remove. Virtual machines: power and reset.
- The array: disks, pools, starting and stopping it, parity checks. Shares, drives with SMART, temperatures, network, UPS, logs.
- Its notices: read, archive, delete. Live charts; Unraid keeps no history.

**On the phone**

- A dashboard of all servers together: cores, memory, storage and backup space, what is used and what is free, what is wrong.
  One search for the guests of all of them.
- Several servers. In a cluster the app turns to another node if the one you entered does not answer.
- Sign in with a password (with TOTP or a recovery key) or an API token; to Unraid with an API key.
- A server's own certificate is accepted only after you have compared its fingerprint, and then only that one.
- Passwords, tokens and keys are encrypted with a key of the phone's keystore. App lock with fingerprint or PIN.
- A widget, and notifications when a node, a guest or a task has trouble, a storage fills up, or, if you want, a server is gone (looked at every 15 minutes).
- Android 10 or newer. Light and dark.

Not in it: Proxmox Mail Gateway, security keys (WebAuthn) as second factor, and setting up a cluster, Ceph, SDN or
datastores, and making or configuring anything on Unraid; the web interface does those.

## Tests

The automatic tests run against Proxmox VE 9.3 (two nodes in a cluster) and a Proxmox Backup Server, all of them throwaway
machines: every page is opened, and most actions are done through the app's own forms
(`TourTest`, `ActionsTest`, `MoreActionsTest`, `DisksTest`, `InsideTest` and `SwitchTest` in `app/src/test`), also with ZFS, LVM thin, NFS, SMB,
replication and the guest agent of a small Linux machine. What fingers do on the screen of a virtual machine has a test of its own. Signing in, the console, the app lock,
the widget and the notifications were tried by hand in an Android 14 emulator; signing in, the app lock, saving files out of
a backup and the whole-screen console in an Android 10 one.

Unraid was **not tried on a real server**: it cannot be set up as a throwaway machine. `UnraidTest` opens its pages and does its
actions against a stand-in that checks every question against the schema of the real API, in a new and an old version.

**They do not cover:** what the test machines cannot do: Ceph, real disks with SMART, starting a
machine with hardware passed through, Windows machines, single files out of the backup of a virtual machine (those of containers are tested), and a node failing over under high availability.

Take care with it the first time, as with any tool that can delete your machines.

## Installing

Android 10 or newer. Get `pylon-v….apk` from the [releases](https://github.com/RayvenClaw/pylon/releases/latest), copy it
to the phone and open it.

## Developing

Nothing but docker is needed; the first run builds the toolchain image and downloads the dependencies.

```sh
sh scripts/check.sh                                    # lint and tests
sh scripts/new-signing-key.sh ~/pylon-key              # once; keep a copy of it
KEY=~/pylon-key sh scripts/build-apk.sh 1.2.0          # the signed APK
```

For the tests against real servers, `scripts/lab` sets them up in QEMU (about 10 GB of disk; slow without KVM):

```sh
sh scripts/lab/lab.sh up && sh scripts/lab/lab.sh provision && sh scripts/lab/data.sh && sh scripts/lab/disks.sh && sh scripts/lab/agent.sh
sh scripts/lab/unraid.sh up                              # a stand-in for Unraid
PYLON_LAB=1 sh scripts/gradle.sh :app:testDebugUnitTest
sh scripts/lab/lab.sh down; sh scripts/lab/unraid.sh down
```

### Releasing

`git tag v1.2.3 && git push origin v1.2.3` is all. [`apk.yaml`](.github/workflows/apk.yaml) runs the checks, builds and signs `pylon-v1.2.3.apk`, and attaches it to the release of the tag. The version comes from the tag.

It needs these secrets of the repository (*Settings, Secrets and variables, Actions*):

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | `base64 -w0 ~/pylon-key/pylon.p12` |
| `ANDROID_KEYSTORE_PASSWORD` | `cat ~/pylon-key/password` |

Without them, or with another key than that of the earlier releases, it stops before it builds. *Actions, apk, Run workflow* builds an APK without a release and without the key.

The pages of the wiki are in [`wiki/`](wiki), and [`wiki.yaml`](.github/workflows/wiki.yaml) publishes them when `main` changes.

## Responsible AI disclosure

Much of this repository was written with the help of AI coding tools. I properly tested it, to the best of my ability, with Proxmox VE and Proxmox Backup Server. If
something looks wrong, please say so in an [issue](https://github.com/RayvenClaw/pylon/issues).

## Licence

Copyright © 2027 RayvenClaw

Pylon is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as
published by the Free Software Foundation, **version 3 only** (`GPL-3.0-only`), see [LICENSE](LICENSE). It comes without any
warranty.

What it is made with keeps its own licence: [docs/licences.md](docs/licences.md). The texts are in the app under *Settings, About*.
