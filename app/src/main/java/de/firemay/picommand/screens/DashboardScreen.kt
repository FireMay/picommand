package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.CenterLoading
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.ErrorCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.Raspberry
import de.firemay.picommand.ui.StatCard
import de.firemay.picommand.ui.fmt
import de.firemay.picommand.ui.formatBytes
import de.firemay.picommand.ui.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

data class Metrics(
    val cpu: Double,
    val temp: Double,
    val memTotal: Long,
    val memUsed: Long,
    val memAvail: Long,
    val swapTotal: Long,
    val swapUsed: Long,
    val diskTotal: Long,
    val diskUsed: Long,
    val rxRate: Double,
    val txRate: Double,
    val rxTotal: Long,
    val txTotal: Long,
    val uptime: Long,
    val load: String,
    val clockMhz: Long,
    val cores: Int
)

private class Prev(var total: Long = 0, var idle: Long = 0, var rx: Long = 0, var tx: Long = 0, var time: Long = 0)

private fun parseMetrics(out: String, prev: Prev): Metrics {
    val parts = out.split("---").map { it.trim() }
    fun part(i: Int) = parts.getOrNull(i) ?: ""

    val cpuNums = part(0).split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
    val total = cpuNums.sum()
    val idle = cpuNums.getOrElse(3) { 0 } + cpuNums.getOrElse(4) { 0 }
    val dt = total - prev.total
    val cpu = if (prev.total > 0 && dt > 0) 100.0 * (dt - (idle - prev.idle)) / dt else 0.0
    prev.total = total; prev.idle = idle

    val temp = (part(1).toDoubleOrNull() ?: 0.0) / 1000.0

    val memLines = part(2).lines()
    val mem = memLines.getOrElse(0) { "" }.split(" ").mapNotNull { it.toLongOrNull() }
    val swap = memLines.getOrElse(1) { "" }.split(" ").mapNotNull { it.toLongOrNull() }

    val disk = part(3).split(" ").mapNotNull { it.toLongOrNull() }
    val net = part(4).split(" ").mapNotNull { it.toDoubleOrNull()?.toLong() }
    val rx = net.getOrElse(0) { 0 }
    val tx = net.getOrElse(1) { 0 }
    val now = System.currentTimeMillis()
    val sec = (now - prev.time) / 1000.0
    val rxRate = if (prev.time > 0 && sec > 0) (rx - prev.rx) / sec else 0.0
    val txRate = if (prev.time > 0 && sec > 0) (tx - prev.tx) / sec else 0.0
    prev.rx = rx; prev.tx = tx; prev.time = now

    return Metrics(
        cpu = cpu.coerceIn(0.0, 100.0),
        temp = temp,
        memTotal = mem.getOrElse(0) { 0 },
        memUsed = mem.getOrElse(1) { 0 },
        memAvail = mem.getOrElse(2) { 0 },
        swapTotal = swap.getOrElse(0) { 0 },
        swapUsed = swap.getOrElse(1) { 0 },
        diskTotal = disk.getOrElse(0) { 0 },
        diskUsed = disk.getOrElse(1) { 0 },
        rxRate = rxRate.coerceAtLeast(0.0),
        txRate = txRate.coerceAtLeast(0.0),
        rxTotal = rx,
        txTotal = tx,
        uptime = part(5).toDoubleOrNull()?.toLong() ?: 0,
        load = part(6),
        clockMhz = (part(7).toLongOrNull() ?: 0) / 1_000_000,
        cores = part(8).toIntOrNull() ?: 0
    )
}

