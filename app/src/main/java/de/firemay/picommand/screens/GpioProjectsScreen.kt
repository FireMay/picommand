package de.firemay.picommand.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.b64Pipe
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch

/** Gemeinsamer Kopf aller Projekt-Skripte: funktioniert mit pinctrl (neu) und raspi-gpio (alt). */
private val GPIO_LIB = """#!/bin/sh
# Von PiCommand erstellt (GPIO-Projekt)
if command -v pinctrl >/dev/null 2>&1; then
  setop() { pinctrl set "${'$'}1" op "${'$'}2"; }
  setin() { pinctrl set "${'$'}1" ip "${'$'}2"; }
  lev() { pinctrl get "${'$'}1" | grep -q '| hi' && echo 1 || echo 0; }
else
  setop() { raspi-gpio set "${'$'}1" op "${'$'}2"; }
  setin() { raspi-gpio set "${'$'}1" ip "${'$'}2"; }
  lev() { raspi-gpio get "${'$'}1" | grep -q 'level=1' && echo 1 || echo 0; }
fi
"""

private data class Template(val kind: String, val title: String, val desc: String)

private data class Installed(val unit: String, val kind: String, val pin: Int, val active: Boolean)

private fun physical(bcm: Int) = headerPins.firstOrNull { it.bcm == bcm }?.physical

/** Nächster GND-Pin zum gegebenen physischen Pin – für die Verdrahtungshilfe */
private fun nearestGnd(phys: Int): Int = listOf(6, 9, 14, 20, 25, 30, 34, 39).minBy { kotlin.math.abs(it - phys) }

