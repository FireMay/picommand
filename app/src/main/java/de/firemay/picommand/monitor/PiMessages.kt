package de.firemay.picommand.monitor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.firemay.picommand.MainActivity
import de.firemay.picommand.R
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Holt Meldungen, die Pis per picommand-notify an ntfy geschickt haben, und zeigt sie an. */
object PiMessages {
    private const val CHANNEL_ID = "pi_messages"

    data class Message(val id: String, val time: Long, val title: String, val text: String, val priority: Int)

    fun newTopic(): String {
        val rnd = java.security.SecureRandom()
        return "pc-" + (1..22).map { "abcdefghijklmnopqrstuvwxyz0123456789"[rnd.nextInt(36)] }.joinToString("")
    }

    fun topicUrl(topic: String) = AppSettings.ntfyServer + "/" + topic

    /** Ruft neue Meldungen eines Geräts ab (ohne sie anzuzeigen). */
    suspend fun fetch(device: Device): List<Message> = withContext(Dispatchers.IO) {
        if (device.ntfyTopic.isBlank()) return@withContext emptyList()
        val since = AppSettings.ntfySince(device.id) ?: (System.currentTimeMillis() / 1000 - 3600).toString()
        val url = URL(topicUrl(device.ntfyTopic) + "/json?poll=1&since=" + URLEncoder.encode(since, "UTF-8"))
        val con = url.openConnection() as HttpURLConnection
        con.connectTimeout = 10_000
        con.readTimeout = 15_000
        con.setRequestProperty("User-Agent", "PiCommand")
        try {
            if (con.responseCode != 200) throw IllegalStateException("ntfy: HTTP ${con.responseCode}")
            val out = con.inputStream.bufferedReader(Charsets.UTF_8).readLines().mapNotNull { line ->
                val o = runCatching { JSONObject(line) }.getOrNull() ?: return@mapNotNull null
                if (o.optString("event") != "message") return@mapNotNull null
                Message(o.optString("id"), o.optLong("time"), o.optString("title"), o.optString("message"), o.optInt("priority", 3))
            }
            out.lastOrNull()?.let { AppSettings.setNtfySince(device.id, it.id) }
            out
        } finally {
            con.disconnect()
        }
    }

    /** Ruft alle Geräte ab und zeigt neue Meldungen als Benachrichtigung. Gibt die Anzahl zurück. */
    suspend fun poll(context: Context): Int {
        var count = 0
        for (d in DeviceStore.devices.value.filter { it.ntfyTopic.isNotBlank() }) {
            val msgs = runCatching { fetch(d) }.getOrDefault(emptyList())
            msgs.forEach { show(context, d, it) }
            count += msgs.size
        }
        return count
    }

    /** Merkt sich den aktuellen Zeitpunkt, damit alte Meldungen nicht nachträglich erscheinen. */
    fun resetSince(device: Device) = AppSettings.setNtfySince(device.id, (System.currentTimeMillis() / 1000).toString())

    private fun show(context: Context, device: Device, m: Message) {
        runCatching {
            AlertLog.add(context, AlertEntry(m.time * 1000, device.id, device.displayName, "message", m.title.ifBlank { device.displayName }, m.text))
        }
        if (!Monitor.canNotify(context)) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, tr("Meldungen vom Pi"), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = tr("Nachrichten, die deine Pis mit picommand-notify senden")
                }
            )
        }
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(context, 7, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(m.title.ifBlank { device.displayName })
            .setContentText(m.text)
            .setSubText(device.displayName)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.text))
            .setWhen(m.time * 1000)
            .setShowWhen(true)
            .setPriority(if (m.priority >= 4) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(m.id.hashCode(), n)
        } catch (e: SecurityException) {
        }
    }
}
