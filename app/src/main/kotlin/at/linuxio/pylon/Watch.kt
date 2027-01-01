package at.linuxio.pylon

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import at.linuxio.pylon.api.Product
import at.linuxio.pylon.api.bool
import at.linuxio.pylon.api.child
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.num
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.str
import at.linuxio.pylon.data.Server
import at.linuxio.pylon.ui.failed
import at.linuxio.pylon.ui.plural
import at.linuxio.pylon.ui.what
import kotlinx.serialization.json.JsonObject
import kotlin.concurrent.thread

/** How a server is, in two lines, and what is wrong with it. Each trouble has a key, so that it is told once. */
class Health(
    val line: String, val troubles: Map<String, String>, val reached: Boolean = true,
    /** null if the server did not say. */
    val sums: Sums? = null,
    /** Its guests, as /cluster/resources names them. */
    val guests: List<JsonObject> = emptyList(),
    /** The nodes that answer. */
    val online: List<String> = emptyList(),
) {
    val running get() = guests.filter { it.str("status") == "running" }
}

/** What a server has of everything, and how much of it is taken. They can be added up. */
class Sums(
    val cores: Double = 0.0, val busy: Double = 0.0, val memory: Long = 0, val memoryUsed: Long = 0,
    /** Where guests and files lie. What is on a Backup Server counts there. */
    val storage: Long = 0, val storageUsed: Long = 0, val backup: Long = 0, val backupUsed: Long = 0,
    val nodes: Int = 0, val nodesUp: Int = 0, val guests: Int = 0, val guestsUp: Int = 0, val stores: Int = 0,
) {
    operator fun plus(o: Sums) = Sums(
        cores + o.cores, busy + o.busy, memory + o.memory, memoryUsed + o.memoryUsed, storage + o.storage, storageUsed + o.storageUsed,
        backup + o.backup, backupUsed + o.backupUsed, nodes + o.nodes, nodesUp + o.nodesUp, guests + o.guests, guestsUp + o.guestsUp, stores + o.stores,
    )
}

/** The storages there are: one that is shared is named by every node, and is one all the same. */
fun storagesOf(resources: List<JsonObject>) =
    resources.filter { it.str("type") == "storage" && it.str("status") == "available" }.distinctBy { if (it.bool("shared")) it.str("storage") else it.str("id") }

fun sumsOf(nodes: List<JsonObject>, resources: List<JsonObject>): Sums {
    val up = resources.filter { it.str("type") == "node" && it.str("status") == "online" }
    val guests = resources.filter { (it.str("type") == "qemu" || it.str("type") == "lxc") && !it.bool("template") }
    val stores = storagesOf(resources).filter { it.str("plugintype") != "pbs" }
    return Sums(
        cores = up.sumOf { it.num("maxcpu") ?: 0.0 }, busy = up.sumOf { (it.num("cpu") ?: 0.0) * (it.num("maxcpu") ?: 0.0) },
        memory = up.sumOf { it.long("maxmem") }, memoryUsed = up.sumOf { it.long("mem") },
        storage = stores.sumOf { it.long("maxdisk") }, storageUsed = stores.sumOf { it.long("disk") },
        nodes = nodes.size, nodesUp = nodes.count { it.bool("online") }, guests = guests.size, guestsUp = guests.count { it.str("status") == "running" },
    )
}

private fun over(used: Long, total: Long, full: Int) = total > 0 && used * 100 >= total * full

