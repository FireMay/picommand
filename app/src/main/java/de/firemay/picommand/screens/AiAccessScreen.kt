package de.firemay.picommand.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.widget.Toast
import de.firemay.picommand.data.Device
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.Scripts
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.b64Pipe
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MCP_PORT = 8765
private const val MCP_DIR = "/usr/local/lib/picommand"
private const val MCP_SERVICE = "picommand-mcp"

private data class AccessEntry(val time: Long, val tool: String, val client: String, val ok: Boolean)

/** Welche KI – jeweils eigener Knopf mit passender Anleitung */
private enum class AiClient(val title: String, val needsInternet: Boolean) {
    CLAUDE("Claude", true), CHATGPT("ChatGPT", true), GEMINI("Gemini", false), LOCAL("Lokale KI", false), CODE("Programmier-Tools", false)
}

/**
 * KI-Zugang: richtet auf dem Pi einen MCP-Server (Model Context Protocol) ein, über den KI-Assistenten
 * den Zustand des Pi abfragen können. Stufe 1: nur lesende Werkzeuge.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAccessScreen(device: Device, onBack: () -> Unit, onHelp: (String) -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    var hasPython by remember { mutableStateOf(true) }
    var installed by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    var secret by remember { mutableStateOf("") }
    var bind by remember { mutableStateOf("127.0.0.1") }
    var tsName by remember { mutableStateOf("") }
    var funnelOn by remember { mutableStateOf(false) }
    var log by remember { mutableStateOf<List<AccessEntry>>(emptyList()) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }
    var setup by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf<AiClient?>(null) }
    var confirmRenew by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    val conf = "\$HOME/.picommand-mcp/config.json"
    LaunchedEffect(refresh) {
        loading = true
        try {
            val r = client.exec(
                "export LC_ALL=C; command -v python3 >/dev/null && echo '@@PY@@'; " +
                    "[ -f $MCP_DIR/picommand_mcp.py ] && echo '@@INST@@'; " +
                    "systemctl is-active $MCP_SERVICE 2>/dev/null; echo '@@CONF@@'; cat $conf 2>/dev/null; echo; echo '@@TS@@'; " +
                    "command -v tailscale >/dev/null && tailscale status --json 2>/dev/null | python3 -c 'import json,sys;print(json.load(sys.stdin).get(\"Self\",{}).get(\"DNSName\",\"\"))' 2>/dev/null; " +
                    "echo '@@FUNNEL@@'; command -v tailscale >/dev/null && " + client.sudo("tailscale funnel status 2>/dev/null") + "; " +
                    "echo '@@LOG@@'; tail -n 60 \$HOME/.picommand-mcp/access.log 2>/dev/null", 25_000
            )
            val out = r.out
            hasPython = out.contains("@@PY@@")
            installed = out.contains("@@INST@@")
            active = out.substringBefore("@@CONF@@").lines().any { it.trim() == "active" }
            val cfg = out.substringAfter("@@CONF@@").substringBefore("@@TS@@").trim()
            runCatching { JSONObject(cfg) }.getOrNull()?.let { secret = it.optString("secret"); bind = it.optString("bind", "127.0.0.1") }
                ?: run { secret = "" }
            tsName = out.substringAfter("@@TS@@").substringBefore("@@FUNNEL@@").trim().trimEnd('.')
            val funnel = out.substringAfter("@@FUNNEL@@").substringBefore("@@LOG@@")
            funnelOn = funnel.contains("Funnel on", true) && funnel.contains(":$MCP_PORT")
            log = out.substringAfter("@@LOG@@").lines().mapNotNull { l ->
                runCatching { JSONObject(l) }.getOrNull()?.let { AccessEntry(it.optLong("t") * 1000, it.optString("tool"), it.optString("client"), it.optBoolean("ok", true)) }
            }.reversed()
        } catch (e: Exception) {
            output = tr("Fehler") to friendlyError(e)
        }
        loading = false
    }

    val internet = bind == "127.0.0.1"
    val urlInternet = if (tsName.isNotBlank() && secret.isNotBlank()) "https://$tsName/$secret/mcp" else ""
    val urlHome = if (secret.isNotBlank()) "http://${device.host}:$MCP_PORT/$secret/mcp" else ""
    val url = if (internet) urlInternet else urlHome

    fun act(title: String, cmd: String) {
        output = title to null
        running = true
        scope.launch {
            val text = try {
                val r = client.exec(client.sudo("export LC_ALL=C; $cmd"), 180_000)
                if (r.ok) r.text.ifBlank { tr("Erledigt.") } else tr("Fehler (Exit ${r.code}):\n${r.text}")
            } catch (e: Exception) { tr("Fehler: ") + friendlyError(e) }
            output = title to text
            running = false
            refresh++
        }
    }

    /** Installiert bzw. stellt um: Server-Datei, Konfiguration (Schlüssel bleibt, außer [newKey]), Dienst, Freigabe */
    fun installCmd(internetMode: Boolean, newKey: Boolean = false): String {
        val user = shQuote(device.user)
        val confPy = """
import json, os, secrets, sys
p, bind, renew = sys.argv[1], sys.argv[2], sys.argv[3] == "1"
try:
    c = json.load(open(p))
except Exception:
    c = {}
if renew or len(c.get("secret", "")) < 16:
    c["secret"] = secrets.token_urlsafe(24)
c["bind"] = bind
c["port"] = $MCP_PORT
json.dump(c, open(p, "w"))
os.chmod(p, 0o600)
""".trimIndent()
        val unit = """
[Unit]
Description=PiCommand KI-Zugang (MCP)
After=network-online.target
Wants=network-online.target

[Service]
User=${device.user}
ExecStart=/usr/bin/env python3 $MCP_DIR/picommand_mcp.py
Restart=on-failure
RestartSec=5
NoNewPrivileges=yes
ProtectSystem=full
PrivateTmp=yes

[Install]
WantedBy=multi-user.target
""".trimIndent()
        val bindAddr = if (internetMode) "127.0.0.1" else "0.0.0.0"
        val sb = StringBuilder()
        sb.append("command -v python3 >/dev/null || { echo 'python3 fehlt'; exit 1; }; ")
        sb.append("H=\$(getent passwd $user | cut -d: -f6); [ -n \"\$H\" ] || { echo 'Benutzer nicht gefunden'; exit 1; }; ")
        sb.append("mkdir -p $MCP_DIR && ").append(b64Pipe(Scripts.get("picommand_mcp.py"))).append(" > $MCP_DIR/picommand_mcp.py && chmod 755 $MCP_DIR/picommand_mcp.py && ")
        sb.append("mkdir -p \"\$H/.picommand-mcp\" && chown $user \"\$H/.picommand-mcp\" && chmod 700 \"\$H/.picommand-mcp\" && ")
        sb.append("python3 -c ").append(shQuote(confPy)).append(" \"\$H/.picommand-mcp/config.json\" $bindAddr ${if (newKey) "1" else "0"} && ")
        sb.append("chown $user \"\$H/.picommand-mcp/config.json\" && ")
        sb.append(b64Pipe(unit)).append(" > /etc/systemd/system/$MCP_SERVICE.service && systemctl daemon-reload && ")
        sb.append("systemctl enable $MCP_SERVICE >/dev/null 2>&1; systemctl restart $MCP_SERVICE && sleep 2 && systemctl is-active $MCP_SERVICE; ")
        if (internetMode) {
            sb.append("if command -v tailscale >/dev/null; then echo; echo 'Tailscale Funnel:'; timeout 25 tailscale funnel --bg $MCP_PORT 2>&1; ")
            sb.append("else echo; echo 'Tailscale ist nicht installiert – bitte zuerst unter „Tailscale“ einrichten.'; fi; ")
        } else {
            // Freigabe übers Internet beenden, falls sie vorher an war; Firewall fürs Heimnetz öffnen
            sb.append("command -v tailscale >/dev/null && tailscale funnel --https=443 off >/dev/null 2>&1; ")
            sb.append("if command -v ufw >/dev/null && ufw status | grep -q 'Status: active'; then ")
            sb.append("NET=\$(ip -o -f inet addr show scope global | awk '{print \$4}' | head -1 | python3 -c 'import ipaddress,sys;print(ipaddress.ip_interface(sys.stdin.read().strip()).network)'); ")
            sb.append("[ -n \"\$NET\" ] && ufw allow from \"\$NET\" to any port $MCP_PORT proto tcp >/dev/null && echo \"Firewall: Port $MCP_PORT für \$NET freigegeben\"; fi; ")
        }
        return sb.toString()
    }

    fun copy(text: String) {
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, tr("Kopiert"), Toast.LENGTH_SHORT).show()
    }

    PiScaffold(
        title = tr("KI-Zugang"),
        subtitle = device.displayName,
        onBack = onBack,
        actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) } }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(tr("Verbinde deinen Pi mit einer KI wie Claude oder ChatGPT. Dann kannst du im Chat fragen: „Wie geht es meinem Pi?“ oder „Warum ist der Speicher so voll?“. Die KI kann den Pi nur ansehen, nichts verändern."),
                style = MaterialTheme.typography.bodySmall, color = Muted)

            if (!hasPython) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Text(tr("Auf diesem Gerät fehlt Python 3. Der KI-Zugang läuft nur auf Systemen mit Python (z. B. Raspberry Pi OS)."),
                        Modifier.padding(14.dp))
                }
            } else if (!installed || secret.isBlank()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(tr("Noch nicht eingerichtet"), fontWeight = FontWeight.SemiBold)
                        Text(tr("PiCommand installiert einen kleinen Dienst auf dem Pi (MCP-Server). Über ihn kann die KI Status, Gesundheit, Dienste, Logs, Docker, Speicher, Netzwerk und Updates abfragen."),
                            style = MaterialTheme.typography.bodySmall)
                        Button(enabled = !running, onClick = { setup = true }) { Text(tr("KI-Zugang einrichten")) }
                    }
                }
            } else {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (active) "✓ " + tr("KI-Zugang ist aktiv") else tr("KI-Zugang ist ausgeschaltet"),
                            color = if (active) PiGreen else Danger, fontWeight = FontWeight.SemiBold)
                        Text(if (internet) tr("Erreichbar aus dem Internet (Tailscale Funnel)") else tr("Nur im Heimnetz erreichbar"),
                            style = MaterialTheme.typography.bodySmall)
                        if (internet && !funnelOn) Text(
                            if (tsName.isBlank()) tr("Tailscale ist nicht eingerichtet. Richte es zuerst unter „Tailscale“ ein und tippe dann auf „Zugang ändern“.")
                            else tr("Die Freigabe übers Internet (Funnel) ist noch nicht aktiv. Tippe auf „Zugang ändern“ und folge dem Link, den Tailscale anzeigt."),
                            style = MaterialTheme.typography.bodySmall, color = Amber)
                        if (url.isNotBlank()) {
                            Text(tr("Adresse für die KI"), style = MaterialTheme.typography.labelMedium, color = Muted)
                            SelectionContainer { Text(url, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { copy(url) }) { Icon(Icons.Filled.ContentCopy, null); Text(tr("Kopieren"), Modifier.padding(start = 6.dp)) }
                            }
                            Text(tr("Die Adresse enthält deinen geheimen Schlüssel. Behandle sie wie ein Passwort."),
                                style = MaterialTheme.typography.bodySmall, color = Amber)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(enabled = !running, onClick = { setup = true }) { Text(tr("Zugang ändern")) }
                            TextButton(enabled = !running, onClick = { confirmRenew = true }) { Text(tr("Neuer Schlüssel")) }
                            if (active) TextButton(enabled = !running, onClick = {
                                act(tr("KI-Zugang ausschalten"), "systemctl disable --now $MCP_SERVICE; command -v tailscale >/dev/null && tailscale funnel --https=443 off >/dev/null 2>&1; echo OK")
                            }) { Text(tr("Ausschalten"), color = Danger) }
                            else TextButton(enabled = !running, onClick = { act(tr("KI-Zugang einschalten"), installCmd(internet)) }) { Text(tr("Einschalten")) }
                            TextButton(enabled = !running, onClick = { confirmRemove = true }) { Text(tr("Entfernen"), color = Danger) }
                        }
                    }
                }

                Text(tr("Mit welcher KI willst du dich verbinden?"), fontWeight = FontWeight.SemiBold)
                AiClient.entries.forEach { ai ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Row(Modifier.fillMaxWidth().clickable { guide = ai }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(tr(ai.title), fontWeight = FontWeight.SemiBold)
                                Text(when (ai) {
                                    AiClient.CLAUDE -> tr("Browser, Desktop und Handy-App")
                                    AiClient.CHATGPT -> tr("ChatGPT im Browser (Business, Enterprise, Edu)")
                                    AiClient.GEMINI -> tr("Gemini CLI am PC")
                                    AiClient.LOCAL -> tr("LM Studio, Open WebUI – ohne Cloud")
                                    AiClient.CODE -> tr("Claude Code, Cursor, VS Code")
                                }, style = MaterialTheme.typography.bodySmall, color = Muted)
                            }
                            if (ai.needsInternet && !internet) Text(tr("braucht Internet-Zugang"), style = MaterialTheme.typography.labelSmall, color = Amber)
                        }
                    }
                }

                Text(tr("Was die KI zuletzt abgefragt hat"), fontWeight = FontWeight.SemiBold)
                if (log.isEmpty()) Text(tr("Noch keine Abfragen."), style = MaterialTheme.typography.bodySmall, color = Muted)
                val fmt = remember { SimpleDateFormat("dd.MM. HH:mm", Locale.getDefault()) }
                log.take(30).forEach { e ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(fmt.format(Date(e.time)), style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(end = 10.dp))
                        Text(e.tool, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                            color = if (e.ok) MaterialTheme.colorScheme.onSurface else Danger, modifier = Modifier.weight(1f))
                    }
                }
            }
            TextButton(onClick = { onHelp("42-ki-zugang") }) { Text(tr("Anleitung: KI-Zugang")) }
        }
    }

    if (setup) {
        var internetMode by remember { mutableStateOf(if (installed) internet else tsName.isNotBlank()) }
        AlertDialog(
            onDismissRequest = { setup = false },
            title = { Text(tr("KI-Zugang einrichten")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Wie soll die KI den Pi erreichen?"), fontWeight = FontWeight.SemiBold)
                    FilterChip(selected = internetMode, onClick = { internetMode = true }, label = { Text(tr("Aus dem Internet (Tailscale Funnel)")) })
                    Text(tr("Nötig für Claude und ChatGPT – die rufen den Pi von ihren Servern aus auf. Braucht Tailscale auf dem Pi. Beim ersten Mal musst du „Funnel“ einmal über einen Link von Tailscale freigeben."),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                    FilterChip(selected = !internetMode, onClick = { internetMode = false }, label = { Text(tr("Nur im Heimnetz")) })
                    Text(tr("Für lokale KI (LM Studio, Open WebUI), Gemini CLI und Programmier-Tools im selben Netz. Der Pi ist dann nicht aus dem Internet erreichbar."),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                    if (internetMode && tsName.isBlank()) Text(tr("Tailscale ist auf diesem Pi noch nicht eingerichtet."), color = Amber, style = MaterialTheme.typography.bodySmall)
                    Text(tr("Die KI bekommt nur lesenden Zugriff: Sie kann nichts installieren, löschen oder neu starten."),
                        style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { setup = false; act(tr("KI-Zugang einrichten"), installCmd(internetMode)) }) { Text(tr("Einrichten")) }
            },
            dismissButton = { TextButton(onClick = { setup = false }) { Text(tr("Abbrechen")) } }
        )
    }

    if (confirmRenew) ConfirmDialog(tr("Neuen Schlüssel erzeugen?"),
        tr("Die bisherige Adresse funktioniert danach nicht mehr. Du musst die neue Adresse in deiner KI neu eintragen."),
        tr("Erneuern"), onConfirm = { confirmRenew = false; act(tr("Neuer Schlüssel"), installCmd(internet, newKey = true)) },
        onDismiss = { confirmRenew = false })

    if (confirmRemove) ConfirmDialog(tr("KI-Zugang entfernen?"),
        tr("Der Dienst, die Konfiguration und das Protokoll werden vom Pi gelöscht."), tr("Entfernen"), danger = true,
        onConfirm = {
            confirmRemove = false
            act(tr("KI-Zugang entfernen"), "systemctl disable --now $MCP_SERVICE >/dev/null 2>&1; command -v tailscale >/dev/null && tailscale funnel --https=443 off >/dev/null 2>&1; " +
                "rm -f /etc/systemd/system/$MCP_SERVICE.service $MCP_DIR/picommand_mcp.py; systemctl daemon-reload; " +
                "H=\$(getent passwd ${shQuote(device.user)} | cut -d: -f6); rm -rf \"\$H/.picommand-mcp\"; echo OK")
        }, onDismiss = { confirmRemove = false })

    guide?.let { ai -> AiGuideDialog(ai, url, internet, device.displayName, onCopy = { copy(it) }, onDismiss = { guide = null }) }
    output?.let { (t, text) -> OutputDialog(t, text, running, onDismiss = { if (!running) output = null }) }
}

@Composable
private fun AiGuideDialog(ai: AiClient, url: String, internet: Boolean, name: String, onCopy: (String) -> Unit, onDismiss: () -> Unit) {
    val u = url.ifBlank { "…" }
    val key = "picommand-" + name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "pi" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(ai.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ai.needsInternet && !internet) Text(
                    tr("Diese KI ruft den Pi von ihren eigenen Servern aus auf. Stell dafür oben unter „Zugang ändern“ auf „Aus dem Internet“ um."),
                    color = Amber, style = MaterialTheme.typography.bodySmall)
                val steps: List<String>
                val snippets: List<Pair<String, String>>
                when (ai) {
                    AiClient.CLAUDE -> {
                        steps = listOf(
                            (tr("claude.ai im Browser oder die Claude-App öffnen.")),
                            (tr("Einstellungen → Konnektoren → „Benutzerdefinierten Konnektor hinzufügen“.")),
                            (tr("Name: „PiCommand $name“, als URL die Adresse unten einfügen. Die erweiterten Einstellungen (OAuth) leer lassen.")),
                            (tr("Hinzufügen. Danach im Chat den Konnektor über das Werkzeug-Menü einschalten und fragen, z. B. „Wie geht es meinem Pi?“"))
                        )
                        snippets = listOf(tr("Adresse") to u)
                    }
                    AiClient.CHATGPT -> {
                        steps = listOf(
                            (tr("Laut OpenAI geht das derzeit nur mit ChatGPT Business, Enterprise oder Edu im Browser – nicht mit Free oder Plus.")),
                            (tr("Einstellungen → Apps & Konnektoren → Erweitert → Entwicklermodus einschalten.")),
                            (tr("„Erstellen“ wählen, Name „PiCommand $name“, als URL die Adresse unten, Authentifizierung „Keine“.")),
                            (tr("Im Chat den Konnektor auswählen und Fragen zum Pi stellen."))
                        )
                        snippets = listOf(tr("Adresse") to u)
                    }
                    AiClient.GEMINI -> {
                        steps = listOf(
                            (tr("Die Gemini-App selbst kann keine eigenen Server einbinden – das geht mit dem Gemini CLI am PC.")),
                            (tr("Die Datei ~/.gemini/settings.json öffnen (oder anlegen) und den Eintrag unten einfügen.")),
                            (tr("Gemini CLI starten und mit /mcp prüfen, ob „$key“ verbunden ist."))
                        )
                        snippets = listOf("settings.json" to "{\n  \"mcpServers\": {\n    \"$key\": { \"httpUrl\": \"$u\" }\n  }\n}")
                    }
                    AiClient.LOCAL -> {
                        steps = listOf(
                            (tr("Damit bleibt alles bei dir zu Hause – ohne Cloud. Das Modell muss Werkzeuge (Tool-Calling) können, z. B. Qwen oder Llama 3.1 und neuer.")),
                            (tr("LM Studio: Im Chat rechts „Programm“ → „mcp.json bearbeiten“ und den Eintrag unten einfügen.")),
                            (tr("Open WebUI: Admin-Einstellungen → Externe Werkzeuge → Server hinzufügen, Typ „MCP (Streamable HTTP)“, die Adresse eintragen, Authentifizierung „Keine“."))
                        )
                        snippets = listOf("LM Studio – mcp.json" to "{\n  \"mcpServers\": {\n    \"$key\": { \"url\": \"$u\" }\n  }\n}", tr("Adresse") to u)
                    }
                    AiClient.CODE -> {
                        steps = listOf(
                            (tr("Claude Code: den Befehl unten im Terminal ausführen.")),
                            (tr("Cursor: in ~/.cursor/mcp.json eintragen.")),
                            (tr("VS Code (Copilot): in .vscode/mcp.json im Projekt eintragen."))
                        )
                        snippets = listOf(
                            "Claude Code" to "claude mcp add --transport http $key $u",
                            "Cursor – mcp.json" to "{\n  \"mcpServers\": {\n    \"$key\": { \"url\": \"$u\" }\n  }\n}",
                            "VS Code – mcp.json" to "{\n  \"servers\": {\n    \"$key\": { \"type\": \"http\", \"url\": \"$u\" }\n  }\n}"
                        )
                    }
                }
                steps.forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodySmall) }
                snippets.forEach { (label, text) ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)) {
                        Column(Modifier.fillMaxWidth().padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(label, style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.weight(1f))
                                IconButton(enabled = url.isNotBlank(), onClick = { onCopy(text) }) { Icon(Icons.Filled.ContentCopy, tr("Kopieren")) }
                            }
                            SelectionContainer { Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
                Text(tr("Die Bezeichnungen in den Programmen können sich je nach Version leicht unterscheiden."),
                    style = MaterialTheme.typography.labelSmall, color = Muted)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } }
    )
}