@Composable
fun GpioProjectsScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var installed by remember { mutableStateOf<List<Installed>>(emptyList()) }
    var setup by remember { mutableStateOf<Template?>(null) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }

    val templates = listOf(
        Template("button", tr("Taster startet Befehl"), tr("Ein Druck auf einen Taster führt einen Befehl aus – z. B. Pi herunterfahren, Licht schalten, Skript starten.")),
        Template("pir", tr("Bewegungsmelder meldet sich"), tr("Ein PIR-Bewegungsmelder schickt eine Meldung aufs Handy (über „Meldungen“) oder startet einen Befehl.")),
        Template("fan", tr("Lüfter nach Temperatur"), tr("Schaltet einen Lüfter (über Transistor oder Relais) ab einer Temperatur ein und 5 °C darunter wieder aus.")),
        Template("statusled", tr("Status-LED"), tr("Eine LED leuchtet, solange der Pi läuft, und geht beim Herunterfahren aus – so sieht man, wann man den Strom trennen darf.")),
        Template("blink", tr("LED-Test (einmalig)"), tr("Lässt eine LED 5-mal blinken, um die Verkabelung zu prüfen. Wird nicht dauerhaft eingerichtet."))
    )

    LaunchedEffect(refresh) {
        loading = true
        try {
            val r = client.exec("ls /etc/systemd/system/ 2>/dev/null | grep '^picommand-gpio-.*\\.service$' | while read u; do echo \"\$u \$(systemctl is-active \$u)\"; done", 15_000)
            installed = r.out.lines().mapNotNull { l ->
                val m = Regex("""^picommand-gpio-([a-z]+)-(\d+)\.service\s+(\S+)""").find(l.trim()) ?: return@mapNotNull null
                Installed(m.value.substringBefore(' '), m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3] == "active")
            }
        } catch (e: Exception) { output = tr("Fehler") to friendlyError(e) }
        loading = false
    }

    fun act(title: String, cmd: String) {
        output = title to null
        running = true
        scope.launch {
            val text = try {
                val r = client.exec(client.sudo(cmd), 120_000)
                if (r.ok) r.text.ifBlank { tr("Erledigt.") } else tr("Fehler (Exit ${r.code}):\n${r.text}")
            } catch (e: Exception) { tr("Fehler: ") + friendlyError(e) }
            output = title to text
            running = false
            refresh++
        }
    }

    fun install(kind: String, pin: Int, body: String, oneshot: Boolean, stopCmd: String = "") {
        val name = "picommand-gpio-$kind-$pin"
        val script = "/usr/local/bin/$name.sh"
        val unit = buildString {
            appendLine("[Unit]")
            appendLine("Description=PiCommand GPIO $kind (GPIO$pin)")
            appendLine("After=multi-user.target")
            appendLine()
            appendLine("[Service]")
            if (oneshot) { appendLine("Type=oneshot"); appendLine("RemainAfterExit=yes") }
            appendLine("ExecStart=$script")
            if (stopCmd.isNotBlank()) appendLine("ExecStop=/bin/sh -c '$stopCmd'")
            if (!oneshot) { appendLine("Restart=always"); appendLine("RestartSec=3") }
            appendLine()
            appendLine("[Install]")
            appendLine("WantedBy=multi-user.target")
        }
        act(tr("Projekt einrichten"),
            b64Pipe(GPIO_LIB + body) + " > $script && chmod 755 $script && " + b64Pipe(unit) + " > /etc/systemd/system/$name.service && " +
                "systemctl daemon-reload && systemctl enable --now $name.service && sleep 1 && systemctl --no-pager --lines=5 status $name.service")
    }

    PiScaffold(
        title = tr("GPIO-Projekte"),
        subtitle = device.displayName,
        onBack = onBack,
        actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) } }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(tr("Fertige Vorlagen für typische Bastelprojekte. PiCommand richtet sie als Dienst ein – sie laufen nach einem Neustart automatisch weiter. Die Pin-Nummern sind BCM-Nummern (GPIO17 = Pin 11)."),
                style = MaterialTheme.typography.bodySmall, color = Muted)
            if (installed.isNotEmpty()) GCard(tr("Eingerichtet")) {
                installed.forEach { i ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(templates.firstOrNull { it.kind == i.kind }?.title ?: i.kind)
                            Text("GPIO${i.pin} (Pin ${physical(i.pin) ?: "?"}) · " + (if (i.active) tr("läuft") else tr("gestoppt")),
                                style = MaterialTheme.typography.bodySmall, color = if (i.active) PiGreen else Amber)
                        }
                        TextButton(enabled = !running, onClick = {
                            act(tr("Projekt entfernen"), "systemctl disable --now ${i.unit} ; rm -f /etc/systemd/system/${i.unit} /usr/local/bin/${i.unit.removeSuffix(".service")}.sh && systemctl daemon-reload && echo OK")
                        }) { Text(tr("Entfernen"), color = Danger) }
                    }
                }
            }
            templates.forEach { t ->
                GCard(t.title) {
                    Text(t.desc, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(enabled = !running, onClick = { setup = t }) { Text(if (t.kind == "blink") tr("Testen") else tr("Einrichten")) }
                }
            }
        }
    }

    setup?.let { t ->
        var pinText by remember(t.kind) { mutableStateOf(when (t.kind) { "button" -> "17"; "pir" -> "4"; "fan" -> "14"; else -> "18" }) }
        var cmd by remember(t.kind) { mutableStateOf(if (t.kind == "button") "shutdown -h now" else "") }
        var temp by remember(t.kind) { mutableStateOf("60") }
        var invert by remember(t.kind) { mutableStateOf(false) }
        val pin = pinText.toIntOrNull()
        val phys = pin?.let { physical(it) }
        val valid = pin != null && phys != null && pin >= 2 && (t.kind != "button" || cmd.isNotBlank()) && (t.kind != "fan" || (temp.toIntOrNull() ?: 0) in 40..85)
        AlertDialog(
            onDismissRequest = { setup = null },
            title = { Text(t.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(pinText, { pinText = it.filter(Char::isDigit).take(2) }, singleLine = true, label = { Text(tr("GPIO-Nummer (BCM)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = pin != null && phys == null)
                    if (phys != null) {
                        val gnd = nearestGnd(phys)
                        val wiring = when (t.kind) {
                            "button" -> tr("Taster zwischen Pin $phys (GPIO$pin) und Pin $gnd (GND). Kein Widerstand nötig – der Pi nutzt seinen internen Pull-up.")
                            "pir" -> tr("PIR: VCC an Pin 2 (5 V), GND an Pin $gnd, OUT an Pin $phys (GPIO$pin).")
                            "fan" -> tr("Pin $phys (GPIO$pin) steuert einen Transistor (z. B. 2N2222 mit 1-kΩ-Widerstand) oder ein Relaismodul. Den Lüfter NIE direkt an einen GPIO-Pin anschließen.")
                            else -> tr("LED mit Vorwiderstand (220–330 Ω): langes Bein über den Widerstand an Pin $phys (GPIO$pin), kurzes Bein an Pin $gnd (GND).")
                        }
                        Text(wiring, style = MaterialTheme.typography.bodySmall, color = Amber)
                    }
                    when (t.kind) {
                        "button" -> {
                            OutlinedTextField(cmd, { cmd = it }, label = { Text(tr("Befehl beim Drücken")) },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                            Text(tr("Läuft mit Admin-Rechten. Beispiele: „shutdown -h now“ (herunterfahren), „reboot“, „/home/${device.user}/skript.sh“."),
                                style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        "pir" -> {
                            OutlinedTextField(cmd, { cmd = it }, label = { Text(tr("Befehl (leer = Meldung aufs Handy)")) },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                            Text(tr("Für die Meldung aufs Handy muss „Meldungen“ auf diesem Pi eingerichtet sein. Höchstens eine Meldung pro Minute."),
                                style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        "fan" -> {
                            OutlinedTextField(temp, { temp = it.filter(Char::isDigit).take(2) }, singleLine = true, label = { Text(tr("Einschalten ab °C")) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(invert, { invert = it })
                                Text(tr("Relais schaltet bei LOW (viele Relaismodule)"), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    val p = pin ?: return@TextButton
                    setup = null
                    when (t.kind) {
                        "blink" -> act(tr("LED-Test"), GPIO_LIB.replace("#!/bin/sh\n", "") + "setop $p dl; for i in 1 2 3 4 5; do setop $p dh; sleep 0.4; setop $p dl; sleep 0.4; done; echo '" + tr("Fertig – hat die LED 5-mal geblinkt?") + "'")
                        "button" -> install("button", p,
                            "PIN=$p\nsetin \$PIN pu\nlast=1\nwhile true; do\n  v=\$(lev \$PIN)\n  if [ \"\$last\" = 1 ] && [ \"\$v\" = 0 ]; then\n" +
                                "    sh -c ${de.firemay.picommand.ssh.shQuote(cmd)} &\n    sleep 1\n  fi\n  last=\$v\n  sleep 0.1\ndone\n", oneshot = false)
                        "pir" -> install("pir", p,
                            "PIN=$p\nsetin \$PIN pd\nlast=0\nnext=0\nwhile true; do\n  v=\$(lev \$PIN)\n  now=\$(date +%s)\n" +
                                "  if [ \"\$last\" = 0 ] && [ \"\$v\" = 1 ] && [ \$now -ge \$next ]; then\n" +
                                (if (cmd.isBlank()) "    command -v picommand-notify >/dev/null && picommand-notify \"Bewegung erkannt\" \"\$(hostname)\" 4\n"
                                else "    sh -c ${de.firemay.picommand.ssh.shQuote(cmd)} &\n") +
                                "    next=\$((now + 60))\n  fi\n  last=\$v\n  sleep 0.2\ndone\n", oneshot = false)
                        "fan" -> {
                            val on = if (invert) "dl" else "dh"
                            val off = if (invert) "dh" else "dl"
                            val tOn = temp.toIntOrNull() ?: 60
                            install("fan", p,
                                "PIN=$p\nON=$tOn\nOFF=${tOn - 5}\nsetop \$PIN $off\nstate=0\nwhile true; do\n" +
                                    "  t=\$((\$(cat /sys/class/thermal/thermal_zone0/temp) / 1000))\n" +
                                    "  if [ \$state = 0 ] && [ \$t -ge \$ON ]; then setop \$PIN $on; state=1; fi\n" +
                                    "  if [ \$state = 1 ] && [ \$t -le \$OFF ]; then setop \$PIN $off; state=0; fi\n" +
                                    "  sleep 5\ndone\n", oneshot = false, stopCmd = "command -v pinctrl >/dev/null && pinctrl set $p op $off || raspi-gpio set $p op $off")
                        }
                        "statusled" -> install("statusled", p, "setop $p dh\n", oneshot = true,
                            stopCmd = "command -v pinctrl >/dev/null && pinctrl set $p op dl || raspi-gpio set $p op dl")
                    }
                }) { Text(if (t.kind == "blink") tr("Testen") else tr("Einrichten")) }
            },
            dismissButton = { TextButton(onClick = { setup = null }) { Text(tr("Abbrechen")) } }
        )
    }
    output?.let { (t, text) -> OutputDialog(t, text, running, onDismiss = { if (!running) output = null }) }
}

@Composable
private fun GCard(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}
