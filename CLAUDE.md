# Pylon

Android app for Proxmox VE, Proxmox Backup Server and Unraid, GPL-3.0-only. Kotlin, Compose (foundation only, no Material).
A new dependency, icon, font or copied file needs its licence checked and listed in docs/licences.md and the app.

- `core/` plain Kotlin: HTTP API, certificate pinning, sign-in, consoles (RFB, terminal). No Android.
- `app/` `data/` storage, `ui/` screens. `com/termux/terminal` is copied from Termux (Apache-2.0).
- The look follows noteket and brotikett (`ui/Theme.kt`, `Parts.kt`, `Moves.kt`, `Fingers.kt` come from there).
- Everything runs in Docker: `sh scripts/check.sh` before a commit.
- Live tests: `sh scripts/lab/lab.sh up && sh scripts/lab/lab.sh provision && sh scripts/lab/data.sh && sh scripts/lab/disks.sh && sh scripts/lab/agent.sh && sh scripts/lab/unraid.sh up`, then
  `PYLON_LAB=1 sh scripts/gradle.sh :app:testDebugUnitTest`. Never point a test at a server that is in use.
- Whatever is shown depends on `shell.server`, which Compose watches; never read the current server from `store.settings.value` in a page.
- What a user sees changes: change the page in `wiki/` too (published from `main`). Charts are described in `ui/Graphs.kt`.
- A release is a `v*` tag (`.github/workflows/apk.yaml`).
