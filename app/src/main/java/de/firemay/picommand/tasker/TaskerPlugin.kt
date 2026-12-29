package de.firemay.picommand.tasker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.firemay.picommand.R
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.monitor.Monitor
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.WakeOnLan
import de.firemay.picommand.ssh.friendlyError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.Locale

/**
 * Tasker-/Locale-Plugin-Schnittstelle (funktioniert auch mit MacroDroid, Automate u. a.).
 * Konstanten nach der offiziellen Locale- bzw. TaskerPlugin-Spezifikation.
 */
object Plugin {
    const val EXTRA_BUNDLE = "com.twofortyfouram.locale.intent.extra.BUNDLE"
    const val EXTRA_BLURB = "com.twofortyfouram.locale.intent.extra.BLURB"
    private const val T = "net.dinglisch.android.tasker"
    const val EXTRA_RELEVANT_VARIABLES = "$T.RELEVANT_VARIABLES"
    const val KEY_VARIABLE_REPLACE = "$T.extras.VARIABLE_REPLACE_KEYS"
    const val EXTRA_REQUESTED_TIMEOUT = "$T.extras.REQUESTED_TIMEOUT"
    const val EXTRA_COMPLETION_INTENT = "$T.extras.COMPLETION_INTENT"
    const val EXTRA_RESULT_CODE = "$T.extras.RESULT_CODE"
    const val EXTRA_VARIABLES = "$T.extras.VARIABLES"
    const val RESULT_OK = -1
    const val RESULT_FAILED = 2
    const val RESULT_PENDING = 3

    // eigene Schlüssel im Bundle
    const val K_DEVICE = "pc_device"
    const val K_ACTION = "pc_action"
    const val K_CMD = "pc_cmd"
    const val K_CMD_ID = "pc_cmd_id"
    const val K_SUDO = "pc_sudo"
    const val K_PIN = "pc_pin"
    const val K_STATE = "pc_state"
    const val K_TOKEN = "pc_token"

    val ACTIONS = listOf("run", "custom", "gpio", "reboot", "shutdown", "wol", "status")

    fun actionLabel(a: String) = when (a) {
        "run" -> tr("Gespeicherten Befehl ausführen")
        "custom" -> tr("Eigenen Befehl ausführen")
        "gpio" -> tr("GPIO schalten")
        "reboot" -> tr("Neustart")
        "shutdown" -> tr("Herunterfahren")
        "wol" -> "Wake-on-LAN"
        else -> tr("Status abfragen")
    }
}

/** Empfängt „Aktion ausführen“ von Tasker. Die Arbeit selbst läuft im [TaskerWorker]. */
class TaskerFireReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.twofortyfouram.locale.intent.action.FIRE_SETTING") return
        Monitor.initAll(context)
        val b = intent.getBundleExtra(Plugin.EXTRA_BUNDLE) ?: return
        val completion = intent.getStringExtra(Plugin.EXTRA_COMPLETION_INTENT)
        val data = Data.Builder()
            .putString(Plugin.K_DEVICE, b.getString(Plugin.K_DEVICE))
            .putString(Plugin.K_ACTION, b.getString(Plugin.K_ACTION))
            .putString(Plugin.K_CMD, b.getString(Plugin.K_CMD))
            .putString(Plugin.K_CMD_ID, b.getString(Plugin.K_CMD_ID))
            .putBoolean(Plugin.K_SUDO, b.getBoolean(Plugin.K_SUDO))
            .putInt(Plugin.K_PIN, b.getInt(Plugin.K_PIN, -1))
            .putString(Plugin.K_STATE, b.getString(Plugin.K_STATE))
            .putString(Plugin.K_TOKEN, b.getString(Plugin.K_TOKEN))
            .putString("completion", completion)
            .build()
        WorkManager.getInstance(context).enqueue(
            OneTimeWorkRequestBuilder<TaskerWorker>()
                .setInputData(data)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
        )
        // Tasker wartet auf unser Ergebnis
        if (completion != null && isOrderedBroadcast) resultCode = Plugin.RESULT_PENDING
    }
}

class TaskerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel("tasker") == null) {
            nm.createNotificationChannel(NotificationChannel("tasker", tr("Externe Steuerung"), NotificationManager.IMPORTANCE_MIN))
        }
        val n = NotificationCompat.Builder(applicationContext, "tasker")
            .setSmallIcon(R.drawable.ic_stat_terminal)
            .setContentTitle(tr("PiCommand führt eine Aktion aus …"))
            .setOngoing(true)
            .build()
        return ForegroundInfo(4711, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
    }

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        Monitor.initAll(ctx)
        val vars = Bundle()
        var ok = false
        try {
            if (!AppSettings.externalControl) throw SecurityException(tr("Externe Steuerung ist in PiCommand ausgeschaltet."))
            if (inputData.getString(Plugin.K_TOKEN) != AppSettings.externalSecret)
                throw SecurityException(tr("Ungültiger Auftrag – bitte die Aktion in Tasker neu anlegen."))
            val device = DeviceStore.devices.value.firstOrNull { it.id == inputData.getString(Plugin.K_DEVICE) }
                ?: throw IllegalArgumentException(tr("Gerät nicht gefunden"))
            withTimeout(55_000) { execute(device, vars) }
            ok = (vars.getString("%pc_exit") ?: "0") == "0"
        } catch (e: Exception) {
            val msg = if (e is SecurityException || e is IllegalArgumentException) e.message ?: "?" else friendlyError(e)
            vars.putString("%pc_error", msg)
            vars.putString("%errmsg", msg)
        }
        inputData.getString("completion")?.let { uri ->
            runCatching {
                val i = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME)
                i.putExtra(Plugin.EXTRA_RESULT_CODE, if (ok) Plugin.RESULT_OK else Plugin.RESULT_FAILED)
                i.putExtra(Plugin.EXTRA_VARIABLES, vars)
                ctx.sendBroadcast(i)
            }
        }
        return Result.success()
    }

    private suspend fun execute(device: Device, vars: Bundle) {
        val client = SshManager.get(device)
        fun put(r: de.firemay.picommand.ssh.ExecResult) {
            vars.putString("%pc_output", r.out.trimEnd())
            vars.putString("%pc_exit", r.code.toString())
            if (r.err.isNotBlank()) vars.putString("%pc_error", r.err.trim())
        }
        when (inputData.getString(Plugin.K_ACTION)) {
            "run" -> {
                val c = device.commands.firstOrNull { it.id == inputData.getString(Plugin.K_CMD_ID) }
                    ?: throw IllegalArgumentException(tr("Befehl nicht gefunden"))
                put(client.exec(if (c.sudo) client.sudo(c.command) else c.command, 50_000))
            }
            "custom" -> {
                val cmd = inputData.getString(Plugin.K_CMD).orEmpty()
                if (cmd.isBlank()) throw IllegalArgumentException(tr("Kein Befehl angegeben"))
                put(client.exec(if (inputData.getBoolean(Plugin.K_SUDO, false)) client.sudo(cmd) else cmd, 50_000))
            }
            "gpio" -> {
                val pin = inputData.getInt(Plugin.K_PIN, -1)
                if (pin !in 0..27) throw IllegalArgumentException(tr("Ungültiger GPIO"))
                val level = if (inputData.getString(Plugin.K_STATE) == "off") "dl" else "dh"
                val cmd = "if command -v pinctrl >/dev/null; then pinctrl set $pin op $level; else raspi-gpio set $pin op $level; fi"
                var r = client.exec(cmd, 15_000)
                if (!r.ok) r = client.exec(client.sudo(cmd), 15_000)
                put(r)
            }
            "reboot", "shutdown" -> {
                val what = if (inputData.getString(Plugin.K_ACTION) == "reboot") "reboot" else "poweroff"
                put(client.exec(client.sudo("nohup sh -c 'sleep 1; $what' >/dev/null 2>&1 &"), 15_000))
                SshManager.disconnect(device.id)
            }
            "wol" -> {
                if (device.mac.isBlank()) throw IllegalArgumentException(tr("Keine MAC-Adresse hinterlegt"))
                withContext(Dispatchers.IO) { WakeOnLan.send(device.mac) }
                vars.putString("%pc_exit", "0")
            }
            else -> {
                val s = Monitor.measure(device)
                vars.putString("%pc_online", if (s.online) "1" else "0")
                s.temp?.let { vars.putString("%pc_temp", String.format(Locale.ROOT, "%.1f", it)) }
                s.cpu?.let { vars.putString("%pc_cpu", it.toString()) }
                s.mem?.let { vars.putString("%pc_mem", it.toString()) }
                s.disk?.let { vars.putString("%pc_disk", it.toString()) }
                vars.putString("%pc_exit", if (s.online) "0" else "1")
                if (!s.online) vars.putString("%pc_error", s.error ?: tr("nicht erreichbar"))
            }
        }
    }
}
