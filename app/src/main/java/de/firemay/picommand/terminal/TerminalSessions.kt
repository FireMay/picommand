package de.firemay.picommand.terminal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jcraft.jsch.ChannelShell
import de.firemay.picommand.MainActivity
import de.firemay.picommand.R
import de.firemay.picommand.data.Device
import de.firemay.picommand.screens.TerminalBuffer
import de.firemay.picommand.ssh.SshClient
import de.firemay.picommand.ssh.friendlyError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Eine Terminal-Sitzung, die unabhängig vom Bildschirm weiterläuft.
 * Sie nutzt eine eigene SSH-Verbindung, damit andere Funktionen sie nicht beeinflussen.
 */
class TerminalSession(val device: Device) {
    private val buffer = TerminalBuffer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = SshClient(device)
    private var channel: ChannelShell? = null
    @Volatile private var out: OutputStream? = null

    private val _text = MutableStateFlow("Verbinde mit ${device.host} …\n")
    val text: StateFlow<String> = _text
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected
    private val _closed = MutableStateFlow(false)
    val closed: StateFlow<Boolean> = _closed

    val history = mutableListOf<String>()
    val startedAt = System.currentTimeMillis()

    fun start() {
        scope.launch {
            try {
                val ch = client.openShell(cols = 64, rows = 40)
                val input = ch.inputStream
                out = ch.outputStream
                ch.connect(10_000)
                channel = ch
                _connected.value = true
                // Reader dekodiert UTF-8 korrekt, auch wenn Zeichen über zwei Pakete verteilt sind
                val reader = InputStreamReader(input, Charsets.UTF_8)
                val buf = CharArray(8192)
                while (isActive) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    buffer.feed(String(buf, 0, n))
                    _text.value = buffer.text()
                }
                _text.value = buffer.text() + "\n\n[Verbindung beendet]"
            } catch (e: Exception) {
                if (!_closed.value) _text.value = buffer.text() + "\n[Fehler] " + friendlyError(e)
            }
            _connected.value = false
            _closed.value = true
            runCatching { client.disconnect() }
            TerminalSessions.changed()
        }
    }

    fun send(text: String) {
        val o = out ?: return
        scope.launch {
            runCatching {
                o.write(text.toByteArray(Charsets.UTF_8))
                o.flush()
            }
        }
    }

    fun clear() {
        buffer.clear()
        _text.value = ""
        send("\n")
    }

    fun close() {
        _closed.value = true
        _connected.value = false
        runCatching { channel?.disconnect() }
        runCatching { client.disconnect() }
        scope.cancel()
    }
}

object TerminalSessions {
    private val sessions = ConcurrentHashMap<String, TerminalSession>()
    private lateinit var appContext: Context

    /** Laufende (nicht beendete) Sitzungen – für Badges und die Benachrichtigung */
    val active = MutableStateFlow<List<TerminalSession>>(emptyList())

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun get(deviceId: String): TerminalSession? = sessions[deviceId]

    /** Vorhandene Sitzung zurückgeben oder eine neue starten. */
    fun getOrStart(device: Device): TerminalSession {
        val existing = sessions[device.id]
        if (existing != null && !existing.closed.value) return existing
        existing?.close()
        val s = TerminalSession(device)
        sessions[device.id] = s
        s.start()
        changed(startService = true)
        return s
    }

    fun close(deviceId: String) {
        sessions.remove(deviceId)?.close()
        changed()
    }

    fun closeAll() {
        sessions.values.forEach { it.close() }
        sessions.clear()
        changed()
    }

    internal fun changed(startService: Boolean = false) {
        val list = sessions.values.filter { !it.closed.value }
        active.value = list
        if (!::appContext.isInitialized) return
        if (list.isEmpty()) {
            appContext.stopService(Intent(appContext, TerminalService::class.java))
        } else if (startService) {
            runCatching {
                ContextCompat.startForegroundService(appContext, Intent(appContext, TerminalService::class.java))
            }
        } else {
            TerminalService.updateNotification(appContext)
        }
    }
}

/**
 * Vordergrund-Dienst: hält die App am Leben, solange Terminal-Sitzungen laufen,
 * damit Android sie im Hintergrund nicht beendet.
 */
class TerminalService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALL) {
            TerminalSessions.closeAll()
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP_ONE) {
            intent.getStringExtra(EXTRA_DEVICE_ID)?.let { TerminalSessions.close(it) }
            if (TerminalSessions.active.value.isEmpty()) stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (TerminalSessions.active.value.isEmpty()) stopSelf()
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL_ID = "terminal_sessions"
        private const val NOTIFICATION_ID = 4711
        const val ACTION_STOP_ALL = "de.firemay.picommand.TERMINAL_STOP_ALL"
        const val ACTION_STOP_ONE = "de.firemay.picommand.TERMINAL_STOP_ONE"
        const val EXTRA_DEVICE_ID = "deviceId"

        private fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Terminal-Sitzungen", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "Zeigt an, dass SSH-Terminals im Hintergrund weiterlaufen"
                    }
                )
            }
        }

        fun buildNotification(context: Context): Notification {
            ensureChannel(context)
            val list = TerminalSessions.active.value
            val names = list.joinToString(", ") { "${it.device.user}@${it.device.displayName}" }
            val open = PendingIntent.getActivity(
                context, 10,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val stop = PendingIntent.getService(
                context, 11,
                Intent(context, TerminalService::class.java).setAction(ACTION_STOP_ALL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val oldest = list.minOfOrNull { it.startedAt } ?: System.currentTimeMillis()
            val b = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_terminal)
                .setContentTitle(if (list.size == 1) "Terminal läuft: ${list[0].device.displayName}"
                                 else "${list.size} Terminals laufen")
                .setContentText(names.ifEmpty { "Keine Sitzung" } + " · Tippen zum Öffnen")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setWhen(oldest)
                .setUsesChronometer(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(open)
            if (list.size == 1) {
                val one = PendingIntent.getService(
                    context, 12,
                    Intent(context, TerminalService::class.java).setAction(ACTION_STOP_ONE)
                        .putExtra(EXTRA_DEVICE_ID, list[0].device.id),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                b.addAction(R.drawable.ic_stat_terminal, "Terminal schließen", one)
            } else {
                b.addAction(R.drawable.ic_stat_terminal, "Alle schließen", stop)
            }
            return b.build()
        }

        fun updateNotification(context: Context) {
            runCatching {
                context.getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, buildNotification(context))
            }
        }
    }
}
