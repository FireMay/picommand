package de.firemay.picommand.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcraft.jsch.ChannelShell
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream

@Composable
fun TerminalScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val buffer = remember { TerminalBuffer() }
    var screen by remember { mutableStateOf("Verbinde mit ${device.host} …\n") }
    var input by remember { mutableStateOf("") }
    var fontSize by remember { mutableFloatStateOf(12f) }
    var channel by remember { mutableStateOf<ChannelShell?>(null) }
    var out by remember { mutableStateOf<OutputStream?>(null) }
    val history = remember { mutableListOf<String>() }
    val scope = rememberCoroutineScope()
    val vScroll = rememberScrollState()

    LaunchedEffect(device.id) {
        try {
            val ch = client.openShell(cols = 64, rows = 40)
            val inStream = withContext(Dispatchers.IO) {
                val s = ch.inputStream
                out = ch.outputStream
                ch.connect(10_000)
                s
            }
            channel = ch
            withContext(Dispatchers.IO) {
                val buf = ByteArray(8192)
                while (isActive) {
                    val n = inStream.read(buf)
                    if (n < 0) break
                    buffer.feed(String(buf, 0, n, Charsets.UTF_8))
                    val t = buffer.text()
                    withContext(Dispatchers.Main) { screen = t }
                }
            }
            screen = buffer.text() + "\n\n[Verbindung beendet]"
        } catch (e: Exception) {
            screen = buffer.text() + "\n[Fehler] " + friendlyError(e)
        }
    }

    DisposableEffect(Unit) {
        onDispose { runCatching { channel?.disconnect() } }
    }

    LaunchedEffect(screen) { vScroll.scrollTo(vScroll.maxValue) }

    fun send(text: String) {
        val o = out ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                o.write(text.toByteArray(Charsets.UTF_8))
                o.flush()
            }
        }
    }

    fun sendLine() {
        if (input.isNotBlank()) {
            history.remove(input); history.add(input)
        }
        send(input + "\n")
        input = ""
    }

    PiScaffold(
        title = "Terminal",
        subtitle = "${device.user}@${device.host}",
        onBack = onBack,
        actions = {
            IconButton(onClick = { fontSize = (fontSize - 1).coerceAtLeast(8f) }) { Icon(Icons.Filled.ZoomOut, "Kleiner") }
            IconButton(onClick = { fontSize = (fontSize + 1).coerceAtMost(22f) }) { Icon(Icons.Filled.ZoomIn, "Größer") }
            IconButton(onClick = { buffer.clear(); screen = ""; send("\n") }) { Icon(Icons.Filled.DeleteSweep, "Leeren") }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFF0B0C0E))
                    .padding(8.dp)
            ) {
                SelectionContainer {
                    Text(
                        screen,
                        color = Color(0xFFD7FFD0),
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize * 1.25f).sp,
                        softWrap = true,
                        modifier = Modifier.fillMaxWidth().verticalScroll(vScroll)
                    )
                }
            }
            val keys = listOf(
                "Tab" to "\t", "Strg+C" to "\u0003", "Strg+D" to "\u0004", "Strg+Z" to "\u001a",
                "Esc" to "\u001b", "↑" to "\u001b[A", "↓" to "\u001b[B", "←" to "\u001b[D", "→" to "\u001b[C",
                "Strg+L" to "\u000c", "|" to "|", "~" to "~", "/" to "/", "-" to "-"
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                keys.forEach { (label, seq) ->
                    AssistChip(
                        onClick = {
                            if (seq.length == 1 && seq[0] >= ' ') {
                                input = input + seq
                            } else {
                                // Bisher getippten Text mitsenden (z. B. für Tab-Vervollständigung)
                                send(input + seq)
                                input = ""
                            }
                        },
                        label = { Text(label) }
                    )
                }
                if (history.isNotEmpty()) {
                    AssistChip(onClick = { input = history.last() }, label = { Text("Letzter Befehl") })
                }
            }
            Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text(if (channel == null) "Verbinde …" else "Befehl eingeben") },
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, color = Color.White),
                    keyboardOptions = KeyboardOptions(
                        autoCorrect = false,
                        capitalization = KeyboardCapitalization.None,
                        imeAction = ImeAction.Send
                    ),
                    keyboardActions = KeyboardActions(onSend = { sendLine() })
                )
                IconButton(onClick = { sendLine() }) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Senden", tint = PiGreen)
                }
            }
        }
    }
}
