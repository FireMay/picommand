package de.firemay.picommand.widget

import de.firemay.picommand.i18n.tr

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import de.firemay.picommand.MainActivity
import de.firemay.picommand.R
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.data.StatusStore
import de.firemay.picommand.monitor.Monitor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StatusWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Monitor.initAll(context)
        render(context, manager, ids)
        Monitor.checkNow(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            Monitor.initAll(context)
            Monitor.checkNow(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "de.firemay.picommand.WIDGET_REFRESH"

        private val rowIds = intArrayOf(R.id.row0, R.id.row1, R.id.row2, R.id.row3)
        private val dotIds = intArrayOf(R.id.dot0, R.id.dot1, R.id.dot2, R.id.dot3)
        private val nameIds = intArrayOf(R.id.name0, R.id.name1, R.id.name2, R.id.name3)
        private val valueIds = intArrayOf(R.id.value0, R.id.value1, R.id.value2, R.id.value3)

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, StatusWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val devices = DeviceStore.devices.value
            val views = RemoteViews(context.packageName, R.layout.widget_status)

            views.setViewVisibility(R.id.empty, if (devices.isEmpty()) View.VISIBLE else View.GONE)
            var newest = 0L
            for (i in rowIds.indices) {
                val d = devices.getOrNull(i)
                if (d == null) {
                    views.setViewVisibility(rowIds[i], View.GONE)
                    continue
                }
                val s = StatusStore.get(d.id)
                views.setViewVisibility(rowIds[i], View.VISIBLE)
                views.setTextViewText(nameIds[i], d.displayName)
                val color = when {
                    s == null -> 0xFF9AA0A6.toInt()
                    !s.online -> 0xFFFF5252.toInt()
                    s.error != null -> 0xFFFFB300.toInt()
                    (s.temp ?: 0.0) >= 75 -> 0xFFFFB300.toInt()
                    else -> 0xFF6CC24A.toInt()
                }
                views.setTextColor(dotIds[i], color)
                val value = when {
                    s == null -> "–"
                    !s.online -> "offline"
                    s.error != null -> tr("Fehler")
                    else -> listOfNotNull(
                        s.temp?.let { String.format(Locale.GERMANY, "%.0f °C", it) },
                        s.cpu?.let { tr("CPU $it %") }
                    ).joinToString(" · ").ifEmpty { "online" }
                }
                views.setTextViewText(valueIds[i], value)
                if (s != null && s.time > newest) newest = s.time
            }
            views.setTextViewText(
                R.id.updated,
                if (newest > 0) SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(newest)) else ""
            )

            val open = PendingIntent.getActivity(
                context, 1, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            val refresh = PendingIntent.getBroadcast(
                context, 2,
                Intent(context, StatusWidget::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.refresh, refresh)
            manager.updateAppWidget(ids, views)
        }
    }
}
