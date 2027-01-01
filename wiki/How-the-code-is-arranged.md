| Folder | What is in it |
|---|---|
| `core/` | Plain Kotlin, no Android: the HTTP API, pinned certificates, signing in, and the consoles (RFB and terminal) |
| `app/…/data/` | Servers and settings, encrypted secrets |
| `app/…/ui/` | The pages. `Theme.kt` and `Parts.kt` are the look, `Moves.kt` and `Fingers.kt` how it moves, as in [noteket](https://github.com/RayvenClaw/noteket) |
| `app/…/Watch.kt`, `Status.kt` | Alerts and the widget |
| `app/…/com/termux/terminal/` | The terminal emulator of Termux, copied (Apache-2.0) |
| `scripts/lab/` | The servers for the live tests |

Most pages are one of two things: `Shell.list(…)`, a list of `Item`s with menus, or `Shell.form(…)`, a list of questions and what to send. `Shell.act(…)` does something and follows its task. `Unraid.kt` in `core/` asks the GraphQL API of Unraid: a field marked with `?` in a query is left out if the version of the server does not have it. `Unraid.kt` in `ui/` has its pages. Charts are described in `Graphs.kt` and drawn in `Charts.kt`.

## What must stay true

* Nothing of Proxmox' or Unraid's code, and nothing of another app, is copied. The API is used as its documentation describes it.
* What cannot be undone is asked about first. What destroys a guest wants its ID typed.
* A certificate is never accepted without being asked about.
* A server's page never asks another server: whatever depends on the server reads `shell.server`.
* Settings are kept as JSON: a new field needs a default.
* A new dependency, icon, font or copied file has its licence checked and listed in [`docs/licences.md`](https://github.com/RayvenClaw/pylon/blob/main/docs/licences.md) and in the app.
