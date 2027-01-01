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
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.str
import at.linuxio.pylon.data.Server
import at.linuxio.pylon.ui.failed
import at.linuxio.pylon.ui.what
import kotlin.concurrent.thread

/** How a server is, in two lines, and what is wrong with it. Each trouble has a key, so that it is told once. */
class Health(val line: String, val troubles: Map<String, String>)

fun health(app: App, server: Server): Health = try {
    val api = app.hub.api(server.id)
    val troubles = LinkedHashMap<String, String>()
    val since = System.currentTimeMillis() / 1000 - 24 * 3600
    val line = if (server.product == Product.VE) {
        val status = api.get("cluster/status").list
        val resources = api.get("cluster/resources").list
        if (status.any { it.str("type") == "cluster" && !it.bool("quorate") }) troubles["quorum"] = "The cluster has no quorum"
        val nodes = status.filter { it.str("type") == "node" }
        nodes.filter { !it.bool("online") }.forEach { troubles["node/${it.str("name")}"] = "Node ${it.str("name")} is offline" }
        api.get("cluster/tasks").list.filter { it.long("starttime") >= since && it.failed }.forEach { troubles[it.str("upid")] = "${it.what} failed on ${it.str("node")}" }
        val guests = resources.filter { (it.str("type") == "qemu" || it.str("type") == "lxc") && !it.bool("template") }
        "${nodes.count { it.bool("online") }}/${nodes.size} nodes · ${guests.count { it.str("status") == "running" }}/${guests.size} guests running"
    } else {
        api.get("nodes/localhost/tasks", "since" to since, "limit" to 500).list.filter { it.failed }.forEach { troubles[it.str("upid")] = "${it.what} failed" }
        val stores = api.get("status/datastore-usage").list
        stores.filter { it.long("total") > 0 && it.long("used") * 10 >= it.long("total") * 9 }.forEach { troubles["full/${it.str("store")}"] = "${it.str("store")} is nearly full" }
        "${stores.size} datastores"
    }
    Health(line, troubles)
} catch (e: at.linuxio.pylon.api.CodeNeeded) {
    Health("Open Pylon to sign in", emptyMap())
} catch (e: at.linuxio.pylon.api.SignInNeeded) {
    Health("Open Pylon to sign in", emptyMap())
} catch (e: Exception) {
    Health("Not reachable", emptyMap())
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
            if (settings.watch && fresh.isNotEmpty()) tell(server, fresh.values.toList())
            // an unreachable server says nothing about what was told before
            if (health.line != "Not reachable") seen.edit().putStringSet(server.id, health.troubles.keys.toSet()).apply()
            server.name to health
        }
        Status.show(app, lines)
    }

    private fun tell(server: Server, troubles: List<String>) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Failures", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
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
