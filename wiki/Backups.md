## One guest

Open the guest, *Backups*, and the plus. Choose where to, and how:

| Mode | Meaning |
|---|---|
| Snapshot | The guest keeps running |
| Suspend | A short pause |
| Stop | It is shut down for it. The most consistent |

A **protected** backup is never removed by pruning.

## Restoring

Tap a backup, *Restore*. Under another ID it becomes a copy; turn on *New MAC addresses* if the original runs too. *Overwrite* replaces the guest with that ID, and its disks.

Restore one now and then just to see that it works.

## Jobs

*Overview, Backup jobs* lists what is backed up by itself, and below it every guest that is **in no job**. A job has a schedule (`21:00`, `mon..fri 02:00`), takes all guests, chosen ones or those of a pool, and may say how many backups to keep, like `keep-last=3,keep-weekly=2`.

*Run now* does the same backup at once.
