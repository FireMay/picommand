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
import androidx.compose.material3.Button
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
import de.firemay.picommand.data.Device
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.MissingTool
import de.firemay.picommand.ui.MissingToolCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch

/** Ein Port, auf dem gerade ein Programm lauscht */
private data class Listen(val port: Int, val proto: String, val process: String)

private fun knownName(port: Int, proc: String): String = when (port) {
    22 -> "SSH"; 53 -> "DNS"; 80 -> "Web (HTTP)"; 443 -> "Web (HTTPS)"; 445, 139 -> "Samba"; 1883 -> "MQTT"; 8123 -> "Home Assistant"
    8096 -> "Jellyfin"; 1880 -> "Node-RED"; 3000 -> "Web"; 5900 -> "VNC"; 9443 -> "Portainer"; 8384 -> "Syncthing"
    else -> proc.ifBlank { "?" }
}

/** Firewall (ufw) mit sicheren Standardregeln und Fail2ban gegen Passwort-Raten. */
@Composable
fun FirewallScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    var hasUfw by remember { mutableStateOf<Boolean?>(null) }
    var ufwActive by remember { mutableStateOf(false) }
    var rules by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var listens by remember { mutableStateOf<List<Listen>>(emptyList()) }
    var lan by remember { mutableStateOf("") }
    var hasF2b by remember { mutableStateOf<Boolean?>(null) }
    var banned by remember { mutableStateOf<List<String>>(emptyList()) }
    var f2bTotal by remember { mutableStateOf("") }
    var wizard by remember { mutableStateOf(false) }
    var confirmOff by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        loading = true
        try {
            val r = client.exec(client.sudo(
                "export LC_ALL=C; command -v ufw >/dev/null && echo '@@UFW@@'; ufw status numbered 2>/dev/null; echo '@@LISTEN@@'; " +
                    "ss -Hlntup 2>/dev/null | awk '{print \$1\" \"\$5\" \"\$7}'; echo '@@LAN@@'; " +
                    "ip -4 route | awk '/proto kernel/ && \$3 != \"tailscale0\" && \$3 !~ /docker|br-|veth/ {print \$1; exit}'; echo '@@F2B@@'; " +
                    "command -v fail2ban-client >/dev/null && echo '@@HASF2B@@' && fail2ban-client status sshd 2>/dev/null"), 25_000)
            val ufwPart = r.out.substringBefore("@@LISTEN@@")
            hasUfw = ufwPart.contains("@@UFW@@")
            ufwActive = ufwPart.contains("Status: active")
            rules = Regex("""^\[\s*(\d+)]\s+(.+)$""", RegexOption.MULTILINE).findAll(ufwPart).map { it.groupValues[1].toInt() to it.groupValues[2].trim() }.toList()
            listens = r.out.substringAfter("@@LISTEN@@").substringBefore("@@LAN@@").lines().mapNotNull { l ->
                val p = l.trim().split(' ')
                if (p.size < 2) return@mapNotNull null
                val addr = p[1]
                if (addr.startsWith("127.") || addr.startsWith("[::1]")) return@mapNotNull null
                val port = addr.substringAfterLast(':').toIntOrNull() ?: return@mapNotNull null
                val proc = Regex("""\("([^"]+)"""").find(p.getOrElse(2) { "" })?.groupValues?.get(1).orEmpty()
                Listen(port, p[0], proc)
            }.distinctBy { it.port to it.proto }.sortedBy { it.port }
            lan = r.out.substringAfter("@@LAN@@").substringBefore("@@F2B@@").trim()
            val f = r.out.substringAfter("@@F2B@@")
            hasF2b = f.contains("@@HASF2B@@")
            banned = Regex("""Banned IP list:\s*(.*)""").find(f)?.groupValues?.get(1)?.trim()?.split(Regex("\\s+"))?.filter { it.isNotBlank() } ?: emptyList()
            f2bTotal = Regex("""Total banned:\s*(\d+)""").find(f)?.groupValues?.get(1).orEmpty()
        } catch (e: Exception) {
            output = tr("Fehler") to friendlyError(e)
        }
        loading = false
    }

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

    PiScaffold(
        title = tr("Firewall & Schutz"),
        subtitle = device.displayName,
        onBack = onBack,
        actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) } }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

            // ----- Firewall -----
            when (hasUfw) {
                null -> {}
                false -> MissingToolCard(
                    device,
                    MissingTool(
                        title = tr("Firewall (ufw) ist nicht installiert"),
                        text = tr("Die Firewall lässt nur die Verbindungen zu, die du erlaubst. Alles andere aus dem Netz wird abgewiesen."),
                        installLabel = tr("Firewall installieren"),
                        installCmd = "apt-get install -y ufw || (apt-get update -qq && apt-get install -y ufw)"
                    ),
                    onInstalled = { refresh++ }
                )
                true -> FwCard(tr("Firewall")) {
                    Text(if (ufwActive) "✓ " + tr("Firewall ist aktiv") else tr("Firewall ist aus"), color = if (ufwActive) PiGreen else Amber, fontWeight = FontWeight.SemiBold)
                    if (ufwActive) {
                        rules.forEach { (n, rule) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(rule, Modifier.weight(1f), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                                TextButton(enabled = !running, onClick = { act(tr("Regel löschen"), "ufw --force delete $n") }) { Text(tr("Löschen"), color = Danger) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled = !running, onClick = { wizard = true }) { Text(tr("Regeln neu einrichten")) }
                            TextButton(enabled = !running, onClick = { confirmOff = true }) { Text(tr("Ausschalten"), color = Danger) }
                        }
                    } else {
                        Text(tr("Der Assistent erlaubt SSH immer zuerst, damit du dich nicht aussperrst. Danach wählst du, welche Dienste erreichbar bleiben."),
                            style = MaterialTheme.typography.bodySmall, color = Muted)
                        Button(enabled = !running, onClick = { wizard = true }) { Text(tr("Firewall einrichten")) }
                    }
                    Text(tr("Hinweis: Docker-Container mit freigegebenen Ports umgehen ufw. Sie bleiben trotzdem erreichbar."),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }

            // ----- Fail2ban -----
            when (hasF2b) {
                null -> {}
                false -> MissingToolCard(
                    device,
                    MissingTool(
                        title = tr("Fail2ban ist nicht installiert"),
                        text = tr("Fail2ban sperrt Angreifer automatisch, die mehrfach falsche SSH-Passwörter probieren – für 10 Minuten nach 5 Fehlversuchen."),
                        installLabel = tr("Fail2ban installieren"),
                        installCmd = "(apt-get install -y fail2ban || (apt-get update -qq && apt-get install -y fail2ban)) && " +
                            "mkdir -p /etc/fail2ban/jail.d && printf '[sshd]\\nenabled = true\\nbackend = systemd\\nmaxretry = 5\\nbantime = 10m\\n' > /etc/fail2ban/jail.d/picommand.conf && " +
                            "systemctl enable --now fail2ban && systemctl restart fail2ban"
                    ),
                    onInstalled = { refresh++ }
                )
                true -> FwCard("Fail2ban") {
                    Text("✓ " + tr("Schützt SSH vor Passwort-Raten"), color = PiGreen, fontWeight = FontWeight.SemiBold)
                    if (f2bTotal.isNotBlank()) Text(tr("Bisher gesperrt: $f2bTotal"), style = MaterialTheme.typography.bodySmall, color = Muted)
                    if (banned.isEmpty()) Text(tr("Zurzeit ist niemand gesperrt."), style = MaterialTheme.typography.bodySmall)
                    banned.forEach { ip ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(ip, Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                            TextButton(enabled = !running, onClick = { act(tr("Entsperren"), "fail2ban-client set sshd unbanip $ip") }) { Text(tr("Entsperren")) }
                        }
                    }
                    Text(tr("Hast du dich selbst ausgesperrt (z. B. Passwort mehrfach falsch), warte 10 Minuten oder entsperre deine Adresse hier von einem anderen Gerät."),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
    }

    if (wizard) {
        val allow = remember { mutableStateMapOf<Int, Boolean>().apply { listens.forEach { put(it.port, true) } } }
        var onlyLan by remember { mutableStateOf(true) }
        var extra by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { wizard = false },
            title = { Text(tr("Firewall einrichten")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("Eingehend wird alles blockiert, außer:"), style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(true, null, enabled = false)
                        Text(tr("SSH (Port ${device.port}) – immer erlaubt, damit PiCommand dich nicht aussperrt"), style = MaterialTheme.typography.bodySmall)
                    }
                    listens.filter { it.port != device.port }.forEach { l ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(allow[l.port] == true, { allow[l.port] = it })
                            Text("${knownName(l.port, l.process)} · ${l.port}/${l.proto.removeSuffix("6")}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(extra, { extra = it.filter { c -> c.isDigit() || c == ',' || c == ' ' } }, singleLine = true,
                        label = { Text(tr("Weitere Ports (z. B. 8080, 9000)")) })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(onlyLan, { onlyLan = it })
                        Text(tr("Nur aus dem Heimnetz (${lan.ifBlank { "?" }}) und Tailscale erlauben"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    wizard = false
                    val ports = (listens.filter { allow[it.port] == true && it.port != device.port }.map { it.port to it.proto.removeSuffix("6") } +
                        extra.split(',', ' ').mapNotNull { it.trim().toIntOrNull() }.map { it to "any" }).distinctBy { it.first }
                    val src = if (onlyLan && lan.isNotBlank()) "from $lan to any port" else "port"
                    val cmd = buildString {
                        append("ufw --force reset >/dev/null && ufw default deny incoming && ufw default allow outgoing && ")
                        // SSH zuerst – aus Heimnetz und überall (sonst Aussperren über Tailscale/unterwegs möglich)
                        append("ufw allow ${device.port}/tcp comment 'SSH (PiCommand)' && ")
                        ports.forEach { (p, proto) ->
                            val pr = if (proto == "tcp" || proto == "udp") " proto $proto" else ""
                            append(if (src == "port") "ufw allow $p${if (pr.isNotBlank()) "/$proto" else ""} && " else "ufw allow $src $p$pr && ")
                        }
                        if (onlyLan) append("(ip link show tailscale0 >/dev/null 2>&1 && ufw allow in on tailscale0 || true) && ")
                        append("ufw --force enable && ufw status verbose")
                    }
                    act(tr("Firewall einrichten"), cmd)
                }) { Text(tr("Einschalten")) }
            },
            dismissButton = { TextButton(onClick = { wizard = false }) { Text(tr("Abbrechen")) } }
        )
    }
    if (confirmOff) {
        ConfirmDialog(tr("Firewall ausschalten?"), tr("Dann sind alle Dienste wieder ungefiltert aus dem Netz erreichbar."), tr("Ausschalten"), danger = true,
            onConfirm = { confirmOff = false; act(tr("Firewall ausschalten"), "ufw disable") }, onDismiss = { confirmOff = false })
    }
    output?.let { (t, text) -> OutputDialog(t, text, running, onDismiss = { if (!running) output = null }) }
}

@Composable
private fun FwCard(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}
