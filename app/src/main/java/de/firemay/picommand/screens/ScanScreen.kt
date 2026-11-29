package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.ssh.NetworkScanner
import de.firemay.picommand.ssh.ScanHost
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.Raspberry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun ipSortKey(ip: String): Int = ip.substringAfterLast('.').toIntOrNull() ?: 0

@Composable
fun ScanScreen(onBack: () -> Unit, onAdd: (host: String, name: String, port: Int) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val devices by DeviceStore.devices.collectAsState()
    val ownIp = remember { NetworkScanner.ownIpv4(context) }

    var subnet by remember { mutableStateOf(NetworkScanner.subnetOf(ownIp)) }
    var port by remember { mutableStateOf("22") }
    val found = remember { mutableStateListOf<ScanHost>() }
    var checked by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(254) }
    var running by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun start() {
        if (!NetworkScanner.isValidSubnet(subnet)) return
        found.clear()
        checked = 0
        finished = false
        running = true
        job = scope.launch {
            try {
                NetworkScanner.scan(
                    subnet = subnet,
                    port = port.toIntOrNull() ?: 22,
                    onProgress = { d, t ->
                        scope.launch(Dispatchers.Main) { checked = d; total = t }
                    },
                    onFound = { h ->
                        scope.launch(Dispatchers.Main) {
                            found.add(h)
                            found.sortWith(compareBy<ScanHost>({ !it.likelyPi }, { ipSortKey(it.ip) }))
                        }
                    }
                )
            } finally {
                withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) {
                    running = false
                    finished = true
                }
            }
        }
    }

    // Beim Öffnen direkt loslegen
    LaunchedEffect(Unit) { if (ownIp != null) start() }

    PiScaffold(
        title = tr("Netzwerk scannen"),
        subtitle = ownIp?.let { tr("Dein Handy: $it") } ?: tr("Kein WLAN erkannt"),
        onBack = onBack
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    subnet, { subnet = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text(tr("Netz (x.x.x)")) }, singleLine = true, enabled = !running,
                    isError = !NetworkScanner.isValidSubnet(subnet),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    port, { port = it.filter(Char::isDigit).take(5) },
                    label = { Text("Port") }, singleLine = true, enabled = !running,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(80.dp)
                )
            }
            Button(
                onClick = { if (running) job?.cancel() else start() },
                enabled = running || NetworkScanner.isValidSubnet(subnet),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Icon(if (running) Icons.Filled.Stop else Icons.Filled.Search, null)
                Text(if (running) tr("Scan stoppen") else tr("Scan starten"), Modifier.padding(start = 8.dp))
            }
            if (running || finished) {
                LinearProgressIndicator(
                    progress = { if (total > 0) checked.toFloat() / total else 0f },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                )
                Text(
                    if (running) tr("Prüfe $checked von $total Adressen … ${found.size} gefunden")
                    else tr("$checked Adressen geprüft · ${found.size} Gerät(e) mit SSH gefunden"),
                    color = Muted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
            LazyColumn(
                contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(found, key = { it.ip }) { h ->
                    val existing = devices.firstOrNull { it.host == h.ip || (h.hostname != null && it.host.equals(h.hostname, true)) }
                    HostCard(h, existing?.displayName) {
                        onAdd(h.ip, h.suggestedName, port.toIntOrNull() ?: 22)
                    }
                }
                if (finished && found.isEmpty()) {
                    item {
                        Text(
                            tr("Kein Gerät mit offenem SSH-Port gefunden. Ist SSH auf dem Pi aktiviert und ist dein Handy im selben WLAN?"),
                            color = Muted, modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HostCard(h: ScanHost, savedAs: String?, onAdd: () -> Unit) {
    val debian = h.banner?.contains("Debian", true) == true || h.banner?.contains("Ubuntu", true) == true
    Card(
        Modifier.fillMaxWidth().clickable(enabled = savedAs == null, onClick = onAdd),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).background(
                    if (h.likelyPi) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    CircleShape
                ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (h.likelyPi) Icons.Filled.DeveloperBoard else Icons.Filled.Computer, null,
                    tint = if (h.likelyPi) Raspberry else Muted
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(h.suggestedName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                    val tag = when {
                        h.likelyPi -> "Raspberry Pi"
                        debian -> tr("Linux – evtl. Pi")
                        else -> null
                    }
                    if (tag != null) {
                        Text(
                            tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (h.likelyPi) Raspberry else Muted,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(h.ip + (h.hostname?.let { " · $it" } ?: ""), color = Muted, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                h.banner?.let {
                    Text(it, fontFamily = FontFamily.Monospace, color = Muted, style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (savedAs != null) {
                Icon(Icons.Filled.CheckCircle, tr("Bereits gespeichert als $savedAs"), tint = PiGreen)
            } else {
                Icon(Icons.Filled.Add, tr("Hinzufügen"), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
