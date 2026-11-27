package de.firemay.picommand.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.Raspberry
import kotlinx.coroutines.launch

private data class Feature(val key: String, val title: String, val icon: ImageVector, val color: Color)

private val features = listOf(
    Feature("dashboard", "Monitor", Icons.Filled.Speed, Raspberry),
    Feature("terminal", "Terminal", Icons.Filled.Terminal, PiGreen),
    Feature("files", "Dateien", Icons.Filled.Folder, Amber),
    Feature("commands", "Befehle", Icons.Filled.TouchApp, Color(0xFF4FC3F7)),
    Feature("processes", "Prozesse", Icons.Filled.ViewList, Color(0xFFBA68C8)),
    Feature("gpio", "GPIO", Icons.Filled.Memory, Color(0xFFFF8A65)),
    Feature("camera", "Kamera", Icons.Filled.CameraAlt, Color(0xFF4DB6AC)),
    Feature("sensors", "Sensoren", Icons.Filled.Sensors, Color(0xFFAED581)),
    Feature("info", "Info", Icons.Filled.Info, Color(0xFF90A4AE)),
    Feature("pinout", "Pinout", Icons.Filled.ViewModule, Color(0xFFFFD54F)),
)

@Composable
fun DeviceHomeScreen(device: Device, onBack: () -> Unit, onOpen: (String) -> Unit, onEdit: () -> Unit) {
    var confirm by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val client = SshManager.get(device)

    fun power(reboot: Boolean) {
        scope.launch {
            val cmd = if (reboot) "sleep 1; reboot" else "sleep 1; poweroff"
            val msg = try {
                val r = client.exec(client.sudo("nohup sh -c '$cmd' >/dev/null 2>&1 &"), 15_000)
                if (r.ok) (if (reboot) "Pi startet neu …" else "Pi fährt herunter …") else "Fehler: ${r.text}"
            } catch (e: Exception) {
                if (reboot) "Neustart ausgelöst" else "Herunterfahren ausgelöst"
            }
            SshManager.disconnect(device.id)
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    PiScaffold(
        title = device.displayName,
        subtitle = "${device.user}@${device.host}",
        onBack = onBack,
        actions = { IconButton(onClick = onEdit) { Icon(Icons.Filled.Settings, "Einstellungen") } }
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(features, key = { it.key }) { f ->
                Card(
                    modifier = Modifier.aspectRatio(1f).clickable { onOpen(f.key) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(f.icon, null, tint = f.color, modifier = Modifier.size(34.dp))
                        Text(
                            f.title,
                            modifier = Modifier.padding(top = 8.dp),
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(onClick = { confirm = "reboot" }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.RestartAlt, null, tint = Amber)
                        Text("Neustart", modifier = Modifier.padding(start = 6.dp))
                    }
                    OutlinedButton(onClick = { confirm = "shutdown" }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.PowerSettingsNew, null, tint = Danger)
                        Text("Herunterfahren", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Edit, null)
                    Text("Verbindung bearbeiten", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }

    when (confirm) {
        "reboot" -> ConfirmDialog("Neu starten?", "${device.displayName} jetzt neu starten?", "Neustart",
            onConfirm = { power(true) }, onDismiss = { confirm = null })
        "shutdown" -> ConfirmDialog("Herunterfahren?", "${device.displayName} jetzt herunterfahren? Zum Einschalten brauchst du Strom-Reset oder Wake-on-LAN.",
            "Herunterfahren", danger = true, onConfirm = { power(false) }, onDismiss = { confirm = null })
    }
}
