## Telling what is wrong, or what works

Open an [issue](https://github.com/RayvenClaw/pylon/issues) with the version of Pylon (*Settings, About*) and of Proxmox, the phone, what you did and what happened. Reports about ZFS, Ceph, replication and a real failover are especially welcome: the test servers cannot do those.

## Changing the code

1. Read [How the code is arranged](How-the-code-is-arranged), above all *What must stay true*.
2. Run `sh scripts/check.sh`. See [Building and testing](Building-and-testing).
3. Look at the pictures of the pages you changed, also dark.
4. Open a pull request, and say what you could not test.

What you contribute comes under the same licence as the app: GPL-3.0-only.

## This wiki

The pages are in the folder [`wiki/`](https://github.com/RayvenClaw/pylon/tree/main/wiki) of the repository, and are published from there when `main` changes. Change them there. What is changed here on the website is overwritten the next time.
