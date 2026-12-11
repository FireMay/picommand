package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.ErrorCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class Proc(val pid: Int, val user: String, val cpu: Double, val mem: Double, val name: String, val args: String)

@Composable
fun ProcessesScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var procs by remember { mutableStateOf<List<Proc>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var auto by remember { mutableStateOf(true) }
    var sortByMem by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Proc?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(auto, sortByMem, refresh) {
        do {
            try {
                val sort = if (sortByMem) "-pmem" else "-pcpu"
                val r = client.exec("LC_ALL=C ps -eo pid=,user=,pcpu=,pmem=,comm=,args= --sort=$sort | head -n 150", 10_000)
                procs = r.out.lines().mapNotNull { line ->
                    val p = line.trim().split(Regex("\\s+"), limit = 6)
                    if (p.size < 5) null else Proc(
                        pid = p[0].toIntOrNull() ?: return@mapNotNull null,
                        user = p[1],
                        cpu = p[2].replace(',', '.').toDoubleOrNull() ?: 0.0,
                        mem = p[3].replace(',', '.').toDoubleOrNull() ?: 0.0,
                        name = p[4],
                        args = p.getOrElse(5) { "" }
                    )
                }.filterNot { (it.name == "ps" && it.args.startsWith("ps -eo pid=")) || (it.name == "head" && it.args == "head -n 150") }
                error = null
            } catch (e: Exception) {
                error = friendlyError(e)
            }
            loading = false
            if (auto) delay(3000)
        } while (auto && isActive)
    }

    fun kill(p: Proc, signal: String, useSudo: Boolean) {
        scope.launch {
            val cmd = "kill -$signal ${p.pid}"
            val msg = try {
                val r = client.exec(if (useSudo) client.sudo(cmd) else cmd)
                if (r.ok) tr("Signal $signal an ${p.name} gesendet") else tr("Fehler: ${r.text}")
            } catch (e: Exception) {
                friendlyError(e)
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            refresh++
        }
    }

    PiScaffold(
        title = tr("Prozesse"),
        subtitle = tr("${procs.size} angezeigt · ${device.displayName}"),
        onBack = onBack,
        actions = {
            IconButton(onClick = { auto = !auto }) {
                Icon(if (auto) Icons.Filled.Pause else Icons.Filled.PlayArrow, tr("Auto-Aktualisierung"))
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    filter, { filter = it }, singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    placeholder = { Text(tr("Filtern")) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(selected = !sortByMem, onClick = { sortByMem = false }, label = { Text("CPU") },
                    modifier = Modifier.padding(start = 8.dp))
                FilterChip(selected = sortByMem, onClick = { sortByMem = true }, label = { Text("RAM") },
                    modifier = Modifier.padding(start = 4.dp))
            }
            error?.let { ErrorCard(it, Modifier.padding(12.dp)) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text("PID", Modifier.width(60.dp), color = Muted, style = MaterialTheme.typography.labelSmall)
                Text(tr("Prozess"), Modifier.weight(1f), color = Muted, style = MaterialTheme.typography.labelSmall)
                Text(tr("CPU %"), Modifier.width(54.dp), color = Muted, style = MaterialTheme.typography.labelSmall)
                Text(tr("RAM %"), Modifier.width(54.dp), color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            val shown = procs.filter {
                filter.isBlank() || it.name.contains(filter, true) || it.args.contains(filter, true) || it.user.contains(filter, true)
            }
            LazyColumn {
                items(shown, key = { it.pid }) { p ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = p }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(p.pid.toString(), Modifier.width(60.dp), fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall)
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.user, color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                        Text(String.format("%.1f", p.cpu), Modifier.width(54.dp),
                            color = if (p.cpu > 50) Danger else MaterialTheme.colorScheme.onSurface)
                        Text(String.format("%.1f", p.mem), Modifier.width(54.dp))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                }
            }
        }
    }

    selected?.let { p ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(tr("${p.name} (PID ${p.pid})")) },
            text = {
                Column {
                    Text(tr("Benutzer: ${p.user}"))
                    Text(tr("CPU: ${p.cpu} %   RAM: ${p.mem} %"))
                    Text(p.args, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp))
                    val needsSudo = p.user != device.user
                    if (needsSudo) {
                        Text(tr("Gehört einem anderen Benutzer – wird mit sudo beendet."), color = Muted,
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { kill(p, "TERM", p.user != device.user); selected = null }) { Text(tr("Beenden")) }
                    TextButton(onClick = { kill(p, "KILL", p.user != device.user); selected = null }) {
                        Text(tr("Erzwingen (KILL)"), color = Danger)
                    }
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text(tr("Schließen")) } }
        )
    }
}
