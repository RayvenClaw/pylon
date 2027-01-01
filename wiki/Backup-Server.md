<img src="https://raw.githubusercontent.com/wiki/RayvenClaw/pylon/images/backup.png" width="240" alt="A Backup Server">

Add it like any [server](Adding-a-server), as *Backup Server*.

## Datastores

Tap one to see its namespaces and groups, and a group to see its snapshots. A snapshot can be verified, protected, given a comment, or deleted.

In the menu of a datastore:

| | |
|---|---|
| History | Space and transfer as charts, and when it will be full |
| Verify all | Checks that the data is still what was written |
| Prune | Removes old snapshots by rules. It starts as a dry run, which only says what it would do |
| Garbage collection | Frees the space. Pruning alone does not |

What was removed in the last day stays on the disk until a later garbage collection, so the space does not come back at once.

## Jobs

The page **Jobs** has all that the server does by itself: prune, verify and sync jobs, with their last result and next run. Sync jobs copy from another Backup Server, which is set up under **Remotes** on the overview. *Datastores there* shows whether it answers.

Creating a datastore is left to the web interface.
