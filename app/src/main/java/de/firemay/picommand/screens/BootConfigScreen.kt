package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import android.widget.Toast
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ssh.writeFileCmd
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ein Schalter für eine Zeile in config.txt */
private data class BootToggle(val line: String, val title: String, val hint: String, val warn: Boolean = false)

private val TOGGLES = listOf(
    BootToggle("dtparam=i2c_arm=on", "I²C", tr("Für viele Sensoren und Displays (z. B. BME280, OLED)")),
    BootToggle("dtparam=spi=on", "SPI", tr("Für SPI-Displays, ADCs und manche Funkmodule")),
    BootToggle("enable_uart=1", tr("Serielle Schnittstelle (UART)"), tr("GPIO 14/15, z. B. für GPS- oder Zigbee-Module")),
    BootToggle("dtoverlay=w1-gpio", "1-Wire", tr("Für DS18B20-Temperatursensoren an GPIO 4")),
    BootToggle("dtparam=audio=on", "Audio", tr("Analoger Ton / HDMI-Ton")),
    BootToggle("camera_auto_detect=1", tr("Kamera automatisch erkennen"), tr("Für Raspberry-Pi-Kameramodule")),
    BootToggle("display_auto_detect=1", tr("Display automatisch erkennen"), tr("Für offizielle DSI-Displays")),
    BootToggle("dtoverlay=disable-bt", tr("Bluetooth abschalten"), tr("Spart Strom; gibt den vollwertigen UART frei")),
    BootToggle("dtoverlay=disable-wifi", tr("WLAN abschalten"), tr("Nur wenn der Pi per Kabel angebunden ist!"), warn = true),
    BootToggle("hdmi_force_hotplug=1", tr("HDMI immer aktiv"), tr("Bild auch, wenn der Monitor erst später eingeschaltet wird")),
    BootToggle("disable_splash=1", tr("Regenbogen-Startbild aus"), tr("Kein bunter Bildschirm beim Booten")),
    BootToggle("dtparam=act_led_trigger=none", tr("Grüne Aktivitäts-LED aus"), tr("Praktisch im Schlafzimmer")),
    BootToggle("dtparam=pwr_led_trigger=none", tr("Rote Power-LED aus"), tr("Nicht bei allen Modellen wirksam")),
    BootToggle("arm_boost=1", tr("Turbo (arm_boost)"), tr("Pi 4: höherer Takt, wenn die Kühlung reicht")),
)

private fun norm(l: String) = l.trim().replace(" ", "")

/** Prüft, ob eine Zeile aktiv (nicht auskommentiert) in der Datei steht. */
private fun isOn(text: String, line: String) = text.lines().any { norm(it) == norm(line) }

/** Schaltet eine Zeile ein oder aus – ändert so wenig wie möglich an der Datei. */
private fun setToggle(text: String, line: String, on: Boolean): String {
    val lines = text.lines().toMutableList()
    if (on) {
        if (isOn(text, line)) return text
        // Auskommentierte Variante wieder aktivieren
        val i = lines.indexOfFirst { norm(it).trimStart('#') == norm(line) }
        if (i >= 0) {
            lines[i] = line
            return lines.joinToString("\n")
        }
        // Sonst ans Ende, im [all]-Abschnitt (ein Modell-Filter am Ende könnte sie sonst einschränken)
        while (lines.isNotEmpty() && lines.last().isBlank()) lines.removeAt(lines.size - 1)
        val lastSection = lines.lastOrNull { it.trim().startsWith("[") }?.trim()
        if (lastSection != null && lastSection != "[all]") lines.add("[all]")
        lines.add(line)
        return lines.joinToString("\n") + "\n"
    } else {
        return lines.joinToString("\n") { if (norm(it) == norm(line)) "#$it" else it }
    }
}

private fun getValue(text: String, key: String): String? =
    text.lines().lastOrNull { val t = it.trim(); !t.startsWith("#") && t.substringBefore('=').trim() == key }
        ?.substringAfter('=')?.trim()

