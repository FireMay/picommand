package de.firemay.picommand.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.MissingTool
import de.firemay.picommand.ui.MissingToolCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class TsState(
    val installed: Boolean,
    val backend: String = "",      // Running, NeedsLogin, Stopped, NoState
    val ip: String = "",
    val dnsName: String = "",
    val tailnet: String = "",
    val routes: List<String> = emptyList(),
    val exitNode: Boolean = false,
    val ssh: Boolean = false,
    val lan: String = "",
    val keyExpiry: String = ""
)

/** Tailscale auf dem Pi: installieren, anmelden, Subnet-Router/Exit-Node, Adresse für unterwegs in PiCommand eintragen. */
@Composable
fun TailscaleScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val devices by DeviceStore.devices.collectAsState()
    val cur = devices.firstOrNull { it.id == device.id } ?: device
    var state by remember { mutableStateOf<TsState?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    var loginUrl by remember { mutableStateOf<String?>(null) }
    var waitingLogin by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    LaunchedEffect(refresh) {
        loading = true
        try {
            val r = client.exec(
                "export LC_ALL=C; command -v tailscale >/dev/null || { echo '@@NOTS@@'; exit 0; }; " +
                    "tailscale status --json 2>/dev/null; echo '@@PREFS@@'; " + client.sudo("tailscale debug prefs 2>/dev/null") + "; echo '@@LAN@@'; " +
                    "ip -4 route | awk '/proto kernel/ && \$3 != \"tailscale0\" && \$1 ~ /\\// {print \$1; exit}'", 20_000
            )
            if (r.out.contains("@@NOTS@@")) { state = TsState(false); loading = false; return@LaunchedEffect }
            val st = runCatching { JSONObject(r.out.substringBefore("@@PREFS@@").let { it.substring(it.indexOf('{').coerceAtLeast(0)) }) }.getOrNull()
            val prefs = runCatching { JSONObject(r.out.substringAfter("@@PREFS@@").substringBefore("@@LAN@@").let { it.substring(it.indexOf('{').coerceAtLeast(0)) }) }.getOrNull()
            val self = st?.optJSONObject("Self")
            val ips = self?.optJSONArray("TailscaleIPs")
            val routes = prefs?.optJSONArray("AdvertiseRoutes")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            state = TsState(
                installed = true,
                backend = st?.optString("BackendState").orEmpty(),
                ip = ips?.let { a -> (0 until a.length()).map { a.getString(it) }.firstOrNull { !it.contains(':') } }.orEmpty(),
                dnsName = self?.optString("DNSName").orEmpty().trimEnd('.'),
                tailnet = st?.optJSONObject("CurrentTailnet")?.optString("Name").orEmpty(),
                routes = routes.filter { it != "0.0.0.0/0" && it != "::/0" },
                exitNode = routes.contains("0.0.0.0/0"),
                ssh = prefs?.optBoolean("RunSSH") ?: false,
                lan = r.out.substringAfter("@@LAN@@").trim(),
                keyExpiry = self?.optString("KeyExpiry").orEmpty()
            )
            error = null
        } catch (e: Exception) { error = friendlyError(e) }
        loading = false
    }

    // Nach der Anmeldung warten, bis der Pi verbunden ist – dann Adresse für unterwegs eintragen
    LaunchedEffect(waitingLogin) {
        if (!waitingLogin) return@LaunchedEffect
        repeat(60) {
            delay(4000)
            val r = runCatching { client.exec("tailscale ip -4 2>/dev/null", 10_000) }.getOrNull()
            val ip = r?.out?.trim()?.lines()?.firstOrNull { it.startsWith("100.") }
            if (ip != null) {
                DeviceStore.update(device.id) { it.copy(altHost = ip) }
                Toast.makeText(context, tr("Verbunden! $ip ist jetzt die Adresse für unterwegs."), Toast.LENGTH_LONG).show()
                waitingLogin = false; loginUrl = null; refresh++
                return@LaunchedEffect
            }
        }
        waitingLogin = false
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

    fun login() {
        running = true
        scope.launch {
            try {
                val r = client.exec(client.sudo(
                    "rm -f /tmp/picommand-ts.log; (nohup tailscale up --timeout=600s > /tmp/picommand-ts.log 2>&1 &); " +
                        "for i in 1 2 3 4 5 6 7 8 9 10; do sleep 1; grep -o 'https://login.tailscale.com/[A-Za-z0-9/]*' /tmp/picommand-ts.log && break; done; cat /tmp/picommand-ts.log"), 30_000)
                val url = Regex("https://login\\.tailscale\\.com/[A-Za-z0-9/]+").find(r.out)?.value
                if (url != null) { loginUrl = url; waitingLogin = true; open(url) }
                else { waitingLogin = true; output = tr("Tailscale verbinden") to r.text.ifBlank { tr("Kein Anmeldelink – evtl. ist der Pi schon angemeldet.") } }
            } catch (e: Exception) { error = friendlyError(e) }
            running = false
        }
    }

    PiScaffold(
        title = "Tailscale",
        subtitle = tr("Von überall erreichbar") + " · " + device.displayName,
        onBack = onBack,
        actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) } }
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, color = Danger) }
            Text(tr("Mit Tailscale erreichst du den Pi auch unterwegs – ohne Portfreigabe am Router. Auf dem Handy brauchst du dazu die Tailscale-App mit demselben Konto."),
                style = MaterialTheme.typography.bodySmall, color = Muted)
            val s = state
            when {
                s == null -> {}
                !s.installed -> MissingToolCard(
                    device,
                    MissingTool(
                        title = tr("Tailscale ist nicht installiert"),
                        text = tr("PiCommand installiert Tailscale mit dem offiziellen Skript. Danach meldest du den Pi mit einem Tipp in deinem Tailscale-Konto an."),
                        installLabel = tr("Tailscale installieren"),
                        installCmd = "command -v curl >/dev/null || (apt-get update -qq && apt-get install -y curl); curl -fsSL https://tailscale.com/install.sh | sh"
                    ),
                    onInstalled = { refresh++ }
                )
                s.backend != "Running" -> TsCard(tr("Pi anmelden")) {
                    Text(tr("Tippe auf „Anmelden“. Im Browser öffnet sich Tailscale – dort mit deinem Konto bestätigen. PiCommand trägt die neue Adresse danach automatisch als „Adresse unterwegs“ ein."),
                        style = MaterialTheme.typography.bodySmall)
                    if (waitingLogin) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(tr("Warte auf die Anmeldung …"), color = Amber)
                        loginUrl?.let { u -> TextButton(onClick = { open(u) }) { Text(tr("Anmeldeseite erneut öffnen")) } }
                    } else Button(enabled = !running, onClick = { login() }) { Text(tr("Anmelden")) }
                }
                else -> {
                    TsCard(tr("Verbunden")) {
                        Text("✓ " + tr("Tailscale läuft"), color = PiGreen, fontWeight = FontWeight.SemiBold)
                        Text(tr("Adresse: ${s.ip}"))
                        if (s.dnsName.isNotBlank()) Text(tr("Name: ${s.dnsName}"), style = MaterialTheme.typography.bodySmall, color = Muted)
                        if (s.tailnet.isNotBlank()) Text(tr("Konto/Tailnet: ${s.tailnet}"), style = MaterialTheme.typography.bodySmall, color = Muted)
                        if (cur.altHost == s.ip) Text(tr("✓ In PiCommand als Adresse für unterwegs eingetragen"), color = PiGreen, style = MaterialTheme.typography.bodySmall)
                        else OutlinedButton(onClick = {
                            DeviceStore.update(device.id) { it.copy(altHost = s.ip) }
                            Toast.makeText(context, tr("Eingetragen"), Toast.LENGTH_SHORT).show()
                        }) { Text(tr("Als Adresse für unterwegs eintragen")) }
                    }
                    TsCard(tr("Optionen")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(tr("Heimnetz freigeben (Subnet-Router)"))
                                Text(tr("Unterwegs auch andere Geräte im Heimnetz erreichen (${s.lan.ifBlank { "?" }}) – NAS, Router, weitere Pis."),
                                    style = MaterialTheme.typography.bodySmall, color = Muted)
                            }
                            Switch(checked = s.routes.isNotEmpty(), enabled = !running && s.lan.isNotBlank(), onCheckedChange = { on ->
                                val other = if (s.exitNode) "0.0.0.0/0,::/0" else ""
                                act(tr("Subnet-Router"),
                                    if (on) "printf 'net.ipv4.ip_forward = 1\\nnet.ipv6.conf.all.forwarding = 1\\n' > /etc/sysctl.d/99-picommand-tailscale.conf && sysctl -p /etc/sysctl.d/99-picommand-tailscale.conf >/dev/null && " +
                                        "tailscale set --advertise-routes=${listOf(s.lan, other).filter { it.isNotBlank() }.joinToString(",")} && echo '" +
                                        tr("Freigegeben. Jetzt noch in der Tailscale-Verwaltung beim Pi unter „Edit route settings“ die Route bestätigen.") + "'"
                                    else "tailscale set --advertise-routes=$other && echo OK")
                            })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(tr("Als Exit-Node anbieten"))
                                Text(tr("Unterwegs (z. B. im Hotel-WLAN) den gesamten Internetverkehr sicher über dein Zuhause leiten."),
                                    style = MaterialTheme.typography.bodySmall, color = Muted)
                            }
                            Switch(checked = s.exitNode, enabled = !running, onCheckedChange = { on ->
                                act(tr("Exit-Node"),
                                    "printf 'net.ipv4.ip_forward = 1\\nnet.ipv6.conf.all.forwarding = 1\\n' > /etc/sysctl.d/99-picommand-tailscale.conf && sysctl -p /etc/sysctl.d/99-picommand-tailscale.conf >/dev/null && " +
                                        "tailscale set --advertise-exit-node=$on && echo '" + (if (on) tr("Angeboten. Bitte in der Tailscale-Verwaltung bestätigen.") else "OK") + "'")
                            })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(tr("Tailscale SSH"))
                                Text(tr("Anmeldung per Tailscale-Konto statt Passwort – nur für Geräte in deinem Tailnet."),
                                    style = MaterialTheme.typography.bodySmall, color = Muted)
                            }
                            Switch(checked = s.ssh, enabled = !running, onCheckedChange = { on -> act(tr("Tailscale SSH"), "tailscale set --ssh=$on && echo OK") })
                        }
                    }
                    TsCard(tr("Wichtig")) {
                        Text(tr("Tailscale meldet Geräte standardmäßig nach einigen Monaten ab. Für einen Pi, der dauerhaft erreichbar sein soll, in der Verwaltung beim Gerät „Disable key expiry“ wählen."),
                            style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { open("https://login.tailscale.com/admin/machines") }) { Text(tr("Tailscale-Verwaltung")) }
                            TextButton(enabled = !running, onClick = { act(tr("Abmelden"), "tailscale logout && echo OK") }) { Text(tr("Abmelden"), color = Danger) }
                        }
                    }
                }
            }
        }
    }
    output?.let { (t, text) -> OutputDialog(t, text, running, onDismiss = { if (!running) output = null }) }
}

@Composable
private fun TsCard(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}
