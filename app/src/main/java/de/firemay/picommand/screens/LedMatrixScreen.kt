package de.firemay.picommand.screens

import de.firemay.picommand.ui.MissingTool
import de.firemay.picommand.ui.MissingToolCard
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Python-Helfer für die LED-Matrix; erhält einen JSON-Auftrag als Argument. */
private const val LED_PY = """
import sys, json
try:
    from sense_hat import SenseHat
except Exception:
    print('NOLIB'); sys.exit(3)
s = SenseHat()
a = json.loads(sys.argv[1])
s.set_rotation(a.get('rot', 0), False)
s.low_light = bool(a.get('low', False))
c = a.get('cmd')
if c == 'clear':
    s.clear()
elif c == 'fill':
    s.clear(a['color'])
elif c == 'pixels':
    s.set_pixels(a['pixels'])
elif c == 'text':
    s.show_message(a['text'], scroll_speed=a.get('speed', 0.08), text_colour=a['color'], back_colour=[0, 0, 0])
elif c == 'get':
    print(json.dumps(s.get_pixels()))
print('OK')
"""

private val PALETTE = listOf(
    Color(255, 0, 0), Color(0, 255, 0), Color(0, 0, 255), Color(255, 255, 0), Color(0, 255, 255),
    Color(255, 0, 255), Color(255, 128, 0), Color(255, 255, 255), Color(0, 0, 0)
)

private fun Color.rgb() = JSONArray().put((red * 255).toInt()).put((green * 255).toInt()).put((blue * 255).toInt())

@Composable
fun LedMatrixScreen(device: Device, onBack: () -> Unit, onHelp: (String) -> Unit = {}) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    var color by remember { mutableStateOf(PALETTE[0]) }
    var text by remember { mutableStateOf(tr("Hallo!")) }
    var speed by remember { mutableStateOf(0.08f) }
    var rotation by remember { mutableStateOf(0) }
    var low by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var missing by remember { mutableStateOf<MissingTool?>(null) }
    val pixels = remember { mutableStateListOf<Color>().apply { repeat(64) { add(Color.Black) } } }

    fun run(label: String, cmd: JSONObject, onOut: (String) -> Unit = {}) {
        busy = label
        error = null
        cmd.put("rot", rotation).put("low", low)
        scope.launch {
            try {
                val r = client.exec(device.python + " -c " + shQuote(LED_PY.trimIndent()) + " " + shQuote(cmd.toString()), 120_000)
                when {
                    r.out.contains("NOLIB") -> missing = MissingTool(
                        title = tr("Sense-HAT-Software fehlt"),
                        text = tr("Damit PiCommand die LED-Matrix steuern kann, braucht der Pi das Paket „sense-hat“. Ist der Sense HAT aufgesteckt, aber die Software fehlt, passiert sonst nichts.\n\nTippe auf „Installieren“. Danach sollte der Pi einmal neu starten."),
                        installLabel = tr("Installieren"),
                        installCmd = "apt-get install -y sense-hat || (apt-get update -qq && apt-get install -y sense-hat)",
                        rebootAfter = true,
                        helpSlug = "07-sensoren"
                    )
                    !r.out.contains("OK") -> error = r.text.ifBlank { tr("Fehler (Rückgabewert ${r.code})") }.takeLast(600)
                    else -> { missing = null; onOut(r.out) }
                }
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                busy = null
            }
        }
    }

    PiScaffold(title = tr("LED-Matrix"), subtitle = "Sense HAT · " + device.displayName, onBack = onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            busy?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            error?.let { Text(it, color = Danger) }
            missing?.let { MissingToolCard(device, it, onHelp = onHelp, onInstalled = { missing = null }) }

            Text(tr("Farbe"), style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PALETTE.forEach { c ->
                    Box(
                        Modifier.size(38.dp).background(c, CircleShape)
                            .border(if (c == color) 3.dp else 1.dp, if (c == color) MaterialTheme.colorScheme.primary else Muted, CircleShape)
                            .clickable { color = c }
                    )
                }
            }

            HorizontalDivider()
            Text(tr("Laufschrift"), style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(text, { text = it.take(200) }, singleLine = true, label = { Text(tr("Text")) }, modifier = Modifier.fillMaxWidth())
            Text(tr("Geschwindigkeit"), color = Muted, style = MaterialTheme.typography.bodySmall)
            // links langsam, rechts schnell (kleinere Pause pro Schritt)
            Slider(value = 0.23f - speed, onValueChange = { speed = 0.23f - it }, valueRange = 0.03f..0.2f)
            Button(enabled = busy == null && text.isNotBlank(), onClick = {
                run(tr("Zeige Text …"), JSONObject().put("cmd", "text").put("text", text).put("color", color.rgb()).put("speed", speed.toDouble()))
            }) { Text(tr("Text anzeigen")) }

            HorizontalDivider()
            Text(tr("Zeichnen"), style = MaterialTheme.typography.titleSmall)
            Text(tr("Tippe auf ein Feld, um es in der gewählten Farbe zu färben."), color = Muted, style = MaterialTheme.typography.bodySmall)
            Column(
                Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(1f)
                    .background(Color(0xFF0B0C0E), RoundedCornerShape(10.dp)).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (y in 0 until 8) {
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (x in 0 until 8) {
                            val i = y * 8 + x
                            val c = pixels[i]
                            Box(
                                Modifier.weight(1f).fillMaxSize()
                                    .background(if (c == Color.Black) Color(0xFF22252B) else c, RoundedCornerShape(5.dp))
                                    .clickable { pixels[i] = if (c == color) Color.Black else color }
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = busy == null, onClick = {
                    val arr = JSONArray()
                    pixels.forEach { arr.put(it.rgb()) }
                    run(tr("Übertrage …"), JSONObject().put("cmd", "pixels").put("pixels", arr))
                }) { Text(tr("Übertragen")) }
                OutlinedButton(enabled = busy == null, onClick = {
                    run(tr("Lade …"), JSONObject().put("cmd", "get")) { out ->
                        val line = out.lines().firstOrNull { it.trim().startsWith("[") } ?: return@run
                        val arr = JSONArray(line)
                        for (i in 0 until minOf(64, arr.length())) {
                            val p = arr.getJSONArray(i)
                            pixels[i] = Color(p.getInt(0), p.getInt(1), p.getInt(2))
                        }
                    }
                }) { Text(tr("Vom Pi laden")) }
                OutlinedButton(onClick = { for (i in 0 until 64) pixels[i] = Color.Black }) { Text(tr("Leeren")) }
            }

            HorizontalDivider()
            Text(tr("Ganze Matrix"), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = busy == null, onClick = {
                    run(tr("Fülle …"), JSONObject().put("cmd", "fill").put("color", color.rgb()))
                }) { Text(tr("Mit Farbe füllen")) }
                OutlinedButton(enabled = busy == null, onClick = { run(tr("Schalte aus …"), JSONObject().put("cmd", "clear")) }) {
                    Text(tr("Ausschalten"))
                }
            }
            Text(tr("Drehung"), color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 90, 180, 270).forEach { r -> FilterChip(rotation == r, { rotation = r }, { Text("$r°") }) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Gedimmt"))
                    Text(tr("Weniger hell, z. B. nachts"), color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                Switch(low, { low = it })
            }
            Text(tr("Drehung und Helligkeit gelten ab der nächsten Aktion."), color = PiGreen, style = MaterialTheme.typography.bodySmall)
            Text("", Modifier.padding(bottom = 24.dp))
        }
    }
}
