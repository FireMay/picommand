package de.firemay.picommand.screens

import de.firemay.picommand.ssh.b64Pipe
import de.firemay.picommand.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.b64
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch
import java.util.UUID

/** Markierung für deaktivierte Einträge, damit wir sie von normalen Kommentaren unterscheiden */
private const val OFF = "#PICOMMAND-AUS# "

/** Eine Zeile der crontab. Nicht erkannte Zeilen (Variablen, Kommentare) bleiben unverändert erhalten. */
private data class CronLine(
    val id: String = UUID.randomUUID().toString(),
    val raw: String = "",
    val schedule: String = "",
    val command: String = "",
    val comment: String = "",
    val enabled: Boolean = true,
    val isJob: Boolean = false
)

private val SPECIAL = setOf("@reboot", "@yearly", "@annually", "@monthly", "@weekly", "@daily", "@midnight", "@hourly")

private fun parseJob(line: String): Pair<String, String>? {
    val t = line.trim()
    if (t.isEmpty() || t.startsWith("#")) return null
    val first = t.split(Regex("\\s+"), limit = 2)
    if (first[0] in SPECIAL) return if (first.size == 2) first[0] to first[1].trim() else null
    if (first[0].contains('=')) return null
    val parts = t.split(Regex("\\s+"), limit = 6)
    if (parts.size < 6) return null
    val sched = parts.take(5)
    if (!sched.all { it.matches(Regex("[0-9*/,\\-A-Za-z]+")) }) return null
    return sched.joinToString(" ") to parts[5].trim()
}

private fun parseCrontab(text: String): List<CronLine> {
    val out = mutableListOf<CronLine>()
    for (l in text.lines()) {
        val enabled = !l.startsWith(OFF)
        val job = parseJob(if (enabled) l else l.removePrefix(OFF))
        if (job == null) {
            out += CronLine(raw = l)
            continue
        }
        // Ein eigener Kommentar direkt darüber wird als Beschreibung übernommen
        var comment = ""
        val prev = out.lastOrNull()
        if (prev != null && !prev.isJob && !prev.raw.startsWith(OFF)) {
            val c = prev.raw.trim()
            val inner = c.removePrefix("#").trim()
            if (c.startsWith("#") && inner.isNotEmpty() && !c.startsWith("# m h") && parseJob(inner) == null) {
                comment = inner
                out.removeAt(out.size - 1)
            }
        }
        out += CronLine(raw = l, schedule = job.first, command = job.second, comment = comment, enabled = enabled, isJob = true)
    }
    while (out.isNotEmpty() && !out.last().isJob && out.last().raw.isBlank()) out.removeAt(out.size - 1)
    return out
}

private fun render(lines: List<CronLine>): String = lines.joinToString("\n") { c ->
    if (!c.isJob) c.raw else buildString {
        if (c.comment.isNotBlank()) append("# ").append(c.comment.replace("\n", " ")).append("\n")
        if (!c.enabled) append(OFF)
        append(c.schedule).append(" ").append(c.command)
    }
} + "\n"

private val DAYS = listOf(tr("Sonntag"), tr("Montag"), tr("Dienstag"), tr("Mittwoch"), tr("Donnerstag"), tr("Freitag"), tr("Samstag"))

