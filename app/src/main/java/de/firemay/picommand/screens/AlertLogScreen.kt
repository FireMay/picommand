package de.firemay.picommand.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.monitor.AlertLog
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Verlauf aller Warnungen (Monitor) und Pi-Meldungen (ntfy), neueste zuerst. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlertLogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AlertLog.load(context) }
    val all by AlertLog.entries.collectAsState()
    var device by remember { mutableStateOf<String?>(null) }
    var kindFilter by remember { mutableStateOf("all") }
    var confirmClear by remember { mutableStateOf(false) }
    val devices = all.map { it.deviceId to it.deviceName }.distinctBy { it.first }
    val shown = all.filter { (device == null || it.deviceId == device) && (kindFilter == "all" || (kindFilter == "msg") == (it.kind == "message")) }
    val dayFmt = SimpleDateFormat("EEEE, d. MMMM", Locale.getDefault())
    val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    PiScaffold(
        title = tr("Meldungs-Verlauf"),
        subtitle = tr("${all.size} Einträge"),
        onBack = onBack,
        actions = { if (all.isNotEmpty()) IconButton(onClick = { confirmClear = true }) { Icon(Icons.Filled.DeleteSweep, tr("Verlauf leeren")) } }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = kindFilter == "all", onClick = { kindFilter = "all" }, label = { Text(tr("Alles")) })
                    FilterChip(selected = kindFilter == "warn", onClick = { kindFilter = "warn" }, label = { Text(tr("Warnungen")) })
                    FilterChip(selected = kindFilter == "msg", onClick = { kindFilter = "msg" }, label = { Text(tr("Pi-Meldungen")) })
                }
                if (devices.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = device == null, onClick = { device = null }, label = { Text(tr("Alle Geräte")) })
                    devices.forEach { (id, name) -> FilterChip(selected = device == id, onClick = { device = id }, label = { Text(name) }) }
                }
            }
            if (shown.isEmpty()) item {
                Text(tr("Noch keine Meldungen. Hier erscheinen Warnungen der Überwachung (Temperatur, Unterspannung, offline …) und Nachrichten, die deine Pis schicken."),
                    color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            var lastDay = ""
            shown.forEachIndexed { idx, e ->
                val day = dayFmt.format(Date(e.time))
                if (day != lastDay) {
                    lastDay = day
                    val today = dayFmt.format(Date())
                    val yesterday = dayFmt.format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.time)
                    item(key = "d$day") {
                        Text(when (day) { today -> tr("Heute"); yesterday -> tr("Gestern"); else -> day },
                            style = MaterialTheme.typography.labelLarge, color = Muted, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                item(key = "e$idx-${e.time}") {
                    val color = when {
                        e.kind == "message" -> Color(0xFF64B5F6)
                        e.title.contains("online", true) -> PiGreen
                        e.kind.contains("offline") || e.kind.contains("volt") || e.kind.contains("temp") -> Danger
                        else -> Amber
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Top) {
                            androidx.compose.foundation.Canvas(Modifier.padding(top = 5.dp).size(10.dp)) { drawCircle(color) }
                            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                                Row {
                                    Text(e.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    Text(timeFmt.format(Date(e.time)), style = MaterialTheme.typography.labelMedium, color = Muted)
                                }
                                if (e.text.isNotBlank()) Text(e.text, style = MaterialTheme.typography.bodySmall)
                                Text(e.deviceName, style = MaterialTheme.typography.labelSmall, color = Muted)
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirmClear) {
        ConfirmDialog(tr("Verlauf leeren?"), if (device == null) tr("Alle Einträge werden gelöscht.") else tr("Alle Einträge dieses Geräts werden gelöscht."),
            tr("Leeren"), danger = true,
            onConfirm = { AlertLog.clear(context, device); confirmClear = false }, onDismiss = { confirmClear = false })
    }
}
