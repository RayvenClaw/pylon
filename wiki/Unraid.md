Add it like any [server](Adding-a-server), as *Unraid*. You need:

* Unraid 7.2 or newer, or an older one with the plugin *Unraid Connect*, which brings the API,
* Pylon newer than 0.4.0,
* *Use SSL/TLS* set to *Yes* or *Strict*, see [Adding a server](Adding-a-server#unraid),
* an [API key](#the-api-key).

<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/unraid-overview.png" width="240" alt="Overview of an Unraid server"> <img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/unraid-docker.png" width="240" alt="Its containers"> <img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/unraid-array.png" width="240" alt="Its array">

> It was [not tried on a real server](What-it-cannot-do#not-tried) yet, only against a stand-in. If you use it, please [tell](Contributing) how it goes.

## The API key

In the web interface, *Settings, Management Access, API Keys*, create a key with a name such as *Pylon*:

* the role *Viewer* can only look,
* the role *Admin* can do everything the app offers,
* single permissions are possible too; the app then shows what the key may see.

Copy the key into the app. It can be deleted there at any time without changing a password.

## The pages

| Page | What it has |
|---|---|
| **Overview** | What is wrong, what runs, processor, memory, the array and the pools, warnings, and live charts |
| **Docker** | Containers with their processor and memory: start, stop, restart, pause, update, remove |
| **VMs** | Start, shut down, reboot, pause, reset, force stop |
| **Array** | Its disks and pools, starting and stopping it, parity checks and the earlier ones |
| **Notices** | What Unraid tells: read, archive, delete |

The overview also leads to shares, drives with SMART, temperatures, network, the UPS and the logs.

## Containers

Tap one for its load, ports, image, its **log**, and its **web interface**, which opens in the browser.

One with the mark **update** has a newer image. *Update* fetches the newest image and makes the container anew from it; what it keeps in shares stays. *Update all* is in the dots at the top. One that was not made from a template of Unraid cannot be updated here.

*Remove* asks for its name. It keeps the image, and what the container has in shares. What was written inside the container is lost.

## Virtual machines

*Shut down* and *Reboot* ask the system inside to end.

> **Caution:** Unraid waits only 10 seconds for a machine to shut down, and then switches it off. What is not saved by then is lost. For a system that takes longer, shut it down from within.

After *Reboot*, a machine that takes longer may stay off.

## The array

**Stopping it** stops every container and virtual machine, and no share can be reached until it is started again. If its disks are encrypted, the app asks for the passphrase when you start it. It is not kept.

**Parity check:** *Only look for errors* writes nothing. *Also correct the parity* writes it anew where it does not fit the data. If you suspect that a disk is failing, only look first: a correction could write its errors into the parity. A check can be paused and resumed; a cancelled one begins anew.

## Good to know

* **No past.** Unraid keeps no measurements that the app could ask for, so its charts are live only. For a virtual machine there is no processor or memory to see at all.
* **Older versions know less.** What a version has no word for is missing in the app, or the app says so: pausing, updating and removing containers, their log and load, network and temperatures came one after another.
* **Drives may wake.** Opening *Drives* asks each one, which may wake those that sleep. So the app does it only when you open or refresh that page.

Left to the web interface: making containers, virtual machines and shares, changing their settings, plugins, and the screen of a virtual machine.
