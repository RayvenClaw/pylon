package at.linuxio.pylon

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** The widget on the home screen: every server in two lines. */
class Status : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Watch.plan(context)
        Watch.now(context)
    }

    override fun onDisabled(context: Context) = Watch.plan(context)

    companion object {
        fun show(context: Context, servers: List<Pair<String, Health>>) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, Status::class.java))
            if (ids.isEmpty()) return
            val text = servers.joinToString("\n\n") { (name, health) ->
                val trouble = health.troubles.values.firstOrNull()?.let { "\n⚠ $it" + if (health.troubles.size > 1) " and ${health.troubles.size - 1} more" else "" }.orEmpty()
                "$name\n${health.line}$trouble"
            }.ifEmpty { "No server is set up" }
            val views = RemoteViews(context.packageName, R.layout.status)
            views.setTextViewText(R.id.status, text)
            views.setTextViewText(R.id.at, LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))
            views.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(ids, views)
        }
    }
}
