package de.firemay.picommand.screens

import androidx.compose.material.icons.filled.Build
import de.firemay.picommand.ui.MissingTool
import de.firemay.picommand.ui.MissingToolCard
import de.firemay.picommand.i18n.tr

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.ErrorCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch

data class GpioState(val bcm: Int, val output: Boolean, val high: Boolean, val func: String)

private fun parseGpio(out: String): Pair<String, Map<Int, GpioState>> {
    val lines = out.lines()
    val tool = lines.firstOrNull { it.startsWith("TOOL=") }?.removePrefix("TOOL=")?.trim() ?: "none"
    val map = mutableMapOf<Int, GpioState>()
    // pinctrl:  " 17: op dl pd | lo // GPIO17 = output"
    val pinctrlRe = Regex("""^\s*(\d+):\s*(\S+).*?\|\s*(hi|lo)""")
    // raspi-gpio: "GPIO 17: level=0 fsel=1 func=OUTPUT pull=DOWN"
    val raspiRe = Regex("""GPIO\s+(\d+):\s*level=(\d).*?func=(\S+)""")
    for (l in lines) {
        pinctrlRe.find(l)?.let { m ->
            val bcm = m.groupValues[1].toInt()
            val f = m.groupValues[2]
            map[bcm] = GpioState(bcm, f == "op", m.groupValues[3] == "hi", f)
        } ?: raspiRe.find(l)?.let { m ->
            val bcm = m.groupValues[1].toInt()
            val f = m.groupValues[3]
            map[bcm] = GpioState(bcm, f == "OUTPUT", m.groupValues[2] == "1", f)
        }
    }
    return tool to map
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GpioScreen(device: Device, onBack: () -> Unit, onHelp: (String) -> Unit = {}, onProjects: () -> Unit = {}) {
    val client = SshManager.get(device)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tool by remember { mutableStateOf<String?>(null) }
    var states by remember { mutableStateOf<Map<Int, GpioState>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var missing by remember { mutableStateOf<MissingTool?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    var pulseMode by remember { mutableStateOf(false) }
    var pulseMs by remember { mutableStateOf("500") }
    var labelTarget by remember { mutableStateOf<Int?>(null) }
    var showAll by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        loading = true
        try {
            val r = client.script("gpio_read.sh", timeoutMs = 10_000)
            val (t, m) = parseGpio(r.out)
            tool = t
            states = m
            error = null
            missing = if (t == "none") MissingTool(
                title = tr("GPIO-Werkzeug fehlt"),
                text = tr("Um die Pins auszulesen und zu schalten, braucht PiCommand auf dem Pi das Programm „pinctrl“ oder „raspi-gpio“. Bei aktuellem Raspberry Pi OS ist pinctrl schon dabei – hier wurde keins von beiden gefunden.\n\nTippe auf „Installieren“, dann richtet PiCommand das passende Werkzeug ein."),
                installLabel = tr("Installieren"),
                installCmd = "apt-get install -y raspi-utils || apt-get install -y raspi-gpio || " +
                    "(apt-get update -qq && (apt-get install -y raspi-utils || apt-get install -y raspi-gpio))",
                helpSlug = "06-schnittstellen"
            ) else null
        } catch (e: Exception) {
            error = friendlyError(e)
        }
        loading = false
    }

    fun runGpio(cmd: String) {
        scope.launch {
            try {
                var r = client.exec(cmd, 15_000)
                if (!r.ok) r = client.exec(client.sudo(cmd), 15_000)
                if (!r.ok) Toast.makeText(context, tr("Fehler: ${r.text}"), Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            }
            refresh++
        }
    }

    val t = tool ?: "pinctrl"
    // Nur die Header-Pins (BCM 2–27); ID-EEPROM-Pins 0/1 nur auf Wunsch
    val pins = headerPins.mapNotNull { it.bcm }.filter { showAll || it >= 2 }.sorted()

    PiScaffold(
        title = "GPIO",
        subtitle = tr("Werkzeug: ${tool ?: "…"} · BCM-Nummerierung"),
        onBack = onBack,
        actions = {
            IconButton(onClick = onProjects) { Icon(Icons.Filled.Build, tr("GPIO-Projekte")) }
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = !pulseMode, onClick = { pulseMode = false }, label = { Text("Ein/Aus") })
                FilterChip(selected = pulseMode, onClick = { pulseMode = true }, label = { Text(tr("Impuls")) })
                if (pulseMode) {
                    OutlinedTextField(
                        pulseMs, { pulseMs = it.filter(Char::isDigit).take(5) },
                        label = { Text("ms") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            error?.let { ErrorCard(it, Modifier.padding(horizontal = 16.dp)) }
            missing?.let { MissingToolCard(device, it, Modifier.padding(horizontal = 16.dp), onHelp = onHelp, onInstalled = { refresh++ }) }
            Text(
                tr("Lange tippen zum Benennen. Achtung: Pins vertragen nur 3,3 V!"),
                color = Muted, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            LazyColumn(
                contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(pins, key = { it }) { bcm ->
                    val s = states[bcm]
                    val label = device.gpioLabels[bcm]
                    val pin = headerPins.first { it.bcm == bcm }
                    Card(
                        Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = { labelTarget = bcm }),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(14.dp).background(
                                    if (s?.high == true) PiGreen else MaterialTheme.colorScheme.surfaceVariant, CircleShape
                                )
                            )
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(label ?: tr("GPIO $bcm"), fontWeight = FontWeight.SemiBold)
                                Text(
                                    buildString {
                                        if (label != null) append(tr("GPIO $bcm · "))
                                        append(tr("Pin ${pin.physical}"))
                                        if (pin.alt.isNotEmpty()) append(" · ${pin.alt}")
                                        append(" · ")
                                        append(
                                            when {
                                                s == null -> "?"
                                                s.output -> tr("Ausgang")
                                                s.func == "ip" || s.func == "INPUT" -> tr("Eingang")
                                                else -> s.func
                                            }
                                        )
                                        append(if (s?.high == true) tr(" · HIGH") else tr(" · LOW"))
                                    },
                                    color = Muted, style = MaterialTheme.typography.bodySmall
                                )
                            }
                            when {
                                s != null && !s.output -> TextButton(onClick = { runGpio("$t set $bcm op dl") }) { Text(tr("→ Ausgang")) }
                                pulseMode -> FilledTonalButton(onClick = {
                                    val sec = (pulseMs.toIntOrNull() ?: 500) / 1000.0
                                    val on = if (s?.high == true) "dl" else "dh"
                                    val off = if (s?.high == true) "dh" else "dl"
                                    runGpio("$t set $bcm op $on; sleep $sec; $t set $bcm op $off")
                                }) { Text(tr("Impuls")) }
                                else -> Switch(
                                    checked = s?.high == true,
                                    onCheckedChange = { on -> runGpio("$t set $bcm op ${if (on) "dh" else "dl"}") }
                                )
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { showAll = !showAll }) {
                            Text(if (showAll) tr("GPIO 0/1 ausblenden") else tr("GPIO 0/1 (ID-EEPROM) zeigen"))
                        }
                        TextButton(onClick = {
                            val outs = states.values.filter { it.output && it.bcm >= 2 }.map { it.bcm }
                            if (outs.isNotEmpty()) runGpio(outs.joinToString("; ") { "$t set $it op dl" })
                        }) { Text(tr("Alle Ausgänge AUS")) }
                    }
                }
            }
        }
    }

    labelTarget?.let { bcm ->
        TextInputDialog(
            title = tr("GPIO $bcm benennen"),
            label = tr("Name (leer = Standard)"),
            initial = device.gpioLabels[bcm] ?: "",
            onDismiss = { labelTarget = null }
        ) { name ->
            DeviceStore.update(device.id) { d ->
                val m = d.gpioLabels.toMutableMap()
                if (name.isBlank()) m.remove(bcm) else m[bcm] = name
                d.copy(gpioLabels = m)
            }
        }
    }
}
