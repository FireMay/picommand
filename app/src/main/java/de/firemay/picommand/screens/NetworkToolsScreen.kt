package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch
import java.util.Locale

/** Netzwerk-Werkzeuge, die auf dem Pi ausgeführt werden. */
@Composable
fun NetworkToolsScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    var tool by remember { mutableStateOf("info") }
    var target by remember { mutableStateOf("8.8.8.8") }
    var port by remember { mutableStateOf("80") }
    var output by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }

    val tools = listOf(
        "info" to tr("Schnittstellen"),
        "ping" to "Ping",
        "port" to tr("Port prüfen"),
        "ports" to tr("Offene Ports"),
        "dns" to "DNS",
        "trace" to "Traceroute",
        "speed" to tr("Geschwindigkeit")
    )

    fun run() {
        val host = target.trim().filter { it.isLetterOrDigit() || it in ".-:_" }
        val p = port.trim().toIntOrNull()?.coerceIn(1, 65535) ?: 80
        running = true
        output = ""
        scope.launch {
            output = try {
                when (tool) {
                    "info" -> client.exec(
                        "echo '== Adressen =='; ip -br addr 2>/dev/null || ifconfig; echo; " +
                                "echo '== Standard-Gateway =='; ip route show default 2>/dev/null; echo; " +
                                "echo '== DNS-Server =='; grep nameserver /etc/resolv.conf; echo; " +
                                "echo '== WLAN =='; (iwgetid -r 2>/dev/null && iwconfig wlan0 2>/dev/null | " +
                                "grep -i -E 'Bit Rate|Quality|Signal') || " +
                                "awk 'NR>2{print \"Signal: \" \$4 \" dBm (\" \$1 \")\"}' /proc/net/wireless; " +
                                tr("echo; echo '== Öffentliche IP =='; curl -s --max-time 5 https://api.ipify.org || echo '(nicht ermittelbar)'"),
                        30_000
                    ).text
                    "ping" -> client.exec("ping -c 5 -W 2 ${shQuote(host)} 2>&1", 30_000).text
                    "port" -> client.exec(
                        "if timeout 4 bash -c ${shQuote("</dev/tcp/$host/$p")} 2>/dev/null; " +
                                "then echo 'Port $p auf $host ist OFFEN'; else echo 'Port $p auf $host ist GESCHLOSSEN oder nicht erreichbar'; fi",
                        15_000
                    ).text
                    "ports" -> {
                        val r = client.exec(client.sudo("ss -tulnpH 2>/dev/null || ss -tulnH"), 20_000)
                        val lines = r.out.lines().filter { it.isNotBlank() }
                        if (lines.isEmpty()) r.text else buildString {
                            appendLine(tr("Proto  Adresse:Port              Programm"))
                            lines.forEach { l ->
                                val f = l.trim().split(Regex("\\s+"))
                                val proto = f.getOrElse(0) { "" }
                                val local = f.getOrElse(4) { "" }
                                val prog = Regex("\"([^\"]+)\"").find(l)?.groupValues?.get(1) ?: ""
                                appendLine(String.format(Locale.ROOT, "%-6s %-25s %s", proto, local, prog))
                            }
                        }
                    }
                    "dns" -> client.exec(
                        "getent ahosts ${shQuote(host)} 2>&1 | awk '{print \$1}' | sort -u || echo 'nicht auflösbar'", 15_000
                    ).text.ifBlank { tr("Name konnte nicht aufgelöst werden.") }
                    "trace" -> client.exec(
                        "if command -v traceroute >/dev/null; then traceroute -m 15 -w 2 ${shQuote(host)}; " +
                                "elif command -v tracepath >/dev/null; then tracepath -m 15 ${shQuote(host)}; " +
                                "else echo 'traceroute ist nicht installiert: sudo apt install traceroute'; fi 2>&1",
                        90_000
                    ).text
                    "speed" -> {
                        val ping = client.exec("ping -c 3 -W 2 1.1.1.1 2>/dev/null | tail -1 | cut -d/ -f5", 15_000).out.trim()
                        val down = client.exec(
                            "curl -s -o /dev/null -w '%{speed_download}' --max-time 15 " +
                                    "'https://speed.cloudflare.com/__down?bytes=25000000'", 30_000
                        ).out.trim().toDoubleOrNull()
                        val up = client.exec(
                            "head -c 5000000 /dev/zero | curl -s -o /dev/null -w '%{speed_upload}' --max-time 15 " +
                                    "-X POST --data-binary @- 'https://speed.cloudflare.com/__up'", 30_000
                        ).out.trim().toDoubleOrNull()
                        fun mbit(b: Double?) = b?.let { String.format(Locale.GERMANY, "%.1f Mbit/s", it * 8 / 1_000_000) } ?: "–"
                        tr("Internet-Geschwindigkeit des Pi (Cloudflare):\n\n") +
                                tr("Ping:      ${ping.ifBlank { "–" }} ms\n") +
                                tr("Download:  ${mbit(down)}\n") +
                                tr("Upload:    ${mbit(up)}\n\n") +
                                tr("Hinweis: Beim Pi Zero begrenzt oft das WLAN-Modul die Geschwindigkeit.")
                    }
                    else -> ""
                }.ifBlank { tr("(keine Ausgabe)") }
            } catch (e: Exception) {
                tr("Fehler: ") + friendlyError(e)
            }
            running = false
        }
    }

    val needsHost = tool in setOf("ping", "port", "dns", "trace")
    PiScaffold(title = tr("Netzwerk"), subtitle = device.displayName, onBack = onBack) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tools.forEach { (key, label) ->
                    FilterChip(tool == key, { tool = key; output = "" }, { Text(label) })
                }
            }
            if (needsHost) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        target, { target = it }, singleLine = true, label = { Text(tr("Ziel (IP oder Name)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrect = false,
                            capitalization = KeyboardCapitalization.None),
                        modifier = Modifier.weight(1f)
                    )
                    if (tool == "port") {
                        OutlinedTextField(
                            port, { port = it.filter(Char::isDigit).take(5) }, singleLine = true, label = { Text("Port") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(90.dp)
                        )
                    }
                }
            }
            Text(
                when (tool) {
                    "info" -> tr("IP-Adressen, Gateway, DNS-Server, WLAN-Signal und öffentliche IP des Pi.")
                    "ping" -> tr("Prüft, ob der Pi ein Ziel erreicht und wie schnell es antwortet.")
                    "port" -> tr("Prüft vom Pi aus, ob ein Dienst (Port) auf einem Gerät erreichbar ist.")
                    "ports" -> tr("Zeigt, welche Dienste auf dem Pi lauschen (z. B. 22 = SSH, 80 = Web).")
                    "dns" -> tr("Löst einen Namen in IP-Adressen auf.")
                    "trace" -> tr("Zeigt den Weg der Pakete bis zum Ziel.")
                    else -> tr("Misst Ping, Download und Upload des Pi ins Internet (dauert ca. 30 Sekunden).")
                },
                color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)
            )
            OutlinedButton(onClick = { run() }, enabled = !running, modifier = Modifier.padding(top = 8.dp)) {
                Text(if (running) tr("Läuft …") else tr("Ausführen"))
            }
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            if (output.isNotEmpty()) {
                Card(
                    Modifier.fillMaxWidth().weight(1f).padding(vertical = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0B0C0E))
                ) {
                    Box(Modifier.fillMaxSize().padding(10.dp)) {
                        SelectionContainer {
                            Text(
                                output, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color(0xFFD7FFD0),
                                modifier = Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())
                            )
                        }
                    }
                }
            }
        }
    }
}