/** Beschreibt einen Zeitplan in verständlichem Deutsch. */
private fun describe(s: String): String {
    when (s) {
        "@reboot" -> return tr("Bei jedem Systemstart")
        "@hourly" -> return tr("Stündlich")
        "@daily", "@midnight" -> return tr("Täglich um 00:00")
        "@weekly" -> return tr("Wöchentlich (Sonntag 00:00)")
        "@monthly" -> return tr("Monatlich (am 1. um 00:00)")
        "@yearly", "@annually" -> return tr("Jährlich (1. Januar 00:00)")
    }
    val f = s.split(" ")
    if (f.size != 5) return s
    val (m, h, dom, mon, dow) = f
    fun two(x: String) = x.padStart(2, '0')
    val time = if (m.toIntOrNull() != null && h.toIntOrNull() != null) "${two(h)}:${two(m)}" else null
    return when {
        s == "* * * * *" -> tr("Jede Minute")
        m.startsWith("*/") && h == "*" && dom == "*" && mon == "*" && dow == "*" -> tr("Alle ${m.drop(2)} Minuten")
        m.toIntOrNull() != null && h == "*" && dom == "*" && mon == "*" && dow == "*" -> tr("Stündlich zur Minute $m")
        m.toIntOrNull() != null && h.startsWith("*/") && dom == "*" && mon == "*" && dow == "*" -> tr("Alle ${h.drop(2)} Stunden (Minute $m)")
        time != null && dom == "*" && mon == "*" && dow == "*" -> tr("Täglich um $time")
        time != null && dom == "*" && mon == "*" && dow == "1-5" -> tr("Montag bis Freitag um $time")
        time != null && dom == "*" && mon == "*" && dow.toIntOrNull() != null -> tr("Jeden ${DAYS[dow.toInt() % 7]} um $time")
        time != null && dom == "*" && mon == "*" && dow.matches(Regex("[0-7](,[0-7])+")) ->
            dow.split(",").joinToString(", ") { DAYS[it.toInt() % 7].take(2) } + tr(" um $time")
        time != null && dom.toIntOrNull() != null && mon == "*" && dow == "*" -> tr("Monatlich am $dom. um $time")
        else -> tr("Zeitplan: $s")
    }
}

