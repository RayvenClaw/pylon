## Telling what is wrong, or what works

Open an [issue](https://github.com/RayvenClaw/pylon/issues) with the version of Pylon (*Settings, About*) and of Proxmox, the phone, what you did and what happened. Leave out addresses, tokens and keys. Look at [Questions and problems](Questions-and-problems) first.

Reports about what the test servers cannot do are especially welcome: a real Unraid server, Ceph, disks with SMART, Windows machines, devices passed through, and a real failover. See [Not tried](What-it-cannot-do#not-tried).

## Changing the code

1. Read [How the code is arranged](How-the-code-is-arranged), above all *What must stay true*.
2. Run `sh scripts/check.sh`. See [Building and testing](Building-and-testing).
3. Look at the pictures of the pages you changed, also dark.
4. If a user sees the change, change the page here too. See [This wiki](#this-wiki).
5. Open a pull request, and say what you could not test.

What you contribute comes under the same licence as the app: GPL-3.0-only.

## This wiki

The pages are in the folder [`wiki/`](https://github.com/RayvenClaw/pylon/tree/main/wiki) of the repository, and are published from there when `main` changes. Change them there, in a pull request.

* A new page also goes into `_Sidebar.md` and `Home.md`.
* Link to another page by its name without `.md`, as in `[Guests](Guests#adding-one)`.
* Pictures go into `wiki/images` and are linked with their whole address, `https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/…`. They show throwaway servers only, never real names or addresses.
* Call things what the app calls them, and write menus like *Overview, Storage*.

 What is changed here on the website is overwritten the next time.
