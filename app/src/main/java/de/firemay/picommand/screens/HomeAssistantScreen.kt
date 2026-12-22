package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.Scripts
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ssh.writeFileCmd
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch

private const val CONF = "/etc/picommand-mqtt.conf"
private const val BIN = "/usr/local/bin/picommand-mqtt.sh"

/** Liest eine Shell-Konfiguration KEY='wert' (wie wir sie schreiben). */
private fun parseConf(text: String): Map<String, String> = text.lines().mapNotNull { l ->
    val i = l.indexOf('=')
    if (i <= 0 || l.startsWith("#")) return@mapNotNull null
    var v = l.substring(i + 1).trim()
    if (v.length >= 2 && v.startsWith("'") && v.endsWith("'")) v = v.substring(1, v.length - 1).replace("'\"'\"'", "'")
    l.substring(0, i).trim() to v
}.toMap()

private fun nodeId(s: String) = s.lowercase().map { if (it in 'a'..'z' || it in '0'..'9') it else '_' }
    .joinToString("").trim('_').ifBlank { "pi" }.take(40)

/** Skript mit Entitätsnamen in der App-Sprache */
internal fun haScript(english: Boolean = de.firemay.picommand.i18n.I18n.current != "de"): String {
    var s = Scripts.get("ha_mqtt.sh")
    if (english) {
        listOf(
            "\"CPU-Temperatur\"" to "\"CPU temperature\"", "\"CPU-Auslastung\"" to "\"CPU load\"",
            "\"RAM-Belegung\"" to "\"RAM usage\"", "\"Speicherplatz belegt\"" to "\"Disk usage\"",
            "\"Laufzeit\"" to "\"Uptime\"", "\"Verfügbare Updates\"" to "\"Available updates\"",
            "\"IP-Adresse\"" to "\"IP address\"", "\"WLAN-Signal\"" to "\"Wi-Fi signal\"",
            "\\\"name\\\":\\\"Unterspannung / Drosselung\\\"" to "\\\"name\\\":\\\"Undervoltage / throttling\\\"",
            "\\\"name\\\":\\\"Neustart\\\"" to "\\\"name\\\":\\\"Restart\\\"",
            "\\\"name\\\":\\\"Herunterfahren\\\"" to "\\\"name\\\":\\\"Shut down\\\""
        ).forEach { (a, b) -> s = s.replace(a, b) }
    }
    return s
}