@Composable
fun CronScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    var root by remember { mutableStateOf(false) }
    var lines by remember { mutableStateOf<List<CronLine>>(emptyList()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var edit by remember { mutableStateOf<CronLine?>(null) }
    var output by remember { mutableStateOf<Pair<String, String>?>(null) }
    var reload by remember { mutableStateOf(0) }

    fun cmd(c: String) = if (root) client.sudo(c) else c

    LaunchedEffect(root, reload) {
        busy = tr("Lade Zeitpläne …")
        error = null
        try {
            val r = client.exec(cmd("crontab -l 2>/dev/null; true"), 15_000)
            lines = parseCrontab(r.out)
        } catch (e: Exception) {
            error = friendlyError(e)
        } finally {
            busy = null
        }
    }

    fun store(newLines: List<CronLine>) {
        busy = tr("Speichere …")
        error = null
        scope.launch {
            try {
                val r = client.exec(cmd(b64Pipe(render(newLines)) + " | crontab - && echo '@@OK@@'"), 20_000)
                if (!r.out.contains("@@OK@@")) throw IllegalStateException(r.text.ifBlank { "crontab konnte nicht gespeichert werden" })
                reload++
            } catch (e: Exception) {
                error = friendlyError(e)
                busy = null
            }
        }
    }

    val jobs = lines.filter { it.isJob }
    PiScaffold(
        title = tr("Zeitpläne (Cron)"), subtitle = device.displayName, onBack = onBack,
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { edit = CronLine(isJob = true, schedule = "0 3 * * *") },
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text(tr("Neuer Zeitplan")) })
        }
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(!root, { root = false }, { Text(tr("Benutzer ${device.user}")) })
                    FilterChip(root, { root = true }, { Text("root (sudo)") })
                }
            }
            busy?.let { item { LinearProgressIndicator(Modifier.fillMaxWidth()) } }
            error?.let { item { Text(it, color = Danger) } }
            if (busy == null && jobs.isEmpty() && error == null) {
                item {
                    Text(tr("Noch keine Zeitpläne. Damit kannst du Befehle automatisch ausführen lassen – ") +
                            tr("z. B. nachts ein Backup, wöchentlich Updates oder ein Skript bei jedem Start."),
                        color = Muted, modifier = Modifier.padding(vertical = 12.dp))
                }
            }
            items(jobs, key = { it.id }) { j ->
                Card(
                    Modifier.fillMaxWidth().clickable { edit = j },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(j.comment.ifBlank { describe(j.schedule) }, style = MaterialTheme.typography.titleSmall,
                                color = if (j.enabled) Color.Unspecified else Muted)
                            if (j.comment.isNotBlank()) Text(describe(j.schedule), color = if (j.enabled) PiGreen else Muted,
                                style = MaterialTheme.typography.bodySmall)
                            Text(j.command, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Muted,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = {
                            busy = tr("Führe aus …")
                            scope.launch {
                                output = try {
                                    j.command to client.exec(cmd(j.command.replace("\\%", "%")) + " 2>&1", 120_000).text.ifBlank { tr("(keine Ausgabe)") }
                                } catch (e: Exception) { j.command to friendlyError(e) }
                                busy = null
                            }
                        }) { Icon(Icons.Filled.PlayArrow, tr("Jetzt testen")) }
                        Switch(j.enabled, { on -> store(lines.map { if (it.id == j.id) it.copy(enabled = on) else it }) },
                            modifier = Modifier.padding(end = 8.dp))
                    }
                }
            }
            item { Text("", Modifier.padding(bottom = 80.dp)) }
        }
    }

    edit?.let { e ->
        CronDialog(
            initial = e,
            isNew = lines.none { it.id == e.id },
            onSave = { n ->
                edit = null
                store(if (lines.any { it.id == n.id }) lines.map { if (it.id == n.id) n else it } else lines + n)
            },
            onDelete = { edit = null; store(lines.filterNot { it.id == e.id }) },
            onDismiss = { edit = null }
        )
    }

    output?.let { (c, o) ->
        AlertDialog(
            onDismissRequest = { output = null },
            title = { Text(tr("Ergebnis")) },
            text = {
                Column {
                    Text(c, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Muted)
                    Text(o, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color(0xFFD7FFD0),
                        modifier = Modifier.padding(top = 6.dp).fillMaxWidth().heightIn(max = 360.dp)
                            .background(Color(0xFF0B0C0E), RoundedCornerShape(8.dp)).padding(8.dp)
                            .verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = { TextButton(onClick = { output = null }) { Text("OK") } }
        )
    }
}

@Composable
private fun CronDialog(initial: CronLine, isNew: Boolean, onSave: (CronLine) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    // Zeitplan vorbelegen
    val f = initial.schedule.split(" ")
    val guess = when {
        initial.schedule == "@reboot" -> "boot"
        f.size == 5 && f[0].startsWith("*/") && f.drop(1).all { it == "*" } -> "min"
        f.size == 5 && f[0].toIntOrNull() != null && f[1] == "*" && f.drop(2).all { it == "*" } -> "hour"
        f.size == 5 && f[0].toIntOrNull() != null && f[1].toIntOrNull() != null && f[2] == "*" && f[3] == "*" && f[4] == "*" -> "day"
        f.size == 5 && f[0].toIntOrNull() != null && f[1].toIntOrNull() != null && f[2] == "*" && f[3] == "*" && f[4].matches(Regex("[0-7](,[0-7])*")) -> "week"
        f.size == 5 && f[0].toIntOrNull() != null && f[1].toIntOrNull() != null && f[2].toIntOrNull() != null && f[3] == "*" && f[4] == "*" -> "month"
        else -> "custom"
    }
    var mode by remember { mutableStateOf(guess) }
    var every by remember { mutableStateOf(if (guess == "min") f[0].drop(2) else "15") }
    var minute by remember { mutableStateOf(if (guess in setOf("hour", "day", "week", "month")) f[0] else "0") }
    var hour by remember { mutableStateOf(if (guess in setOf("day", "week", "month")) f[1] else "3") }
    var days by remember { mutableStateOf(if (guess == "week") f[4].split(",").map { it.toInt() % 7 }.toSet() else setOf(1)) }
    var dom by remember { mutableStateOf(if (guess == "month") f[2] else "1") }
    var custom by remember { mutableStateOf(initial.schedule) }
    var command by remember { mutableStateOf(initial.command) }
    var comment by remember { mutableStateOf(initial.comment) }

    fun num(s: String, max: Int) = s.toIntOrNull()?.takeIf { it in 0..max }
    val schedule: String? = when (mode) {
        "boot" -> "@reboot"
        "min" -> num(every, 59)?.takeIf { it > 0 }?.let { "*/$it * * * *" }
        "hour" -> num(minute, 59)?.let { "$it * * * *" }
        "day" -> if (num(minute, 59) != null && num(hour, 23) != null) "${minute.toInt()} ${hour.toInt()} * * *" else null
        "week" -> if (num(minute, 59) != null && num(hour, 23) != null && days.isNotEmpty())
            "${minute.toInt()} ${hour.toInt()} * * ${days.sorted().joinToString(",")}" else null
        "month" -> if (num(minute, 59) != null && num(hour, 23) != null && (dom.toIntOrNull() ?: 0) in 1..31)
            "${minute.toInt()} ${hour.toInt()} ${dom.toInt()} * *" else null
        else -> custom.trim().takeIf { parseJob("$it x") != null }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) tr("Neuer Zeitplan") else tr("Zeitplan bearbeiten")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(comment, { comment = it }, label = { Text(tr("Beschreibung (optional)")) }, singleLine = true,
                    placeholder = { Text(tr("z. B. Nächtliches Backup")) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(command, { command = it }, label = { Text(tr("Befehl")) },
                    placeholder = { Text("/home/pi/backup.sh") }, modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                Text(tr("Wann?"), style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("min" to tr("Alle X Min."), "hour" to tr("Stündlich"), "day" to tr("Täglich"), "week" to tr("Wöchentlich"),
                        "month" to tr("Monatlich"), "boot" to tr("Beim Start"), "custom" to tr("Eigener")).forEach { (k, l) ->
                        FilterChip(mode == k, { mode = k }, { Text(l) })
                    }
                }
                val numKb = KeyboardOptions(keyboardType = KeyboardType.Number)
                when (mode) {
                    "min" -> OutlinedTextField(every, { every = it.filter(Char::isDigit).take(2) }, label = { Text(tr("Alle … Minuten")) },
                        singleLine = true, keyboardOptions = numKb, modifier = Modifier.width(160.dp))
                    "hour" -> OutlinedTextField(minute, { minute = it.filter(Char::isDigit).take(2) }, label = { Text(tr("Zur Minute")) },
                        singleLine = true, keyboardOptions = numKb, modifier = Modifier.width(160.dp))
                    "day", "week", "month" -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (mode == "month") OutlinedTextField(dom, { dom = it.filter(Char::isDigit).take(2) }, label = { Text(tr("Tag")) },
                                singleLine = true, keyboardOptions = numKb, modifier = Modifier.width(70.dp))
                            OutlinedTextField(hour, { hour = it.filter(Char::isDigit).take(2) }, label = { Text(tr("Std.")) },
                                singleLine = true, keyboardOptions = numKb, modifier = Modifier.width(70.dp))
                            Text(":")
                            OutlinedTextField(minute, { minute = it.filter(Char::isDigit).take(2) }, label = { Text(tr("Min.")) },
                                singleLine = true, keyboardOptions = numKb, modifier = Modifier.width(70.dp))
                        }
                        if (mode == "week") {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(1, 2, 3, 4, 5, 6, 0).forEach { d ->
                                    FilterChip(d in days, { days = if (d in days) days - d else days + d }, { Text(DAYS[d].take(2)) })
                                }
                            }
                        }
                    }
                    "custom" -> {
                        OutlinedTextField(custom, { custom = it }, label = { Text(tr("Cron-Ausdruck")) }, singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth())
                        Text(tr("Minute Stunde Tag Monat Wochentag – z. B. „30 6 * * 1-5“ = Mo–Fr um 06:30"),
                            color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(schedule?.let { describe(it) } ?: tr("Ungültige Angabe"), color = if (schedule != null) PiGreen else Danger,
                    style = MaterialTheme.typography.bodySmall)
                Text(tr("Tipp: Ausgaben landen sonst im Nichts. Mit „>> /tmp/job.log 2>&1“ am Ende des Befehls kannst du sie mitschreiben."),
                    color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = schedule != null && command.isNotBlank(), onClick = {
                onSave(initial.copy(schedule = schedule!!, command = command.trim().replace("\n", " "),
                    comment = comment.trim(), isJob = true))
            }) { Text(tr("Speichern")) }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Icon(Icons.Filled.Delete, null); Text(tr(" Löschen")) }
                TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) }
            }
        }
    )
}
