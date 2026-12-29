package de.firemay.picommand.terminal

import de.firemay.picommand.i18n.tr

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
import de.firemay.picommand.ssh.Tunnels
import de.firemay.picommand.data.Device
import de.firemay.picommand.demo.DemoPi
import de.firemay.picommand.demo.DemoShell
import de.firemay.picommand.ssh.HostKeyChangedException
import de.firemay.picommand.ssh.SshClient
import de.firemay.picommand.ssh.friendlyError
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Eine Terminal-Sitzung, die unabhängig vom Bildschirm weiterläuft.
 * Sie nutzt eine eigene SSH-Verbindung und einen vollwertigen Terminal-Emulator.
 * Mit tmux-Option verbindet sie sich nach Abbrüchen automatisch neu.
 */
class TerminalSession(val device: Device) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var client: SshClient? = null
    @Volatile private var channel: ChannelShell? = null
    @Volatile private var out: OutputStream? = null
    private val outbox = Channel<Pair<OutputStream, String>>(Channel.UNLIMITED)
    @Volatile private var userClosed = false
    @Volatile private var cols = 80
    @Volatile private var rows = 24

    /** Nur im Demomodus: antwortet an Stelle eines echten Pi */
    private val demo = if (DemoPi.isDemo(device)) DemoShell { info(it) } else null

    val emulator = TerminalEmulator(cols, rows) { reply -> if (demo == null) send(reply) }

    /** Zählt bei jeder Änderung hoch – der Bildschirm zeichnet dann neu */
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected
    private val _closed = MutableStateFlow(false)
    val closed: StateFlow<Boolean> = _closed
    private val _status = MutableStateFlow<String?>(tr("Verbinde mit ${device.host} …"))
    val status: StateFlow<String?> = _status

    val history = mutableStateListOf<String>()
    val startedAt = System.currentTimeMillis()

    fun start() {
        scope.launch { writeLoop() }
        scope.launch {
            var attempt = 0
            while (!userClosed) {
                val stop = connectOnce()
                if (userClosed || stop || !device.useTmux) break
                attempt++
                if (attempt > 40) break
                _status.value = tr("Verbindung verloren – verbinde neu (Versuch $attempt) …")
                delay(minOf(30_000L, 3_000L * attempt))
            }
            _connected.value = false
            _closed.value = true
            _status.value = null
            outbox.close()
            TerminalSessions.changed()
        }
    }

    private fun info(msg: String) {
        emulator.feed(msg)
        _version.value = _version.value + 1
    }

    /** Eine Verbindung aufbauen und lesen, bis sie endet. true = nicht erneut verbinden. */
    private suspend fun connectOnce(): Boolean {
        demo?.let {
            _connected.value = true
            _status.value = null
            it.start()
            kotlinx.coroutines.awaitCancellation()
        }
        val c = SshClient(device)
        client = c
        try {
            val ch = c.openShell(cols, rows)
            val input = ch.inputStream
            out = ch.outputStream
            ch.connect(10_000)
            channel = ch
            _connected.value = true
            _status.value = null
            if (device.useTmux) {
                send("command -v tmux >/dev/null 2>&1 && exec tmux new-session -A -s picommand || " +
                        "echo 'Hinweis: tmux ist nicht installiert – sudo apt install tmux'\r")
            }
            // Reader dekodiert UTF-8 korrekt, auch wenn Zeichen über zwei Pakete verteilt sind
            val reader = InputStreamReader(input, Charsets.UTF_8)
            val buf = CharArray(8192)
            while (scope.isActive) {
                val n = reader.read(buf)
                if (n < 0) break
                emulator.feed(String(buf, 0, n))
                _version.value = _version.value + 1
            }
            _connected.value = false
            if (userClosed) return true
            return if (ch.exitStatus >= 0) {
                info(tr("\r\n[Sitzung beendet]\r\n")); true
            } else {
                info("\r\n[Verbindung getrennt]\r\n"); false
            }
        } catch (e: Exception) {
            _connected.value = false
            if (userClosed) return true
            info("\r\n[Fehler] " + friendlyError(e).replace("\n", "\r\n") + "\r\n")
            // Bei Anmelde- oder Schlüsselproblemen nicht endlos neu versuchen
            val msg = e.message ?: ""
            return e is HostKeyChangedException || e is de.firemay.picommand.ssh.HostKeyNotConfirmedException || msg.contains("Auth", true)
        } finally {
            channel = null
            out = null
            runCatching { c.disconnect() }
        }
    }

    fun send(text: String) {
        demo?.let { it.input(text); return }
        outbox.trySend((out ?: return) to text)
    }

    /**
     * Schickt alle Eingaben nacheinander ab. Mehrere gleichzeitige Schreibvorgänge auf derselben Verbindung
     * könnten Zeichen verlieren, vertauschen oder die Verbindung abreißen lassen.
     */
    private suspend fun writeLoop() {
        for ((o, text) in outbox) runCatching {
            o.write(text.toByteArray(Charsets.UTF_8))
            o.flush()
        }
    }

    /** Terminalgröße anpassen (z. B. Drehen, Tastatur ein/aus) */
    fun resize(newCols: Int, newRows: Int) {
        if (newCols == cols && newRows == rows) return
        cols = newCols
        rows = newRows
        emulator.resize(newCols, newRows)
        _version.value = _version.value + 1
        val ch = channel ?: return
        scope.launch { runCatching { ch.setPtySize(newCols, newRows, newCols * 8, newRows * 16) } }
    }

    fun clear() {
        emulator.clearAll()
        _version.value = _version.value + 1
        if (!emulator.useAlt) send("\u000c")
    }

    fun close() {
        userClosed = true
        _closed.value = true
        _connected.value = false
        runCatching { channel?.disconnect() }
        runCatching { client?.disconnect() }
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
        changed(startService = !DemoPi.isDemo(device))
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
        // Die Demo hat keine Verbindung, die im Hintergrund gehalten werden muss
        if (list.all { DemoPi.isDemo(it.device) } && Tunnels.active.value.isEmpty()) {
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
            Tunnels.closeAll()
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP_ONE) {
            intent.getStringExtra(EXTRA_DEVICE_ID)?.let { TerminalSessions.close(it) }
            if (TerminalSessions.active.value.isEmpty() && Tunnels.active.value.isEmpty()) stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        if (TerminalSessions.active.value.isEmpty() && Tunnels.active.value.isEmpty()) stopSelf()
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
                    NotificationChannel(CHANNEL_ID, tr("Terminal-Sitzungen"), NotificationManager.IMPORTANCE_LOW).apply {
                        description = tr("Zeigt an, dass SSH-Terminals im Hintergrund weiterlaufen")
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
            val tunnels = Tunnels.active.value
            val oldest = (list.map { it.startedAt } + tunnels.map { it.startedAt }).minOrNull() ?: System.currentTimeMillis()
            val title = when {
                list.isEmpty() && tunnels.size == 1 -> tr("Web-Tunnel offen: ${tunnels[0].link.name.ifBlank { tunnels[0].device.displayName }}")
                list.isEmpty() -> tr("${tunnels.size} Web-Tunnel offen")
                list.size == 1 -> tr("Terminal läuft: ${list[0].device.displayName}")
                else -> tr("${list.size} Terminals laufen")
            }
            val text = buildList {
                if (names.isNotEmpty()) add(names)
                if (list.isNotEmpty() && tunnels.isNotEmpty()) add(tr("${tunnels.size} Web-Tunnel"))
                if (list.isEmpty()) tunnels.forEach { add("127.0.0.1:${it.localPort} → ${it.device.displayName}") }
            }.joinToString(" · ")
            val b = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_terminal)
                .setContentTitle(title)
                .setContentText(text.ifEmpty { tr("Keine Sitzung") } + tr(" · Tippen zum Öffnen"))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setWhen(oldest)
                .setUsesChronometer(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(open)
            if (list.size == 1 && tunnels.isEmpty()) {
                val one = PendingIntent.getService(
                    context, 12,
                    Intent(context, TerminalService::class.java).setAction(ACTION_STOP_ONE)
                        .putExtra(EXTRA_DEVICE_ID, list[0].device.id),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                b.addAction(R.drawable.ic_stat_terminal, tr("Terminal schließen"), one)
            } else {
                b.addAction(R.drawable.ic_stat_terminal, if (list.isEmpty() && tunnels.size == 1) tr("Tunnel schließen") else tr("Alle schließen"), stop)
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
