Nothing but docker is needed. The first run builds the toolchain image and downloads the dependencies.

```sh
git clone https://github.com/RayvenClaw/pylon.git
cd pylon
sh scripts/check.sh
```

| Command | What it does |
|---|---|
| `sh scripts/check.sh` | Lint and all tests that need no server. It must pass before a commit |
| `sh scripts/gradle.sh …` | Anything else of Gradle in the toolchain image |
| `sh scripts/new-signing-key.sh ~/pylon-key` | Makes a signing key, once. Keep a copy of it |
| `KEY=~/pylon-key sh scripts/build-apk.sh 1.2.0` | The signed APK |

A build signed with your own key cannot be installed over a release, because Android wants the same key. Remove the release first.

`check.sh` runs `:core:test`, `:app:lintDebug` and `:app:testDebugUnitTest`. What needs a test server skips itself. To run a single test: `sh scripts/gradle.sh :app:testDebugUnitTest --tests '*.GraphsTest'`.

The containers take at most five processors; `CPUS=2 sh scripts/check.sh` takes fewer.

## Tests against real servers

`scripts/lab` sets up two throwaway Proxmox VE nodes as a cluster, and a Backup Server, in QEMU. It needs about 10 GB of disk and 6 GB of memory, and is slow without KVM.

```sh
sh scripts/lab/lab.sh up && sh scripts/lab/lab.sh provision && sh scripts/lab/data.sh && sh scripts/lab/disks.sh && sh scripts/lab/agent.sh
sh scripts/lab/unraid.sh up
PYLON_LAB=1 sh scripts/gradle.sh :app:testDebugUnitTest -Pscreenshots=/src/app/build/shots
sh scripts/lab/lab.sh down; sh scripts/lab/unraid.sh down
```

`-Pscreenshots=` makes a picture of every page in that folder.

| Server | Address | Sign-in |
|---|---|---|
| Proxmox VE, node 1 and 2 | `https://127.0.0.1:8106`, `https://127.0.0.1:8206` | `root@pam`, `pylon-lab` |
| Backup Server | `https://127.0.0.1:8207` | `root@pam`, `pylon-lab` |
| Stand-in for Unraid, new and old | `https://127.0.0.1:9443`, `https://127.0.0.1:9444` | the key `test-key` |

`sh scripts/lab/lab.sh ssh 1` opens a shell on node 1. The disks are in `/var/tmp/proxapp/lab`, or where `LAB` says.

Unraid needs a USB stick and a licence, so it cannot be set up like that. `scripts/lab/unraid.sh` starts a stand-in instead: it has made-up content, but checks every question against the schema of the real API, in a new and an old version. `--tests '*.UnraidTest'` runs its test alone, which needs nothing else.

| Test | What it does |
|---|---|
| `TourTest` | Opens every page and takes its picture. Nothing may be refused |
| `ActionsTest`, `MoreActionsTest` | Do things through the app's own menus and forms, then ask the server whether they happened |
| `SwitchTest` | Changes between servers of both kinds, the dashboard, and finding a guest on any of them |
| `DisksTest` | ZFS, LVM thin, NFS, SMB and replication, on disks that are files |
| `InsideTest` | The guest agent in a small machine, devices and disks, and single files of a backup |
| `UnraidTest` | Opens the pages of Unraid in a new and an old version, and does everything they offer. Runs against the stand-in |
| `HandsTest` | What fingers do on the screen of a virtual machine. Needs no server |

They run on the computer, with Robolectric. **Never point a test at a server that is in use:** they create and delete guests, users and storages.
