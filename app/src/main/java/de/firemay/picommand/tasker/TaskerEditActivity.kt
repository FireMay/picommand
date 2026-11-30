package de.firemay.picommand.tasker

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.monitor.Monitor
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.PiTheme

/** Wird von Tasker geöffnet, um eine PiCommand-Aktion einzurichten. */
class TaskerEditActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Monitor.initAll(this)
        val old = intent.getBundleExtra(Plugin.EXTRA_BUNDLE)
        setContent { PiTheme { Editor(old) } }
    }

    @Composable
    private fun Editor(old: Bundle?) {
        val devices = DeviceStore.devices.value
        var enabled by remember { mutableStateOf(AppSettings.externalControl) }
        var deviceId by remember { mutableStateOf(old?.getString(Plugin.K_DEVICE)?.takeIf { id -> devices.any { it.id == id } } ?: devices.firstOrNull()?.id) }
        var action by remember { mutableStateOf(old?.getString(Plugin.K_ACTION) ?: "run") }
        var cmdId by remember { mutableStateOf(old?.getString(Plugin.K_CMD_ID)) }
        var cmd by remember { mutableStateOf(old?.getString(Plugin.K_CMD).orEmpty()) }
        var sudo by remember { mutableStateOf(old?.getBoolean(Plugin.K_SUDO) ?: false) }
        var pin by remember { mutableStateOf(old?.getInt(Plugin.K_PIN, 17)?.takeIf { it >= 0 }?.toString() ?: "17") }
        var state by remember { mutableStateOf(old?.getString(Plugin.K_STATE) ?: "on") }
        val device = devices.firstOrNull { it.id == deviceId }

        val valid = enabled && device != null && when (action) {
            "run" -> device.commands.any { it.id == cmdId }
            "custom" -> cmd.isNotBlank()
            "gpio" -> (pin.toIntOrNull() ?: -1) in 0..27
            "wol" -> device.mac.isNotBlank()
            else -> true
        }

        fun save() {
            val d = device ?: return
            val b = Bundle().apply {
                putString(Plugin.K_DEVICE, d.id)
                putString(Plugin.K_ACTION, action)
                putString(Plugin.K_CMD_ID, cmdId)
                putString(Plugin.K_CMD, cmd)
                putBoolean(Plugin.K_SUDO, sudo)
                putInt(Plugin.K_PIN, pin.toIntOrNull() ?: -1)
                putString(Plugin.K_STATE, state)
                putString(Plugin.K_TOKEN, AppSettings.externalSecret)
                // Tasker ersetzt Variablen (z. B. %DATE) in diesem Feld
                putString(Plugin.KEY_VARIABLE_REPLACE, Plugin.K_CMD)
            }
            val blurb = d.displayName + ": " + when (action) {
                "run" -> d.commands.firstOrNull { it.id == cmdId }?.name ?: "?"
                "custom" -> cmd
                "gpio" -> "GPIO $pin " + if (state == "on") tr("an") else tr("aus")
                else -> Plugin.actionLabel(action)
            }
            val vars = mutableListOf(
                "%pc_output\n" + tr("Ausgabe") + "\n" + tr("Ausgabe des Befehls"),
                "%pc_exit\n" + tr("Rückgabewert") + "\n" + tr("0 = erfolgreich"),
                "%pc_error\n" + tr("Fehler") + "\n" + tr("Fehlermeldung, falls etwas schiefging")
            )
            if (action == "status") vars += listOf(
                "%pc_online\nOnline\n1 = " + tr("erreichbar"),
                "%pc_temp\n" + tr("Temperatur") + "\n°C",
                "%pc_cpu\nCPU\n%",
                "%pc_mem\nRAM\n%",
                "%pc_disk\n" + tr("Speicher") + "\n%"
            )
            val result = Intent()
                .putExtra(Plugin.EXTRA_BUNDLE, b)
                .putExtra(Plugin.EXTRA_BLURB, blurb.take(120))
                .putExtra(Plugin.EXTRA_RELEVANT_VARIABLES, vars.toTypedArray())
                .putExtra(Plugin.EXTRA_REQUESTED_TIMEOUT, 60_000)
            setResult(Activity.RESULT_OK, result)
            finish()
        }

        PiScaffold(title = tr("PiCommand-Aktion"), subtitle = "Tasker", onBack = { setResult(Activity.RESULT_CANCELED); finish() }) { pad ->
            Column(
                Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Externe Steuerung erlauben"))
                            Text(tr("Ohne diese Freigabe führt PiCommand keine Aufträge von anderen Apps aus."),
                                color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(enabled, { enabled = it; AppSettings.externalControl = it })
                    }
                }
                if (devices.isEmpty()) {
                    Text(tr("Lege zuerst ein Gerät in PiCommand an."), color = Amber)
                    return@Column
                }
                Text(tr("Gerät"), style = MaterialTheme.typography.titleSmall)
                devices.forEach { d ->
                    Row(Modifier.fillMaxWidth().clickable { deviceId = d.id }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(deviceId == d.id, { deviceId = d.id })
                        Text(d.displayName)
                    }
                }
                Text(tr("Aktion"), style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Plugin.ACTIONS.forEach { a -> FilterChip(action == a, { action = a }, { Text(Plugin.actionLabel(a)) }) }
                }
                when (action) {
                    "run" -> {
                        if (device == null || device.commands.isEmpty()) {
                            Text(tr("Für dieses Gerät sind noch keine Befehle gespeichert."), color = Amber)
                        } else device.commands.forEach { c ->
                            Row(Modifier.fillMaxWidth().clickable { cmdId = c.id }, verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(cmdId == c.id, { cmdId = c.id })
                                Column {
                                    Text(c.name.ifBlank { c.command })
                                    Text(c.command, color = Muted, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                    "custom" -> {
                        OutlinedTextField(cmd, { cmd = it }, label = { Text(tr("Befehl")) }, modifier = Modifier.fillMaxWidth(),
                            supportingText = { Text(tr("Tasker-Variablen wie %DATE sind erlaubt.")) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                        Row(Modifier.clickable { sudo = !sudo }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(sudo, { sudo = it }); Text(tr("Mit sudo (Administratorrechte)"))
                        }
                    }
                    "gpio" -> {
                        OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(2) }, label = { Text(tr("GPIO-Nummer (BCM)")) },
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(state == "on", { state = "on" }, { Text(tr("Einschalten")) })
                            FilterChip(state == "off", { state = "off" }, { Text(tr("Ausschalten")) })
                        }
                    }
                    "wol" -> if (device?.mac.isNullOrBlank()) Text(tr("Für dieses Gerät ist keine MAC-Adresse hinterlegt."), color = Amber)
                    "status" -> Text(tr("Liefert Temperatur, CPU, RAM und Speicher als Tasker-Variablen."), color = Muted,
                        style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    tr("Ergebnis in Tasker: %pc_output (Ausgabe), %pc_exit (0 = OK), %pc_error."),
                    color = Muted, style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = valid, onClick = { save() }) { Text(tr("Speichern")) }
                    TextButton(onClick = { setResult(Activity.RESULT_CANCELED); finish() }) { Text(tr("Abbrechen")) }
                }
            }
        }
    }
}
