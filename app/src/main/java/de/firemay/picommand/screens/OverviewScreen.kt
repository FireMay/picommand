package de.firemay.picommand.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.Icons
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStatus
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.data.StatusStore
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.isReachable
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.Raspberry
import de.firemay.picommand.ui.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Live-Übersicht aller Geräte mit Temperatur, CPU, RAM und Speicher. */
@Composable
fun OverviewScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val devices by DeviceStore.devices.collectAsState()
    val status = remember { mutableStateMapOf<String, DeviceStatus?>() }

    LaunchedEffect(devices.map { it.id }) {
        devices.forEach { d -> if (status[d.id] == null) status[d.id] = StatusStore.get(d.id) }
        devices.forEach { d ->
            launch {
                while (isActive) {
                    val s = measureLive(d)
                    status[d.id] = s
                    StatusStore.put(d.id, s)
                    delay(if (s.online) 5_000 else 15_000)
                }
            }
        }
    }

    var fleet by remember { mutableStateOf(false) }
    if (fleet) FleetDialog(onDismiss = { fleet = false })
    PiScaffold(
        title = tr("Übersicht"), subtitle = tr("${devices.size} Gerät(e) · aktualisiert alle 5 s"), onBack = onBack,
        actions = {
            if (devices.isNotEmpty()) IconButton(onClick = { fleet = true }) { Icon(Icons.Filled.DynamicFeed, tr("Mehrere Pis gleichzeitig")) }
        }
    ) { pad ->
        if (devices.isEmpty()) {
            Text(tr("Noch keine Geräte angelegt."), color = Muted, modifier = Modifier.padding(pad).padding(24.dp))
            return@PiScaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 260.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(devices, key = { it.id }) { d -> OverviewCard(d, status[d.id]) { onOpen(d.id) } }
        }
    }
}

private suspend fun measureLive(d: Device): DeviceStatus {
    if (!isReachable(d.host, d.port, 2500)) return DeviceStatus(online = false)
    return try {
        val r = SshManager.get(d).script("status.sh", timeoutMs = 15_000)
        val line = r.out.lines().firstOrNull { it.startsWith("STATUS|") }
            ?: return DeviceStatus(online = true, error = r.text.take(120))
        val p = line.split("|")
        DeviceStatus(
            online = true,
            temp = p.getOrNull(1)?.toDoubleOrNull()?.div(1000.0)?.takeIf { it > 0 },
            disk = p.getOrNull(2)?.trim()?.toIntOrNull(),
            throttled = p.getOrNull(3)?.trim()?.removePrefix("0x")?.toLongOrNull(16) ?: 0,
            cpu = p.getOrNull(4)?.trim()?.toIntOrNull(),
            mem = p.getOrNull(5)?.trim()?.toIntOrNull(),
            uptime = p.getOrNull(6)?.trim()?.toLongOrNull()
        )
    } catch (e: Exception) {
        DeviceStatus(online = true, error = friendlyError(e))
    }
}

@Composable
private fun OverviewCard(d: Device, s: DeviceStatus?, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (c, t) = when {
                    s == null -> Muted to tr("Prüfe …")
                    !s.online -> Danger to "Offline"
                    s.error != null -> Amber to tr("Fehler")
                    s.throttled and 0x1L != 0L -> Amber to tr("Unterspannung!")
                    else -> PiGreen to "Online"
                }
                Box(Modifier.size(10.dp).background(c, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(d.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                Text(t, color = c, style = MaterialTheme.typography.labelMedium)
            }
            when {
                s == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                !s.online -> Text(tr("${d.host} nicht erreichbar"), color = Muted, style = MaterialTheme.typography.bodySmall)
                s.error != null -> Text(s.error, color = Amber, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                else -> {
                    MiniBar("CPU", s.cpu?.let { "$it %" } ?: "–", (s.cpu ?: 0) / 100f, Raspberry)
                    val temp = s.temp
                    MiniBar(
                        tr("Temperatur"), temp?.let { String.format("%.1f °C", it) } ?: "–", ((temp ?: 0.0) / 85.0).toFloat(),
                        when {
                            (temp ?: 0.0) >= 80 -> Danger
                            (temp ?: 0.0) >= 70 -> Amber
                            else -> PiGreen
                        }
                    )
                    MiniBar("RAM", s.mem?.let { "$it %" } ?: "–", (s.mem ?: 0) / 100f, Color(0xFF4FC3F7))
                    MiniBar(tr("Speicher"), s.disk?.let { "$it %" } ?: "–", (s.disk ?: 0) / 100f,
                        if ((s.disk ?: 0) >= 90) Danger else Color(0xFFAED581))
                    s.uptime?.let {
                        Text(tr("Laufzeit ${formatDuration(it)}"), color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniBar(label: String, value: String, fraction: Float, color: Color) {
    Column {
        Row {
            Text(label, color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
        }
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round
        )
    }
}
