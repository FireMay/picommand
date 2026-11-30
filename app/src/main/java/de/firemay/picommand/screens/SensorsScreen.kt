package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.data.SensorConfig
import de.firemay.picommand.data.SensorType
import de.firemay.picommand.ssh.SshClient
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.fmt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.json.JSONObject

/** Ergebnis einer Sensorabfrage: Liste aus (Bezeichnung, Wert) oder Fehler */
data class SensorReading(val values: List<Pair<String, String>> = emptyList(), val error: String? = null, val missingLib: Boolean = false)

private suspend fun readSensor(client: SshClient, s: SensorConfig): SensorReading = try {
    if (s.type == SensorType.DS18B20) {
        val r = client.script("ds18b20.sh", timeoutMs = 20_000)
        val lines = r.out.lines().filter { it.isNotBlank() }
        if (lines.isEmpty() || lines.first().trim() == "NONE") {
            SensorReading(error = tr("Kein 1-Wire-Sensor gefunden."), missingLib = true)
        } else {
            SensorReading(lines.mapNotNull { l ->
                val p = l.trim().split(" ")
                val raw = p.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null
                p[0] to "${fmt(raw / 1000.0)} °C"
            })
        }
    } else {
        val cmd = client.pythonCommand("sensor.py", s.type.name, s.pin.toString(), s.address.ifBlank { "0x76" })
        val r = client.exec(cmd, 40_000)
        val jsonLine = r.out.lines().lastOrNull { it.trim().startsWith("{") }
        if (jsonLine == null) {
            SensorReading(error = r.text.ifBlank { tr("Keine Antwort (Exit ${r.code})") })
        } else {
            val o = JSONObject(jsonLine)
            if (o.has("error")) {
                SensorReading(error = o.getString("error"), missingLib = o.optBoolean("missing"))
            } else {
                val vals = mutableListOf<Pair<String, String>>()
                if (o.has("temperature") && !o.isNull("temperature")) vals += tr("Temperatur") to "${fmt(o.getDouble("temperature"))} °C"
                if (o.has("humidity") && !o.isNull("humidity")) vals += tr("Luftfeuchte") to "${fmt(o.getDouble("humidity"))} %"
                if (o.has("pressure") && !o.isNull("pressure")) vals += tr("Luftdruck") to tr("${fmt(o.getDouble("pressure"))} hPa")
                if (o.has("altitude") && !o.isNull("altitude")) vals += tr("Höhe (geschätzt)") to "${fmt(o.getDouble("altitude"), 0)} m"
                if (vals.isEmpty()) SensorReading(error = tr("Sensor lieferte keine Werte")) else SensorReading(vals)
            }
        }
    }
} catch (e: Exception) {
    SensorReading(error = friendlyError(e))
}

@Composable
fun SensorsScreen(device: Device, onBack: () -> Unit, onLedMatrix: () -> Unit = {}) {
    val client = SshManager.get(device)
    val readings = remember { mutableStateMapOf<String, SensorReading>() }
    var loading by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<SensorConfig?>(null) }
    val sensors = device.sensors

    LaunchedEffect(refresh, auto, sensors.map { it.id to it.type }) {
        do {
            if (sensors.isNotEmpty()) {
                loading = true
                coroutineScope {
                    sensors.map { s -> async { s.id to readSensor(client, s) } }.awaitAll()
                }.forEach { (id, r) -> readings[id] = r }
                loading = false
            }
            if (auto) delay(10_000)
        } while (auto && isActive)
    }

    PiScaffold(
        title = tr("Sensoren"),
        subtitle = device.displayName,
        onBack = onBack,
        actions = {
            IconButton(onClick = onLedMatrix) { Icon(Icons.Filled.GridOn, tr("Sense HAT: LED-Matrix")) }
            IconButton(onClick = { auto = !auto }) {
                Icon(if (auto) Icons.Filled.Pause else Icons.Filled.PlayArrow, tr("Automatisch alle 10 s"))
            }
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Jetzt messen")) }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = SensorConfig() },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Sensor") }
            )
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (sensors.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Filled.Thermostat, null, tint = MaterialTheme.colorScheme.primary)
                    Text(tr("Keine Sensoren"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
                    Text(
                        tr("Unterstützt: DS18B20, DHT11, DHT22, BMP180, BMP280, BME280 und Sense HAT."),
                        color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(sensors, key = { it.id }) { s ->
                        SensorCard(
                            s, readings[s.id],
                            onEdit = { editing = s },
                            onDelete = {
                                DeviceStore.update(device.id) { d -> d.copy(sensors = d.sensors.filterNot { it.id == s.id }) }
                            }
                        )
                    }
                }
            }
        }
    }

    editing?.let { s ->
        SensorEditDialog(s, onDismiss = { editing = null }) { updated ->
            DeviceStore.update(device.id) { d ->
                val list = d.sensors.toMutableList()
                val i = list.indexOfFirst { it.id == updated.id }
                if (i >= 0) list[i] = updated else list.add(updated)
                d.copy(sensors = list)
            }
            editing = null
            refresh++
        }
    }
}

@Composable
private fun SensorCard(s: SensorConfig, r: SensorReading?, onEdit: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.name.ifBlank { s.type.label }, fontWeight = FontWeight.SemiBold)
                    Text(
                        s.type.label + when {
                            s.type.usesPin -> tr(" · GPIO ${s.pin}")
                            s.type.usesAddress -> " · ${s.address}"
                            else -> ""
                        },
                        color = Muted, style = MaterialTheme.typography.bodySmall
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, tr("Menü")) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(tr("Bearbeiten")) }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                            onClick = { menu = false; onEdit() })
                        DropdownMenuItem(text = { Text(tr("Löschen"), color = Danger) }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = Danger) },
                            onClick = { menu = false; onDelete() })
                    }
                }
            }
            Column(Modifier.padding(end = 16.dp, top = 6.dp)) {
                when {
                    r == null -> Text(tr("Messe …"), color = Muted)
                    r.error != null -> {
                        Text(r.error, color = Amber)
                        if (r.missingLib) {
                            Text(tr("Einrichtung:"), style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.padding(top = 6.dp))
                            Text(s.type.installHint, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    else -> r.values.forEach { (label, value) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(label, color = Muted, modifier = Modifier.weight(1f))
                            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SensorEditDialog(initial: SensorConfig, onDismiss: () -> Unit, onSave: (SensorConfig) -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var type by remember { mutableStateOf(initial.type) }
    var pin by remember { mutableStateOf(initial.pin.toString()) }
    var address by remember { mutableStateOf(initial.address) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sensor") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text(tr("Name (z. B. Gewächshaus)")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                Text(tr("Typ"), style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.padding(top = 10.dp))
                SensorType.values().forEach { t ->
                    Row(Modifier.fillMaxWidth().clickable { type = t }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = type == t, onClick = { type = t })
                        Text(t.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (type.usesPin) {
                    OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(2) }, label = { Text(tr("GPIO (BCM)")) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                }
                if (type.usesAddress) {
                    OutlinedTextField(address, { address = it }, label = { Text(tr("I²C-Adresse (0x76 oder 0x77)")) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                }
                Text(type.installHint, color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(initial.copy(name = name.trim(), type = type, pin = pin.toIntOrNull() ?: 4, address = address.trim()))
            }) { Text(tr("Speichern")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) } }
    )
}