@Composable
fun HomeAssistantScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    var broker by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("1883") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(device.displayName) }
    var node by remember { mutableStateOf(nodeId(device.displayName)) }
    var interval by remember { mutableStateOf(60) }
    var buttons by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var log by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(device.id) {
        try {
            val st = client.exec("systemctl is-active picommand-mqtt.timer 2>/dev/null; [ -f $CONF ] && echo HASCONF", 15_000).out
            installed = st.lines().firstOrNull()?.trim() == "active"
            if (st.contains("HASCONF")) {
                val c = parseConf(client.exec(client.sudo("cat $CONF"), 15_000).out)
                c["BROKER"]?.let { broker = it }
                c["PORT"]?.let { port = it }
                c["MUSER"]?.let { user = it }
                c["MPASS"]?.let { pass = it }
                c["NAME"]?.let { name = it }
                c["NODE"]?.let { node = it }
                c["INTERVAL"]?.toIntOrNull()?.let { interval = it }
                buttons = c["BUTTONS"] == "1"
            }
        } catch (e: Exception) {
            error = friendlyError(e)
        }
    }

    /** Verbindungstest; Benutzer und Passwort über eine kurzlebige, nur für den Benutzer lesbare Datei */
    fun mqttTest(topic: String): String {
        val args = "-h ${shQuote(broker.trim())} -p ${port.toIntOrNull() ?: 1883} -i picommand-test-$$ -t $topic -m ok 2>&1"
        if (user.isBlank()) return "mosquitto_pub $args"
        return "umask 077; pc_d=\$(mktemp -d) && printf '%s\\n' ${shQuote("-u " + user.trim())} ${shQuote("-P $pass")} > \"\$pc_d/mosquitto_pub\"; " +
            "XDG_CONFIG_HOME=\"\$pc_d\" mosquitto_pub $args; pc_rc=\$?; rm -rf \"\$pc_d\"; exit \$pc_rc"
    }

    fun runStep(label: String, block: suspend () -> String) {
        busy = label
        error = null
        scope.launch {
            try {
                log = block()
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                busy = null
            }
        }
    }

    suspend fun ensureClients(): String {
        val has = client.exec("command -v mosquitto_pub >/dev/null && echo OK", 10_000).out.contains("OK")
        if (has) return ""
        busy = tr("Installiere mosquitto-clients (kann etwas dauern) …")
        val r = client.exec(client.sudo("DEBIAN_FRONTEND=noninteractive apt-get install -y mosquitto-clients 2>&1 || " +
                "(apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y mosquitto-clients 2>&1)"), 6 * 60_000)
        if (!client.exec("command -v mosquitto_pub >/dev/null && echo OK", 10_000).out.contains("OK"))
            throw IllegalStateException(tr("mosquitto-clients konnte nicht installiert werden:\n") + r.text.takeLast(800))
        return "mosquitto-clients installiert.\n"
    }

    val safeName = name.filter { it != '"' && it != '\\' && it != '\'' && it != '$' && it != '`' }.trim()
    val valid = broker.isNotBlank() && port.toIntOrNull() != null && node.isNotBlank()

    PiScaffold(title = "Home Assistant", subtitle = device.displayName, onBack = onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        when (installed) {
                            null -> tr("Status wird geprüft …")
                            true -> tr("● Aktiv – der Pi sendet seine Werte an Home Assistant")
                            false -> tr("○ Nicht eingerichtet")
                        },
                        color = when (installed) { true -> PiGreen; false -> Muted; else -> Muted }
                    )
                    Text(
                        tr("Der Pi meldet sich per MQTT als eigenes Gerät in Home Assistant – mit CPU-Temperatur, ") +
                                tr("Auslastung, RAM, Speicher, Laufzeit, Updates, IP, WLAN-Signal und Unterspannung. ") +
                                tr("Voraussetzung: MQTT-Integration in Home Assistant (z. B. Mosquitto-Add-on). ") +
                                tr("Das Gerät erscheint dann unter Einstellungen → Geräte & Dienste → MQTT."),
                        color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(broker, { broker = it.trim() }, label = { Text(tr("MQTT-Broker (IP)")) }, singleLine = true,
                    placeholder = { Text(tr("z. B. IP von Home Assistant")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.weight(1f))
                OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, label = { Text("Port") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(90.dp))
            }
            OutlinedTextField(user, { user = it }, label = { Text(tr("MQTT-Benutzer")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pass, { pass = it }, label = { Text(tr("MQTT-Passwort")) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(name, { name = it }, label = { Text(tr("Gerätename in Home Assistant")) }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(node, { node = nodeId(it) }, label = { Text(tr("Kennung (für Entitäts-IDs)")) }, singleLine = true,
                supportingText = { Text(tr("Entitäten heißen z. B. sensor.${node}_temp")) }, modifier = Modifier.fillMaxWidth())
            Text(tr("Sende-Intervall"), style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30 to "30 s", 60 to tr("1 min"), 120 to tr("2 min"), 300 to tr("5 min"), 900 to tr("15 min")).forEach { (v, l) ->
                    FilterChip(interval == v, { interval = v }, { Text(l) })
                }
            }
            Row(Modifier.fillMaxWidth().clickable { buttons = !buttons }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(buttons, { buttons = it })
                Column {
                    Text(tr("Knöpfe „Neustart“ und „Herunterfahren“ in Home Assistant"))
                    Text(tr("Achtung: Jeder mit Zugriff auf deinen MQTT-Broker kann den Pi dann neu starten."),
                        color = Amber, style = MaterialTheme.typography.bodySmall)
                }
            }

            busy?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            error?.let { Text(it, color = Danger) }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = valid && busy == null, onClick = {
                    runStep(tr("Teste Verbindung …")) {
                        val pre = ensureClients()
                        busy = tr("Teste Verbindung …")
                        val r = client.exec(mqttTest("picommand/${node}/test"), 20_000, secret = true)
                        pre + if (r.ok) tr("✓ Verbindung zum Broker klappt.") else
                            tr("✗ Verbindung fehlgeschlagen:\n") + r.text.ifBlank { tr("Fehlercode ${r.code}") } +
                                    tr("\n\nTipp: Stimmen IP, Port, Benutzer und Passwort? Ist das Mosquitto-Add-on gestartet?")
                    }
                }) { Text(tr("Verbindung testen")) }
                Button(enabled = valid && busy == null, onClick = {
                    runStep(tr("Richte ein …")) {
                        val pre = ensureClients()
                        busy = tr("Richte ein …")
                        val conf = buildString {
                            appendLine("# Erstellt von PiCommand")
                            appendLine("BROKER=" + shQuote(broker.trim()))
                            appendLine("PORT=" + shQuote(port))
                            appendLine("MUSER=" + shQuote(user.trim()))
                            appendLine("MPASS=" + shQuote(pass))
                            appendLine("NODE=" + shQuote(node))
                            appendLine("NAME=" + shQuote(safeName.ifBlank { node }))
                            appendLine("INTERVAL=" + shQuote(interval.toString()))
                            appendLine("BUTTONS=" + shQuote(if (buttons) "1" else "0"))
                        }
                        val service = """
                            [Unit]
                            Description=PiCommand: Status an Home Assistant (MQTT)
                            After=network-online.target
                            Wants=network-online.target

                            [Service]
                            Type=oneshot
                            ExecStart=$BIN
                        """.trimIndent() + "\n"
                        val timer = """
                            [Unit]
                            Description=PiCommand: Status regelmäßig senden

                            [Timer]
                            OnBootSec=30
                            OnUnitActiveSec=${interval}s
                            AccuracySec=5s

                            [Install]
                            WantedBy=timers.target
                        """.trimIndent() + "\n"
                        val cmdService = """
                            [Unit]
                            Description=PiCommand: Knöpfe aus Home Assistant
                            After=network-online.target
                            Wants=network-online.target

                            [Service]
                            ExecStart=$BIN listen
                            Restart=always
                            RestartSec=10

                            [Install]
                            WantedBy=multi-user.target
                        """.trimIndent() + "\n"
                        val script = listOf(
                            writeFileCmd(CONF, conf, "600"),
                            writeFileCmd(BIN, haScript(), "755"),
                            writeFileCmd("/etc/systemd/system/picommand-mqtt.service", service),
                            writeFileCmd("/etc/systemd/system/picommand-mqtt.timer", timer),
                            writeFileCmd("/etc/systemd/system/picommand-mqtt-cmd.service", cmdService),
                            "rm -f /run/picommand-mqtt.discovery",
                            "systemctl daemon-reload",
                            "systemctl enable --now picommand-mqtt.timer",
                            if (buttons) "systemctl enable picommand-mqtt-cmd.service && systemctl restart picommand-mqtt-cmd.service"
                            else "systemctl disable --now picommand-mqtt-cmd.service 2>/dev/null; true",
                            "$BIN 2>&1 && echo '@@OK@@'"
                        ).joinToString(" && ")
                        val r = client.exec(client.sudo(script), 90_000)
                        installed = client.exec("systemctl is-active picommand-mqtt.timer", 10_000).out.trim() == "active"
                        pre + if (r.out.contains("@@OK@@")) {
                            tr("✓ Eingerichtet! Der Pi sendet jetzt alle ${if (interval < 60) tr("$interval Sekunden") else tr("${interval / 60} Minute(n)")} ") +
                                    tr("seine Werte.\n\nIn Home Assistant: Einstellungen → Geräte & Dienste → MQTT → Geräte → „${safeName.ifBlank { node }}“.")
                        } else {
                            tr("✗ Einrichtung mit Fehler:\n") + r.text.replace("@@OK@@", "").takeLast(1500)
                        }
                    }
                }) { Text(if (installed == true) tr("Aktualisieren") else tr("Einrichten")) }
            }
            if (installed == true) {
                TextButton(enabled = busy == null, onClick = {
                    runStep(tr("Entferne …")) {
                        val r = client.exec(client.sudo(
                            "$BIN remove 2>/dev/null; systemctl disable --now picommand-mqtt.timer picommand-mqtt-cmd.service 2>/dev/null; " +
                                    "rm -f /etc/systemd/system/picommand-mqtt.service /etc/systemd/system/picommand-mqtt.timer " +
                                    "/etc/systemd/system/picommand-mqtt-cmd.service $BIN $CONF; systemctl daemon-reload; echo '@@OK@@'"
                        ), 60_000)
                        installed = false
                        if (r.out.contains("@@OK@@")) tr("Entfernt. Das Gerät verschwindet auch aus Home Assistant.") else r.text
                    }
                }) { Text(tr("Entfernen"), color = Danger) }
            }
            if (log.isNotBlank()) {
                SelectionContainer {
                    Text(
                        log, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color(0xFFD7FFD0),
                        modifier = Modifier.fillMaxWidth().background(Color(0xFF0B0C0E), RoundedCornerShape(8.dp)).padding(10.dp)
                    )
                }
            }
            Text("", Modifier.padding(bottom = 24.dp))
        }
    }
}
