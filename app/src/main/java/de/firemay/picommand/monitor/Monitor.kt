package de.firemay.picommand.monitor

import de.firemay.picommand.i18n.tr

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import de.firemay.picommand.MainActivity
import de.firemay.picommand.R
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStatus
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.data.StatusStore
import de.firemay.picommand.ssh.Scripts
import de.firemay.picommand.ssh.SshClient
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.isReachable
import de.firemay.picommand.widget.StatusWidget
import de.firemay.picommand.update.Updater
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.TimeUnit

object Monitor {
    private const val CHANNEL_ID = "pi_alerts"
    private const val PERIODIC = "pi-monitor"
    private const val ONCE = "pi-monitor-now"

    fun initAll(context: Context) {
        DeviceStore.init(context)
        Scripts.init(context)
        AppSettings.init(context)
        StatusStore.init(context)
    }

    /** Plant die regelmäßige Prüfung ein oder aus – je nach Einstellung. */
    fun schedule(context: Context) {
        initAll(context)
        val wm = WorkManager.getInstance(context)
        // Läuft auch ohne Überwachung, wenn Meldungen vom Pi abgerufen werden sollen
        if (AppSettings.monitorEnabled || DeviceStore.devices.value.any { it.ntfyTopic.isNotBlank() }) {
            val interval = if (AppSettings.monitorEnabled) AppSettings.intervalMin.toLong() else 15L
            val req = PeriodicWorkRequestBuilder<MonitorWorker>(interval, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)
        } else {
            wm.cancelUniqueWork(PERIODIC)
        }
    }

    /** Sofort einmal prüfen (z. B. Widget-Aktualisieren-Knopf). */
    fun checkNow(context: Context) {
        val req = OneTimeWorkRequestBuilder<MonitorWorker>()
            .setInputData(workDataOf("manual" to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, req)
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, tr("Pi-Warnungen"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = tr("Offline, Temperatur, Speicher und Unterspannung")
                    }
                )
            }
        }
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    fun notify(context: Context, device: Device, kind: String, title: String, text: String) {
        runCatching { AlertLog.add(context, AlertEntry(System.currentTimeMillis(), device.id, device.displayName, kind, title, text)) }
        if (!canNotify(context)) return
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify((device.id + kind).hashCode(), n)
        } catch (e: SecurityException) {
            // Berechtigung entzogen
        }
    }

    fun notifyUpdate(context: Context, title: String) {
        if (!canNotify(context)) return
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(context, 5, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(tr("PiCommand-Update verfügbar"))
            .setContentText(tr("$title – zum Installieren tippen"))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(9001, n)
        } catch (e: SecurityException) {
        }
    }

    /** Misst den Zustand eines Geräts. */
    suspend fun measure(device: Device): DeviceStatus {
        if (!isReachable(device, 3000)) return DeviceStatus(online = false)
        val client = SshClient(device)
        return try {
            val r = withTimeoutOrNull(25_000) { client.script("status.sh", timeoutMs = 20_000) }
                ?: return DeviceStatus(online = true, error = tr("Zeitüberschreitung"))
            val line = r.out.lines().firstOrNull { it.startsWith("STATUS|") }
                ?: return DeviceStatus(online = true, error = r.text.take(200))
            val p = line.split("|")
            DeviceStatus(
                online = true,
                temp = p.getOrNull(1)?.toDoubleOrNull()?.div(1000.0)?.takeIf { it > 0 },
                disk = p.getOrNull(2)?.trim()?.toIntOrNull(),
                throttled = p.getOrNull(3)?.trim()?.removePrefix("0x")?.toLongOrNull(16) ?: 0,
                cpu = p.getOrNull(4)?.trim()?.toIntOrNull(),
                mem = p.getOrNull(5)?.trim()?.toIntOrNull(),
                uptime = p.getOrNull(6)?.trim()?.toLongOrNull()
            )
        } catch (e: Exception) {
            DeviceStatus(online = true, error = friendlyError(e))
        } finally {
            client.disconnect()
        }
    }

    /** Vergleicht alten und neuen Zustand und benachrichtigt nur bei Änderungen. */
    fun evaluate(context: Context, d: Device, old: DeviceStatus?, now: DeviceStatus) {
        val name = d.displayName
        val tLimit = AppSettings.tempLimit
        val dLimit = AppSettings.diskLimit
        if (old != null && old.online && !now.online) {
            notify(context, d, "offline", tr("$name ist offline"), tr("${d.host} ist nicht mehr erreichbar."))
        }
        if (old != null && !old.online && now.online && AppSettings.notifyBackOnline) {
            notify(context, d, "offline", tr("$name ist wieder online"), tr("${d.host} ist wieder erreichbar."))
        }
        val t = now.temp
        if (t != null && t >= tLimit && (old?.temp ?: 0.0) < tLimit) {
            notify(context, d, "temp", tr("$name ist zu heiß"),
                String.format(Locale.GERMANY, tr("Temperatur %.1f °C (Grenze %d °C)."), t, tLimit))
        }
        val disk = now.disk
        if (disk != null && disk >= dLimit && (old?.disk ?: 0) < dLimit) {
            notify(context, d, "disk", tr("Speicher von $name fast voll"), tr("SD-Karte/Speicher zu $disk % belegt."))
        }
        val underNow = now.throttled and 0x1L != 0L
        val underNew = (now.throttled and 0x10000L != 0L) && (old?.throttled ?: 0L) and 0x10000L == 0L
        if (underNow || underNew) {
            val wasNow = old != null && old.throttled and 0x1L != 0L
            if (!wasNow || underNew) {
                notify(context, d, "volt", tr("Unterspannung bei $name"),
                    if (underNow) tr("Das Netzteil liefert gerade zu wenig Spannung. Besseres Netzteil/Kabel verwenden.")
                    else tr("Seit dem letzten Start ist Unterspannung aufgetreten."))
            }
        }
    }
}

class MonitorWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        Monitor.initAll(ctx)
        val manual = inputData.getBoolean("manual", false)
        val devices = if (!AppSettings.monitorEnabled && !manual) emptyList()
                      else DeviceStore.devices.value.filter { it.monitor || manual }
        coroutineScope {
            devices.map { d ->
                async {
                    val old = StatusStore.get(d.id)
                    val now = Monitor.measure(d)
                    StatusStore.put(d.id, now)
                    if (AppSettings.monitorEnabled && d.monitor) Monitor.evaluate(ctx, d, old, now)
                }
            }.awaitAll()
        }
        StatusWidget.updateAll(ctx)
        runCatching { PiMessages.poll(ctx) }
        checkUpdateInBackground(ctx)
        return Result.success()
    }

    private suspend fun checkUpdateInBackground(ctx: Context) {
        if (de.firemay.picommand.BuildConfig.PLAY || !AppSettings.autoUpdateCheck) return
        val now = System.currentTimeMillis()
        if (now - AppSettings.lastUpdateCheck < 12 * 3600_000L) return
        val result = runCatching { Updater.checkForUpdate(ctx) }
        if (result.isFailure) return  // kein Netz / GitHub-Limit: beim nächsten Lauf erneut versuchen
        val info = result.getOrNull()
        AppSettings.lastUpdateCheck = now
        if (info != null && info.build != AppSettings.notifiedBuild && info.build != AppSettings.skippedBuild) {
            AppSettings.notifiedBuild = info.build
            Monitor.notifyUpdate(ctx, info.title)
        }
    }
}
