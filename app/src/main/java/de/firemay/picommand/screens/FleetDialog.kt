package de.firemay.picommand.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch

private data class Preset(val key: String, val label: String, val cmd: String, val sudo: Boolean, val needsApt: Boolean = false)

/** Ergebnis je Gerät: null = läuft, sonst (ok, Ausgabe) */
private typealias FleetResult = Pair<Boolean, String>?

/** Einen Befehl auf mehreren Pis gleichzeitig ausführen (Flotte). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FleetDialog(onDismiss: () -> Unit) {
    val devices by DeviceStore.devices.collectAsState()
    val scope = rememberCoroutineScope()
    val presets = remember {
        listOf(
            Preset("upgrade", tr("Alle aktualisieren"), "export DEBIAN_FRONTEND=noninteractive; apt-get update -qq && apt-get -y -o Dpkg::Options::=--force-confold upgrade && echo; " +
                "[ -f /var/run/reboot-required ] && echo '⚠ Neustart nötig' || echo 'Fertig.'", true, needsApt = true),
            Preset("status", tr("Kurzstatus"), "export LC_ALL=C; echo \"\$(hostname): up \$(uptime -p | sed 's/up //'), \" \"\$((\$(cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null || echo 0)/1000)) °C, \" " +
                "\"Disk \$(df -P / | awk 'NR==2{print \$5}'), RAM frei \$(awk '/MemAvailable/{a=\$2}/MemTotal/{t=\$2}END{printf \"%d%%\",a*100/t}' /proc/meminfo)\"", false),
            Preset("cleanup", tr("Aufräumen"), "apt-get clean; apt-get -y autoremove --purge; journalctl --vacuum-size=100M; df -h / | tail -1", true, needsApt = true),
            Preset("reboot", tr("Neustart"), "nohup sh -c 'sleep 2; reboot' >/dev/null 2>&1 & echo 'Neustart …'", true),
            Preset("custom", tr("Eigener Befehl"), "", false)
        )
    }
    var preset by remember { mutableStateOf(presets.first()) }
    var custom by remember { mutableStateOf("") }
    var customSudo by remember { mutableStateOf(false) }
    val selected = remember { mutableStateMapOf<String, Boolean>().apply { devices.forEach { put(it.id, true) } } }
    val results = remember { mutableStateMapOf<String, FleetResult>() }
    var started by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf<String?>(null) }
    val runningCount = results.values.count { it == null }

    fun start() {
        started = true
        results.clear()
        val targets = devices.filter { selected[it.id] == true }
        targets.forEach { results[it.id] = null }
        scope.launch {
            targets.map { d ->
                async {
                    results[d.id] = try {
                        if (preset.needsApt && d.isLibreElec) false to tr("Auf LibreELEC nicht möglich.")
                        else {
                            val client = SshManager.get(d)
                            val cmd = if (preset.key == "custom") custom else preset.cmd
                            val sudo = if (preset.key == "custom") customSudo else preset.sudo
                            val r = client.exec(if (sudo) client.sudo(cmd) else cmd, 30 * 60_000)
                            r.ok to r.text.ifBlank { tr("Erledigt.") }
                        }
                    } catch (e: Exception) { false to friendlyError(e) }
                }
            }.awaitAll()
        }
    }

    AlertDialog(
        onDismissRequest = { if (runningCount == 0) onDismiss() },
        title = { Text(tr("Mehrere Pis gleichzeitig")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!started) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        presets.forEach { p -> FilterChip(selected = preset == p, onClick = { preset = p }, label = { Text(p.label) }) }
                    }
                    if (preset.key == "custom") {
                        OutlinedTextField(custom, { custom = it }, Modifier.fillMaxWidth(), label = { Text(tr("Befehl")) }, singleLine = false)
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(customSudo, { customSudo = it }); Text(tr("Mit Admin-Rechten (sudo)")) }
                    }
                    Text(tr("Auf diesen Geräten:"), style = MaterialTheme.typography.labelMedium, color = Muted)
                    devices.forEach { d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(selected[d.id] == true, { selected[d.id] = it })
                            Text(d.displayName)
                        }
                    }
                } else {
                    Text(if (runningCount > 0) tr("Läuft auf $runningCount Gerät(en) …") else tr("Fertig."), color = Muted)
                    devices.filter { results.containsKey(it.id) }.forEach { d ->
                        val r = results[d.id]
                        Column(Modifier.fillMaxWidth().clickable { expanded = if (expanded == d.id) null else d.id }.padding(vertical = 4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                when {
                                    r == null -> CircularProgressIndicator(Modifier.padding(end = 8.dp).heightIn(max = 18.dp), strokeWidth = 2.dp)
                                    r.first -> Text("✓ ", color = PiGreen, fontWeight = FontWeight.Bold)
                                    else -> Text("✗ ", color = Danger, fontWeight = FontWeight.Bold)
                                }
                                Text(d.displayName, fontWeight = FontWeight.SemiBold)
                            }
                            if (r != null) {
                                val txt = if (expanded == d.id) r.second.takeLast(4000) else r.second.lines().lastOrNull { it.isNotBlank() }.orEmpty()
                                SelectionContainer { Text(txt, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Muted) }
                            }
                        }
                    }
                    Text(tr("Antippen zeigt die ganze Ausgabe."), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        },
        confirmButton = {
            if (!started) TextButton(
                enabled = selected.values.any { it } && (preset.key != "custom" || custom.isNotBlank()),
                onClick = { start() }) { Text(tr("Ausführen")) }
            else TextButton(enabled = runningCount == 0, onClick = onDismiss) { Text(tr("Schließen")) }
        },
        dismissButton = { if (!started) TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) } }
    )
}
