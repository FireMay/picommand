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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import de.firemay.picommand.terminal.TerminalSessions
import de.firemay.picommand.terminal.TerminalService
import de.firemay.picommand.monitor.Monitor
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import de.firemay.picommand.ui.ConfirmDialog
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
    // Sitzung lebt in TerminalSessions weiter – auch wenn dieser Bildschirm verlassen wird
    var session by remember(device.id) { mutableStateOf(TerminalSessions.getOrStart(device)) }
    val screen by session.text.collectAsState()
    val connected by session.connected.collectAsState()
    val closed by session.closed.collectAsState()
    var input by remember { mutableStateOf("") }
    var fontSize by remember { mutableFloatStateOf(12f) }
    var confirmClose by remember { mutableStateOf(false) }
    val history = session.history
    val vScroll = rememberScrollState()

    LaunchedEffect(screen) { vScroll.scrollTo(vScroll.maxValue) }

    // Ohne Benachrichtigungs-Erlaubnis blendet Android den Hinweis "Terminal läuft" aus
    val context = LocalContext.current
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        TerminalService.updateNotification(context)
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !Monitor.canNotify(context)) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun send(text: String) = session.send(text)

    fun sendLine() {
        if (input.isNotBlank()) {
            history.remove(input); history.add(input)
        }
        send(input + "\n")
        input = ""
    }

    PiScaffold(
        title = "Terminal",
        subtitle = "${device.user}@${device.host}" + when {
            closed -> " · beendet"
            connected -> " · läuft auch im Hintergrund"
            else -> " · verbinde …"
        },
        onBack = onBack,
        actions = {
            if (closed) {
                IconButton(onClick = { session = TerminalSessions.getOrStart(device) }) {
                    Icon(Icons.Filled.Refresh, "Neu verbinden")
                }
            } else {
                IconButton(onClick = { confirmClose = true }) { Icon(Icons.Filled.Close, "Sitzung beenden") }
            }
            IconButton(onClick = { fontSize = (fontSize - 1).coerceAtLeast(8f) }) { Icon(Icons.Filled.ZoomOut, "Kleiner") }
            IconButton(onClick = { fontSize = (fontSize + 1).coerceAtMost(22f) }) { Icon(Icons.Filled.ZoomIn, "Größer") }
            IconButton(onClick = { session.clear() }) { Icon(Icons.Filled.DeleteSweep, "Leeren") }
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
                    placeholder = { Text(if (!connected) (if (closed) "Sitzung beendet" else "Verbinde …") else "Befehl eingeben") },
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
    if (confirmClose) {
        ConfirmDialog(
            title = "Sitzung beenden?",
            text = "Die SSH-Verbindung wird getrennt. Laufende Programme im Terminal werden dabei beendet.",
            confirmLabel = "Beenden",
            danger = true,
            onConfirm = { TerminalSessions.close(device.id); onBack() },
            onDismiss = { confirmClose = false }
        )
    }
}
