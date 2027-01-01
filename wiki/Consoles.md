Containers and nodes have a terminal, virtual machines a screen. Open it with *Console* of a guest, or *Shell* of a node.

<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/console.png" width="240" alt="The screen of a virtual machine">

## Keys

Tap the keyboard in the title to show or hide the keyboard of the phone. The row above it has the keys a phone lacks: Esc, Tab, Ctrl, Alt, the arrows, and further to the side Home, End, page up and down, Del, and F1 to F12. *Ctrl* and *Alt* count for the next key: tap *Ctrl*, then type `c`.

A keyboard that is connected to the phone works too.

## Terminal

| What you do | What it does |
|---|---|
| Tap | Shows or hides the keyboard |
| Move a finger up or down | Goes back to what was said before |
| Two fingers apart or together | Larger or smaller letters |

The menu pastes, copies everything, changes the size of the letters, and connects again if the line was lost. To copy only a part, copy everything and take the part out of it in another app.

## Screen of a virtual machine

| What you do | What it does |
|---|---|
| Tap | Left click |
| Rest a finger, or tap with two | Right click |
| Two fingers apart or together | Zoom, around the place between them |
| Two fingers up or down, when not zoomed | Turns the mouse wheel |
| One or two fingers, when zoomed | Move the picture |
| *Drag with the left button* in the menu | One finger then drags, until you turn it off |

The arrows in the title give the **whole screen** to the machine; go back to leave that.

In the menu:

* **Send Ctrl+Alt+Del**, for example to sign in to Windows.
* **Type the clipboard** types it key by key, which is handy for long passwords.
* **Fit the screen** undoes the zoom.
* **Serial terminal**, if the machine has a serial port. It is a real terminal, so text can be copied. See [below](#a-serial-terminal).
* **Connect again**, if the line was lost.

If the pointer is not where you tap, turn on *Tablet for the pointer* under *Options* of the machine.

## A serial terminal

1. Under *Hardware, +*, choose *Add a serial port*. Then shut the machine down and start it.
2. In a Linux with systemd: `systemctl enable --now serial-getty@ttyS0`.
3. Open the console, and in its menu *Serial terminal*.

The app opens the first port, `serial0`.

## What does not work

* An API token cannot open the shell of a node. Sign in with a password for that.
* SPICE is not supported. A machine with that display still shows its picture here.
* The screen of a virtual machine on Unraid is only in its web interface.
