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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.ErrorCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private val priorities = listOf("alle" to "", tr("Warnungen") to "4", tr("Fehler") to "3")
private val lineCounts = listOf(100, 300, 1000)

private fun lineColor(l: String): Color {
    val s = l.lowercase()
    return when {
        s.contains("error") || s.contains("failed") || s.contains("fehler") || s.contains("critical") -> Color(0xFFFF8A80)
        s.contains("warn") -> Color(0xFFFFD180)
        else -> Color(0xFFD7FFD0)
    }
}

@Composable
fun LogsScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var unit by remember { mutableStateOf("") }
    var appliedUnit by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var prio by remember { mutableStateOf("") }
    var count by remember { mutableIntStateOf(300) }
    var live by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    fun command(): String {
        val sb = StringBuilder("journalctl --no-pager -o short -n $count")
        if (appliedUnit.isNotBlank()) {
            val u = appliedUnit.trim().let { if (it.contains('.')) it else "$it.service" }
            sb.append(" -u ").append(shQuote(u))
        }
        if (prio.isNotBlank()) sb.append(" -p ").append(prio)
        return sb.toString()
    }

    LaunchedEffect(refresh, appliedUnit, prio, count, live) {
        do {
            loading = true
            try {
                var r = client.exec(command(), 20_000)
                if (r.out.isBlank() || r.out.contains("No journal files were opened", true) ||
                    r.err.contains("not seeing messages", true)) {
                    val r2 = client.exec(client.sudo(command()), 20_000)
                    if (r2.out.isNotBlank()) r = r2
                }
                lines = r.out.lines().filter { it.isNotBlank() }
                error = if (lines.isEmpty()) r.text.ifBlank { tr("Keine Einträge gefunden.") } else null
            } catch (e: Exception) {
                error = friendlyError(e)
            }
            loading = false
            if (live) delay(3000)
        } while (live && isActive)
    }

    val shown = if (search.isBlank()) lines else lines.filter { it.contains(search, true) }
    LaunchedEffect(shown.size) { if (shown.isNotEmpty()) listState.scrollToItem(shown.size - 1) }

    PiScaffold(
        title = "Logs",
        subtitle = (if (appliedUnit.isBlank()) tr("System-Journal") else appliedUnit) + " · ${device.displayName}",
        onBack = onBack,
        actions = {
            IconButton(onClick = { live = !live }) {
                Icon(if (live) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (live) tr("Live stoppen") else "Live")
            }
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (loading && !live) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    unit, { unit = it }, singleLine = true,
                    label = { Text(tr("Dienst (leer = alle)")) },
                    keyboardOptions = KeyboardOptions(autoCorrect = false, capitalization = KeyboardCapitalization.None),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { appliedUnit = unit.trim() }, modifier = Modifier.padding(top = 8.dp)) {
                    Icon(Icons.Filled.Search, tr("Anwenden"))
                }
            }
            OutlinedTextField(
                search, { search = it }, singleLine = true,
                label = { Text(tr("Text filtern")) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                priorities.forEach { (label, p) -> FilterChip(prio == p, { prio = p }, { Text(label) }) }
                lineCounts.forEach { n -> FilterChip(count == n, { count = n }, { Text(tr("$n Zeilen")) }) }
            }
            if (live) Text(tr("Live – aktualisiert alle 3 Sekunden"), color = Muted, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp))
            error?.let { ErrorCard(it, Modifier.padding(12.dp)) }
            Box(
                Modifier.weight(1f).fillMaxWidth().background(Color(0xFF0B0C0E)).padding(horizontal = 6.dp)
            ) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(shown) { l ->
                        Text(
                            l, color = lineColor(l), fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                            lineHeight = 14.sp, modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