fun health(app: App, server: Server): Health = try {
    val api = app.hub.api(server.id)
    val troubles = LinkedHashMap<String, String>()
    val since = System.currentTimeMillis() / 1000 - 24 * 3600
    if (server.product == Product.VE) {
        val status = api.get("cluster/status").list
        val resources = api.get("cluster/resources").list
        if (status.any { it.str("type") == "cluster" && !it.bool("quorate") }) troubles["quorum"] = "The cluster has no quorum"
        val nodes = status.filter { it.str("type") == "node" }
        nodes.filter { !it.bool("online") }.forEach { troubles["node/${it.str("name")}"] = "Node ${it.str("name")} is offline" }
        api.get("cluster/tasks").list.filter { it.long("starttime") >= since && it.failed }.forEach { troubles[it.str("upid")] = "${it.what} failed on ${it.str("node")}" }
        val full = app.store.settings.value.full
        storagesOf(resources)
            .filter { over(it.long("disk"), it.long("maxdisk"), full) }
            .forEach { troubles["full/${if (it.bool("shared")) "" else it.str("node")}/${it.str("storage")}"] = "Storage ${it.str("storage")}${if (it.bool("shared")) "" else " on ${it.str("node")}"} is ${it.long("disk") * 100 / it.long("maxdisk")} % full" }
        resources.filter { it.str("type") == "node" && over(it.long("disk"), it.long("maxdisk"), full) }
            .forEach { troubles["root/${it.str("node")}"] = "The root file system of ${it.str("node")} is ${it.long("disk") * 100 / it.long("maxdisk")} % full" }
        resources.filter { (it.str("type") == "qemu" || it.str("type") == "lxc") && it.str("hastate") == "error" }.forEach { troubles["ha/${it.long("vmid")}"] = "${it.str("name")} is in error under high availability" }
        val sums = sumsOf(nodes, resources)
        Health(
            "${sums.nodesUp}/${sums.nodes} nodes · ${sums.guestsUp}/${sums.guests} guests running", troubles, sums = sums,
            guests = resources.filter { it.str("type") == "qemu" || it.str("type") == "lxc" }.sortedBy { it.long("vmid") },
            online = nodes.filter { it.bool("online") }.map { it.str("name") },
        )
    } else {
        api.get("nodes/localhost/tasks", "since" to since, "limit" to 500).list.filter { it.failed }.forEach { troubles[it.str("upid")] = "${it.what} failed" }
        val stores = api.get("status/datastore-usage").list
        stores.filter { over(it.long("used"), it.long("total"), app.store.settings.value.full) }.forEach { troubles["full/${it.str("store")}"] = "${it.str("store")} is ${it.long("used") * 100 / it.long("total")} % full" }
        // who may see only the datastores is not told about the machine
        val machine = runCatching { api.get("nodes/localhost/status").obj }.getOrNull()
        val cores = machine?.child("cpuinfo")?.num("cpus") ?: 0.0
        Health(
            plural(stores.size, "datastore"), troubles,
            sums = Sums(
                cores = cores, busy = cores * (machine?.num("cpu") ?: 0.0), memory = machine?.child("memory")?.long("total") ?: 0, memoryUsed = machine?.child("memory")?.long("used") ?: 0,
                backup = stores.sumOf { it.long("total") }, backupUsed = stores.sumOf { it.long("used") }, stores = stores.size,
            ),
        )
    }
} catch (e: at.linuxio.pylon.api.CodeNeeded) {
    Health("Open Pylon to sign in", emptyMap())
} catch (e: at.linuxio.pylon.api.SignInNeeded) {
    Health("Open Pylon to sign in", emptyMap())
} catch (e: at.linuxio.pylon.api.UnknownCertificate) {
    Health("Its certificate is not known", emptyMap(), reached = false)
} catch (e: at.linuxio.pylon.api.ApiError) {
    Health(if (e.status == 401) "Refuses the sign-in" else "Answers with an error: ${e.message?.lineSequence()?.first()}", emptyMap(), reached = false)
} catch (e: Exception) {
    Health("Not reachable", emptyMap(), reached = false)
}

/**
 * What is to be told of a server that was not reached [misses] times in a row before, and is [reached] now or not. Once is
 * nothing: a phone loses its network all the time. The first is how often it was missed by now.
 */
fun absence(misses: Int, reached: Boolean): Pair<Int, String?> = when {
    reached -> 0 to if (misses >= 2) "It answers again" else null
    else -> (misses + 1).coerceAtMost(3) to if (misses == 1) "It cannot be reached" else null
}

/** Looks at the servers now and then, for the notifications and the widget. */
class Watch : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread {
            runCatching { look(application as App) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false

    private fun look(app: App) {
        val settings = app.store.settings.value
        val seen = app.getSharedPreferences("seen", Context.MODE_PRIVATE)
        val lines = settings.servers.map { server ->
            val health = health(app, server)
            val known = seen.getStringSet(server.id, emptySet()).orEmpty()
            val fresh = health.troubles.filterKeys { it !in known }
            val (misses, absent) = absence(seen.getInt("misses/${server.id}", 0), health.reached)
            seen.edit().putInt("misses/${server.id}", misses).apply()
            val news = fresh.values + listOfNotNull(absent.takeIf { settings.absent })
            if (settings.watch && news.isNotEmpty()) tell(server, news)
            // an unreachable server says nothing about what was told before
            if (health.reached) seen.edit().putStringSet(server.id, health.troubles.keys.toSet()).apply()
            server.name to health
        }
        Status.show(app, lines)
    }

    private fun tell(server: Server, troubles: List<String>) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Failures", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            this, server.id.hashCode(), Intent(this, MainActivity::class.java).putExtra(MainActivity.SERVER, server.id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = troubles.take(6).joinToString("\n")
        manager.notify(
            server.id.hashCode(),
            Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.icon_front).setContentTitle(server.name)
                .setContentText(troubles.first()).setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true)
                // on a locked phone only that something happened
                .setVisibility(Notification.VISIBILITY_PRIVATE).build(),
        )
    }

    companion object {
        private const val CHANNEL = "failures"
        private const val OFTEN = 1
        private const val NOW = 2

        /** Runs only if somebody asked for it: with notifications or a widget. */
        fun plan(context: Context) {
            val app = context.applicationContext as App
            val jobs = context.getSystemService(JobScheduler::class.java)
            val widgets = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, Status::class.java)).isNotEmpty()
            if (!app.store.settings.value.watch && !widgets) return jobs.cancel(OFTEN)
            if (jobs.getPendingJob(OFTEN) != null) return
            jobs.schedule(job(context, OFTEN).setPeriodic(15 * 60_000L).setPersisted(true).build())
        }

        fun now(context: Context) {
            context.getSystemService(JobScheduler::class.java).schedule(job(context, NOW).setOverrideDeadline(0).build())
        }

        private fun job(context: Context, id: Int) = JobInfo.Builder(id, ComponentName(context, Watch::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
    }
}