private fun setValue(text: String, key: String, value: String?): String {
    val lines = text.lines().toMutableList()
    val idx = lines.indexOfLast { val t = it.trim(); !t.startsWith("#") && t.substringBefore('=').trim() == key }
    if (value == null) {
        if (idx >= 0) lines[idx] = "#" + lines[idx]
        return lines.joinToString("\n")
    }
    if (idx >= 0) {
        lines[idx] = "$key=$value"
        return lines.joinToString("\n")
    }
    return setToggle(text, "$key=$value", true)
}

@Composable
fun BootConfigScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var path by remember { mutableStateOf<String?>(null) }
    var original by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf<String?>(tr("Lade config.txt …")) }
    var error by remember { mutableStateOf<String?>(null) }
    var askReboot by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf<List<String>>(emptyList()) }
    var restore by remember { mutableStateOf(false) }

    suspend fun load() {
        val r = client.exec(
            "for f in /boot/firmware/config.txt /boot/config.txt /flash/config.txt; do [ -f \$f ] && ! grep -q 'moved to /boot/firmware' \$f && " +
                    "{ echo \"@@PATH@@\$f\"; cat \$f; break; }; done", 15_000
        )
        val first = r.out.lineSequence().firstOrNull { it.startsWith("@@PATH@@") }
            ?: throw IllegalStateException(tr("config.txt nicht gefunden – ist das ein Raspberry Pi mit Raspberry Pi OS?"))
        path = first.removePrefix("@@PATH@@")
        val content = r.out.substringAfter(first + "\n", "")
        original = content
        text = content
        backups = client.exec("ls -1t ${shQuote(path!!)}.picommand-* 2>/dev/null | head -10", 10_000).out
            .lines().filter { it.isNotBlank() }
    }

    LaunchedEffect(device.id) {
        try { load() } catch (e: Exception) { error = friendlyError(e) } finally { busy = null }
    }

    /** sudo-Befehl; unter LibreELEC wird /flash dafür kurz beschreibbar gemacht */
    fun writeSudo(p: String, cmd: String): String =
        if (p.startsWith("/flash/"))
            client.sudo("mount -o remount,rw /flash && { $cmd; }; rc=\$?; sync; mount -o remount,ro /flash; exit \$rc")
        else client.sudo(cmd)

    fun save() {
        val p = path ?: return
        busy = tr("Speichere …")
        error = null
        scope.launch {
            try {
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
                val content = if (text.endsWith("\n")) text else text + "\n"
                val r = client.exec(writeSudo(p,
                    (if (p.startsWith("/flash/")) "cp " else "cp -p ") + "${shQuote(p)} ${shQuote("$p.picommand-$stamp")} && " + writeFileCmd(p, content) + " && sync && echo '@@OK@@'"
                ), 30_000)
                if (!r.out.contains("@@OK@@")) throw IllegalStateException(r.text.ifBlank { tr("Speichern fehlgeschlagen") })
                // Nur die letzten 10 Sicherungen behalten
                client.exec(writeSudo(p, "ls -1t ${shQuote(p)}.picommand-* 2>/dev/null | tail -n +11 | xargs -r rm -f"), 15_000)
                load()
                askReboot = true
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                busy = null
            }
        }
    }

    val changed = text != original
    PiScaffold(
        title = "config.txt", subtitle = path ?: device.displayName, onBack = onBack,
        actions = {
            if (backups.isNotEmpty()) IconButton(onClick = { restore = true }) { Icon(Icons.Filled.Restore, tr("Sicherung wiederherstellen")) }
            IconButton(onClick = { save() }, enabled = changed && busy == null) { Icon(Icons.Filled.Save, tr("Speichern")) }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            TabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text(tr("Schalter")) })
                Tab(tab == 1, { tab = 1 }, text = { Text(tr("Datei bearbeiten")) })
            }
            busy?.let { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(it, color = Muted, modifier = Modifier.padding(16.dp, 4.dp)) }
            error?.let { Text(it, color = Danger, modifier = Modifier.padding(16.dp)) }
            if (changed) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Ungespeicherte Änderungen"), color = Amber, modifier = Modifier.weight(1f))
                    TextButton(onClick = { text = original }) { Text(tr("Verwerfen")) }
                    TextButton(onClick = { save() }, enabled = busy == null) { Text(tr("Speichern")) }
                }
            }
            if (path == null) return@Column
            if (tab == 0) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Text(tr("Änderungen werden erst nach dem Speichern und einem Neustart wirksam. ") +
                            tr("Vor jedem Speichern legt PiCommand automatisch eine Sicherung an."),
                        color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
                    TOGGLES.forEach { t ->
                        val on = isOn(text, t.line)
                        Row(Modifier.fillMaxWidth().clickable { text = setToggle(text, t.line, !on) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(t.title)
                                Text(t.hint, color = if (t.warn) Amber else Muted, style = MaterialTheme.typography.bodySmall)
                                Text(t.line, color = Muted, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                            }
                            Switch(on, { text = setToggle(text, t.line, it) })
                        }
                        HorizontalDivider()
                    }
                    Text(tr("Grafikspeicher (gpu_mem)"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp))
                    Text(tr("Weniger = mehr RAM für Programme. Ohne Bildschirm reichen 16–64 MB. Bei Pi 5 ohne Wirkung."),
                        color = Muted, style = MaterialTheme.typography.bodySmall)
                    val gpu = getValue(text, "gpu_mem")
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(gpu == null, { text = setValue(text, "gpu_mem", null) }, { Text(tr("Standard")) })
                        listOf("16", "32", "64", "128", "256").forEach { v ->
                            FilterChip(gpu == v, { text = setValue(text, "gpu_mem", v) }, { Text(tr("$v MB")) })
                        }
                    }
                    Text("", Modifier.padding(bottom = 32.dp))
                }
            } else {
                de.firemay.picommand.ui.CodeEditor(text = text, onChange = { text = it }, modifier = Modifier.fillMaxSize())
            }
        }
    }

    if (askReboot) {
        AlertDialog(
            onDismissRequest = { askReboot = false },
            title = { Text(tr("Gespeichert")) },
            text = { Text(tr("Die Änderungen werden nach einem Neustart wirksam. Jetzt neu starten?")) },
            confirmButton = {
                TextButton(onClick = {
                    askReboot = false
                    scope.launch {
                        runCatching { client.exec(client.sudo("nohup sh -c 'sleep 1; reboot' >/dev/null 2>&1 &"), 10_000) }
                        SshManager.disconnect(device.id)
                        Toast.makeText(context, tr("Pi startet neu …"), Toast.LENGTH_LONG).show()
                        onBack()
                    }
                }) { Text(tr("Neu starten")) }
            },
            dismissButton = { TextButton(onClick = { askReboot = false }) { Text(tr("Später")) } }
        )
    }

    if (restore) {
        AlertDialog(
            onDismissRequest = { restore = false },
            title = { Text(tr("Sicherung wiederherstellen")) },
            text = {
                Column {
                    Text(tr("Wähle eine Sicherung. Sie wird in den Editor geladen; erst mit „Speichern“ wird sie übernommen."),
                        color = Muted, style = MaterialTheme.typography.bodySmall)
                    backups.forEach { b ->
                        val label = b.substringAfterLast(".picommand-").let {
                            runCatching {
                                SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.GERMANY)
                                    .format(SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).parse(it)!!)
                            }.getOrDefault(it)
                        }
                        Text(label, modifier = Modifier.fillMaxWidth().clickable {
                            restore = false
                            scope.launch {
                                try {
                                    text = client.exec("cat ${shQuote(b)}", 15_000).out
                                    tab = 1
                                } catch (e: Exception) { error = friendlyError(e) }
                            }
                        }.padding(vertical = 10.dp))
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { restore = false }) { Text(tr("Abbrechen")) } }
        )
    }
}
