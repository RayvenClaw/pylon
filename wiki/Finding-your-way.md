How the app is laid out, and what is the same on every page.

## The main pages

The bar at the bottom leads to the main pages of the server you are on. Which they are depends on its kind:

| Server | Pages in the bar |
|---|---|
| Proxmox VE | Overview, Guests, Nodes, Tasks |
| Backup Server | Overview, Datastores, Jobs, Tasks |
| Unraid | Overview, Docker, VMs, Array, Notices |

**The plus in the middle** makes something new: a virtual machine, a container, a backup job, or on a Backup Server a prune, verify or sync job. Another server can be added there too. Unraid has no plus, because nothing can be made through its API.

At the top of each main page:

* **The title** opens the list of your servers. Tap one to change to it, or *Dashboard* to see all together.
* **The stack of sheets** leads to the [dashboard](Overview-and-graphs#dashboard). It is there when you have more than one server.
* **The gear** opens the [settings](#settings).

## On every page

* **Tap** a line to open it. If there is nothing to open, its menu appears.
* **Hold** a line, or tap its three dots, for what can be done with it.
* **The dots at the top** have what concerns the whole page, and **the plus at the top** adds to its list.
* **Pull down** to ask the server again. Most pages also do that by themselves, every few seconds, while you look at them.
* **Back** goes one page up. From the overview it leads to the dashboard, or out of the app if you have only one server.

Colours mean the same everywhere: green is running or well, amber wants a look, red is wrong, grey is off.

## What is asked before it happens

What cannot be undone, or stops something, is asked about first. For the worst you have to type a name or number, so that a slip of the finger is not enough: the ID to delete a guest, the name of a node to reboot or shut it down, the name of an Unraid container to remove it, the ID of a backup group to delete all of it.

## Tasks

What takes longer, such as a backup or a migration, is a **task** of the server. A message at the lower edge says that it began, and later how it ended. Its *Log* opens what the task says, line by line, while it runs. You can leave the page or the app: the task goes on without it.

The page **Tasks** has all recent ones, also those that others started or that ran by themselves, with *Running* and *Failed* as filters. Open a task that runs to stop it with *Stop this task*. What it has begun may then be left half done.

Guests and nodes have a **Task history** of their own. Unraid has no tasks: there the app says when an action is over.

## Settings

| Setting | What it does |
|---|---|
| Servers | Tap one to change its address, name or sign-in, to put it first in the list, or to remove it from the phone. Nothing changes on the server |
| Look | Light, dark or as the phone, and the colour of the app |
| Lock the app | Asks for fingerprint, face or PIN. See [Privacy and security](Privacy-and-security#lock) |
| Announce failures | [Alerts](Alerts-and-widget). Below it: also for servers that do not answer |
| Call a storage full from | 80, 85, 90 or 95 %, or never. It counts for alerts, widget and dashboard |
| About | The version, the source code and the licences |

Next: [Dashboard, overview and graphs](Overview-and-graphs)