@Composable
fun DashboardScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    var metrics by remember { mutableStateOf<Metrics?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var paused by remember { mutableStateOf(false) }
    val cpuHistory = remember { mutableStateListOf<Float>() }
    val tempHistory = remember { mutableStateListOf<Float>() }
    val widgetOut = remember { mutableStateMapOf<String, String>() }
    val prev = remember { Prev() }
    val widgets = device.commands.filter { it.widget }

    LaunchedEffect(paused, device.id) {
        var tick = 0
        while (isActive && !paused) {
            try {
                val r = client.script("metrics.sh", timeoutMs = 10_000)
                val m = parseMetrics(r.out, prev)
                metrics = m
                error = null
                cpuHistory.add(m.cpu.toFloat()); if (cpuHistory.size > 60) cpuHistory.removeAt(0)
                tempHistory.add(m.temp.toFloat()); if (tempHistory.size > 60) tempHistory.removeAt(0)
                if (tick % 5 == 0) {
                    widgets.forEach { w ->
                        val cmd = if (w.sudo) client.sudo(w.command) else w.command
                        widgetOut[w.id] = runCatching { client.exec(cmd, 10_000).text }.getOrElse { tr("Fehler: ${it.message}") }
                    }
                }
            } catch (e: Exception) {
                error = friendlyError(e)
            }
            tick++
            delay(2000)
        }
    }

    PiScaffold(
        title = "Monitor",
        subtitle = device.displayName,
        onBack = onBack,
        actions = {
            IconButton(onClick = { paused = !paused }) {
                Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (paused) tr("Fortsetzen") else tr("Pausieren"))
            }
        }
    ) { pad ->
        val m = metrics
        if (m == null && error == null) {
            CenterLoading()
            return@PiScaffold
        }
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            error?.let { ErrorCard(it) }
            if (m != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        "CPU", "${fmt(m.cpu)} %", Modifier.weight(1f),
                        detail = tr("${m.cores} Kerne · ${m.clockMhz} MHz"),
                        progress = (m.cpu / 100).toFloat(),
                        color = if (m.cpu > 85) Danger else Raspberry
                    )
                    StatCard(
                        tr("Temperatur"), "${fmt(m.temp)} °C", Modifier.weight(1f),
                        detail = when {
                            m.temp >= 80 -> tr("Drosselung!")
                            m.temp >= 70 -> tr("Warm")
                            else -> "Normal"
                        },
                        progress = (m.temp / 85).toFloat(),
                        color = when {
                            m.temp >= 80 -> Danger
                            m.temp >= 70 -> Amber
                            else -> PiGreen
                        }
                    )
                }
                ChartCard(tr("CPU-Verlauf (2 Min)"), cpuHistory, 100f, Raspberry, "%")
                ChartCard(tr("Temperatur-Verlauf"), tempHistory, 90f, Amber, "°C")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val memFrac = if (m.memTotal > 0) m.memUsed.toFloat() / m.memTotal else 0f
                    StatCard(
                        "RAM", "${fmt(memFrac * 100.0)} %", Modifier.weight(1f),
                        detail = "${formatBytes(m.memUsed)} / ${formatBytes(m.memTotal)}",
                        progress = memFrac, color = Color(0xFF4FC3F7)
                    )
                    val diskFrac = if (m.diskTotal > 0) m.diskUsed.toFloat() / m.diskTotal else 0f
                    StatCard(
                        tr("Speicher /"), "${fmt(diskFrac * 100.0)} %", Modifier.weight(1f),
                        detail = "${formatBytes(m.diskUsed)} / ${formatBytes(m.diskTotal)}",
                        progress = diskFrac, color = if (diskFrac > 0.9f) Danger else PiGreen
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        tr("Netzwerk ↓"), "${formatBytes(m.rxRate.toLong())}/s", Modifier.weight(1f),
                        detail = tr("gesamt ${formatBytes(m.rxTotal)}")
                    )
                    StatCard(
                        tr("Netzwerk ↑"), "${formatBytes(m.txRate.toLong())}/s", Modifier.weight(1f),
                        detail = tr("gesamt ${formatBytes(m.txTotal)}")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(tr("Laufzeit"), formatDuration(m.uptime), Modifier.weight(1f))
                    StatCard(tr("Last (1/5/15)"), m.load.replace(' ', '·'), Modifier.weight(1f))
                }
                if (m.swapTotal > 0) {
                    StatCard(
                        "Swap", "${formatBytes(m.swapUsed)} / ${formatBytes(m.swapTotal)}", Modifier.fillMaxWidth(),
                        progress = m.swapUsed.toFloat() / m.swapTotal, color = Color(0xFFBA68C8)
                    )
                }
                widgets.forEach { w ->
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(w.name, style = MaterialTheme.typography.labelMedium, color = Muted)
                            Text(
                                widgetOut[w.id] ?: "…",
                                fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
                if (paused) Text(tr("Aktualisierung pausiert"), color = Muted)
            }
        }
    }
}

@Composable
private fun ChartCard(title: String, values: List<Float>, max: Float, color: Color, unit: String) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row {
                Text(title, style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.weight(1f))
                values.lastOrNull()?.let {
                    Text("${fmt(it.toDouble())} $unit", style = MaterialTheme.typography.labelMedium, color = color)
                }
            }
            val gridColor = MaterialTheme.colorScheme.outline
            Canvas(Modifier.fillMaxWidth().height(90.dp).padding(top = 8.dp)) {
                for (i in 0..3) {
                    val y = size.height * i / 3f
                    drawLine(gridColor.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                }
                if (values.size >= 2) {
                    val top = maxOf(max, values.max())
                    val step = size.width / 59f
                    val startX = size.width - step * (values.size - 1)
                    val path = Path()
                    values.forEachIndexed { i, v ->
                        val x = startX + step * i
                        val y = size.height - (v / top) * size.height
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color, style = Stroke(width = 4f))
                    val fill = Path().apply {
                        addPath(path)
                        lineTo(size.width, size.height)
                        lineTo(startX, size.height)
                        close()
                    }
                    drawPath(fill, color.copy(alpha = 0.15f))
                }
            }
        }
    }
}
