package de.firemay.picommand.screens

import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Feedback
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.monitor.Monitor

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import de.firemay.picommand.data.QrShare
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.TextButton
import de.firemay.picommand.ui.Raspberry
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import de.firemay.picommand.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.BuildConfig
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.demo.DemoPi
import de.firemay.picommand.data.StatusStore
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.update.UpdateDialog
import de.firemay.picommand.update.UpdateInfo
import de.firemay.picommand.update.Updater
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.WakeOnLan
import de.firemay.picommand.ssh.isReachable
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DeviceListScreen(onOpen: (String) -> Unit, onAdd: () -> Unit, onEdit: (String) -> Unit, onScan: () -> Unit, onAbout: () -> Unit, onSettings: () -> Unit, onOverview: () -> Unit, onHelp: () -> Unit, onFlash: () -> Unit = {}, onAlerts: () -> Unit = {}, onDemo: () -> Unit = {}) {
    val devices by DeviceStore.devices.collectAsState()
    val status = remember { mutableStateMapOf<String, Boolean?>() }
    var refreshTick by remember { mutableIntStateOf(0) }
    var toDelete by remember { mutableStateOf<Device?>(null) }
    var feedback by remember { mutableStateOf(false) }
    var askAdd by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(devices.map { Triple(it.host, it.port, it.altHost) }, refreshTick) {
        devices.forEach { d ->
            status[d.id] = null
            launch { status[d.id] = isReachable(d) }
        }
    }

    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    var shareDevice by remember { mutableStateOf<Device?>(null) }
    var scannedQr by remember { mutableStateOf<String?>(null) }
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents
        when {
            text == null -> {}
            QrShare.looksValid(text) -> scannedQr = text
            else -> Toast.makeText(context, tr("Das ist kein PiCommand-QR-Code."), Toast.LENGTH_LONG).show()
        }
    }
    fun startScan() {
        scanLauncher.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt(tr("QR-Code vom anderen Gerät scannen"))
                .setBeepEnabled(false)
                .setOrientationLocked(false)
        )
    }
    var showDonate by remember { mutableStateOf(DONATE_URL.isNotBlank() && AppSettings.shouldShowDonateHint()) }
    var showUpdatePrompt by remember { mutableStateOf(AppSettings.updatePromptPending) }
    LaunchedEffect(Unit) {
        val now = System.currentTimeMillis()
        // Beim Öffnen eigenständig prüfen (höchstens alle 20 Min., unabhängig von der Hintergrundprüfung).
        // Ein Fehlschlag (kein Netz, GitHub-Limit) zählt nicht als Prüfung.
        if (!BuildConfig.PLAY && AppSettings.autoUpdateCheck && now - AppSettings.lastStartUpdateCheck > 20 * 60_000L) {
            val result = runCatching { Updater.checkForUpdate(context) }
            if (result.isSuccess) {
                AppSettings.lastStartUpdateCheck = now
                AppSettings.lastUpdateCheck = now
            }
            val info = result.getOrNull()
            if (info != null && info.build != AppSettings.skippedBuild) {
                update = info
            }
        }
    }

    PiScaffold(
        title = "PiCommand",
        subtitle = tr("${devices.size} Gerät(e)"),
        actions = {
            if (devices.size > 1) {
                IconButton(onClick = onOverview) { Icon(Icons.Filled.Dashboard, tr("Übersicht aller Pis")) }
            }
            IconButton(onClick = onScan) { Icon(Icons.Filled.Search, tr("Netzwerk scannen")) }
            IconButton(onClick = { refreshTick++ }) { Icon(Icons.Filled.Refresh, tr("Status aktualisieren")) }
            var topMenu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { topMenu = true }) { Icon(Icons.Filled.MoreVert, tr("Menü")) }
                DropdownMenu(expanded = topMenu, onDismissRequest = { topMenu = false }) {
                    DropdownMenuItem(text = { Text(tr("Übersicht aller Pis")) }, leadingIcon = { Icon(Icons.Filled.Dashboard, null) },
                        onClick = { topMenu = false; onOverview() })
                    DropdownMenuItem(text = { Text(tr("Meldungs-Verlauf")) }, leadingIcon = { Icon(Icons.Filled.History, null) },
                        onClick = { topMenu = false; onAlerts() })
                    DropdownMenuItem(text = { Text(tr("Neuen Pi einrichten (SD-Karte)")) }, leadingIcon = { Icon(Icons.Filled.SdCard, null) },
                        onClick = { topMenu = false; onFlash() })
                    DropdownMenuItem(text = { Text(tr("QR-Code scannen")) }, leadingIcon = { Icon(Icons.Filled.QrCodeScanner, null) },
                        onClick = { topMenu = false; startScan() })
                    DropdownMenuItem(text = { Text(tr("Einstellungen")) }, leadingIcon = { Icon(Icons.Filled.Settings, null) },
                        onClick = { topMenu = false; onSettings() })
                    DropdownMenuItem(text = { Text(tr("Hilfe & Anleitungen")) }, leadingIcon = { Icon(Icons.Filled.MenuBook, null) },
                        onClick = { topMenu = false; onHelp() })
                    DropdownMenuItem(text = { Text(tr("Feedback / Fehler melden")) }, leadingIcon = { Icon(Icons.Filled.Feedback, null) },
                        onClick = { topMenu = false; feedback = true })
                    if (DONATE_URL.isNotBlank()) DropdownMenuItem(text = { Text(tr("PiCommand unterstützen")) }, leadingIcon = { Icon(Icons.Filled.Favorite, null, tint = Raspberry) },
                        onClick = { topMenu = false; runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DONATE_URL))) } })
                    DropdownMenuItem(text = { Text(tr("Über PiCommand")) }, leadingIcon = { Icon(Icons.Filled.Info, null) },
                        onClick = { topMenu = false; onAbout() })
                }
            }
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtendedFloatingActionButton(
                    onClick = onScan,
                    icon = { Icon(Icons.Filled.Search, tr("Netzwerk scannen")) },
                    text = { Text(tr("Netzwerk scannen")) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                ExtendedFloatingActionButton(
                    onClick = { askAdd = true },
                    icon = { Icon(Icons.Filled.Add, tr("Raspberry Pi hinzufügen")) },
                    text = { Text(tr("Raspberry Pi hinzufügen")) }
                )
            }
        }
    ) { pad ->
        if (devices.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad).padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painterResource(R.drawable.logo), contentDescription = "PiCommand",
                        modifier = Modifier.size(140.dp).clip(RoundedCornerShape(28.dp))
                    )
                    Spacer(Modifier.size(16.dp))
                    Text(tr("Noch kein Gerät"), style = MaterialTheme.typography.titleLarge)
                    Text(
                        tr("Füge deinen Raspberry Pi mit IP-Adresse, Benutzer und Passwort oder SSH-Schlüssel hinzu."),
                        color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)
                    )
                    OutlinedButton(onClick = onDemo, modifier = Modifier.padding(top = 16.dp)) { Text(tr("Erst mal die Demo ansehen")) }
                    TextButton(onClick = { startScan() }, modifier = Modifier.padding(top = 4.dp)) {
                        Icon(Icons.Filled.QrCodeScanner, null)
                        Text(tr("Von anderem Gerät per QR-Code übernehmen"), Modifier.padding(start = 8.dp))
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 170.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (showUpdatePrompt) {
                    item(key = "updateprompt") {
                        UpdatePromptCard { enable ->
                            AppSettings.autoUpdateCheck = enable
                            AppSettings.updatePromptPending = false
                            showUpdatePrompt = false
                            if (enable) Monitor.schedule(context)
                        }
                    }
                }
                if (showDonate && !showUpdatePrompt) {
                    item(key = "donate") {
                        DonateHintCard(
                            onDonate = {
                                AppSettings.donateOpened()
                                showDonate = false
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DONATE_URL)))
                                }
                            },
                            onLater = {
                                AppSettings.donateLater()
                                showDonate = false
                            },
                            onNever = {
                                AppSettings.donateNever()
                                showDonate = false
                            }
                        )
                    }
                }
                items(devices, key = { it.id }) { d ->
                    DeviceRow(
                        device = d,
                        online = status[d.id],
                        onClick = { onOpen(d.id) },
                        onEdit = { if (DemoPi.isDemo(d)) onOpen(d.id) else onEdit(d.id) },
                        onDelete = { toDelete = d },
                        onMove = { up -> DeviceStore.move(d.id, up) },
                        onShare = { shareDevice = d },
                        onWake = {
                            scope.launch {
                                val msg = try {
                                    withContext(Dispatchers.IO) { WakeOnLan.send(d.mac) }
                                    tr("Wake-on-LAN gesendet an ${d.mac}")
                                } catch (e: Exception) {
                                    tr("Fehler: ${e.message}")
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }
        }
    }

    if (askAdd) AddPiDialog(
        onExisting = { askAdd = false; onAdd() },
        onNew = { askAdd = false; onFlash() },
        onDemo = { askAdd = false; onDemo() },
        onDismiss = { askAdd = false }
    )
    shareDevice?.let { d -> QrShareDialog(device = d, onDismiss = { shareDevice = null }) }
    scannedQr?.let { text ->
        QrCodeEntryDialog(
            onDismiss = { scannedQr = null },
            onSubmit = { code ->
                try {
                    val d = QrShare.decode(text, code)
                    SshManager.disconnect(d.id)
                    DeviceStore.save(d)
                    scannedQr = null
                    Toast.makeText(context, tr("\"${d.displayName}\" übernommen"), Toast.LENGTH_LONG).show()
                    null
                } catch (e: Exception) {
                    e.message ?: tr("Fehler beim Übernehmen")
                }
            }
        )
    }

    update?.let { info ->
        UpdateDialog(
            info = info,
            onDismiss = { update = null },
            onSkip = { AppSettings.skippedBuild = info.build; update = null }
        )
    }

    toDelete?.let { d ->
        ConfirmDialog(
            title = tr("Gerät löschen?"),
            text = tr("\"${d.displayName}\" mit allen Befehlen und Sensoren entfernen?"),
            confirmLabel = tr("Löschen"),
            danger = true,
            onConfirm = { SshManager.disconnect(d.id); DeviceStore.delete(d.id) },
            onDismiss = { toDelete = null }
        )
    }
    if (feedback) de.firemay.picommand.ui.FeedbackDialog(onDismiss = { feedback = false })
}

@Composable
private fun DeviceRow(
    device: Device,
    online: Boolean?,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMove: (Boolean) -> Unit,
    onShare: () -> Unit,
    onWake: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.DeveloperBoard, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(device.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${device.user}@${device.host}:${device.port}", color = Muted, style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    val (c, t) = when (online) {
                        true -> PiGreen to "Online"
                        false -> Danger to "Offline"
                        null -> Muted to tr("Prüfe …")
                    }
                    Box(Modifier.size(8.dp).background(c, CircleShape))
                    Text(t, color = c, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
                    val st = remember(online) { StatusStore.get(device.id) }
                    if (online == true && st != null && st.online && st.temp != null) {
                        Text(
                            " · " + String.format(java.util.Locale.GERMANY, "%.0f °C", st.temp) + (st.cpu?.let { tr(" · CPU $it %") } ?: ""),
                            color = Muted, style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
            if (device.mac.isNotBlank() && online == false) {
                IconButton(onClick = onWake) { Icon(Icons.Filled.PowerSettingsNew, tr("Aufwecken"), tint = PiGreen) }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, tr("Menü")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(tr("Bearbeiten")) }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                        onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text(tr("Per QR-Code teilen")) }, leadingIcon = { Icon(Icons.Filled.QrCode, null) },
                        onClick = { menu = false; onShare() })
                    if (device.mac.isNotBlank()) {
                        DropdownMenuItem(text = { Text(tr("Wake-on-LAN")) }, leadingIcon = { Icon(Icons.Filled.PowerSettingsNew, null) },
                            onClick = { menu = false; onWake() })
                    }
                    DropdownMenuItem(text = { Text(tr("Nach oben")) }, leadingIcon = { Icon(Icons.Filled.ArrowUpward, null) },
                        onClick = { menu = false; onMove(true) })
                    DropdownMenuItem(text = { Text(tr("Nach unten")) }, leadingIcon = { Icon(Icons.Filled.ArrowDownward, null) },
                        onClick = { menu = false; onMove(false) })
                    DropdownMenuItem(text = { Text(tr("Löschen"), color = Danger) }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = Danger) },
                        onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}



@Composable
private fun UpdatePromptCard(onChoice: (Boolean) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(tr("Automatisch nach Updates suchen?"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                tr("PiCommand kann bei GitHub nachsehen, ob es eine neue Version gibt. Dabei wird nur die Versionsnummer abgefragt, es werden keine Daten über dich gesendet. Du kannst das jederzeit in den Einstellungen ändern."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(top = 6.dp)
            )
            Row(Modifier.padding(top = 4.dp)) {
                TextButton(onClick = { onChoice(true) }) { Text(tr("Ja, aktivieren")) }
                TextButton(onClick = { onChoice(false) }) { Text(tr("Nein danke"), color = Muted) }
            }
        }
    }
}

@Composable
private fun DonateHintCard(onDonate: () -> Unit, onLater: () -> Unit, onNever: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Favorite, null, tint = Raspberry)
                Text(
                    tr("Gefällt dir PiCommand?"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            Text(
                tr("Moin, ich bin Nils und baue PiCommand in meiner Freizeit, ohne Werbung und ohne Abo. Wenn dir die App hilft, freue ich mich über einen Kaffee. ☕"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(top = 6.dp)
            )
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDonate) { Text(tr("Kaffee spendieren")) }
                TextButton(onClick = onLater) { Text(tr("Später"), color = Muted) }
                TextButton(onClick = onNever) { Text(tr("Nicht mehr zeigen"), color = Muted) }
            }
        }
    }
}

/** Was soll hinzugefügt werden? So findet man auch das Einrichten einer leeren SD-Karte. */
@Composable
private fun AddPiDialog(onExisting: () -> Unit, onNew: () -> Unit, onDemo: () -> Unit, onDismiss: () -> Unit) {
    @Composable
    fun choice(title: String, text: String, onClick: () -> Unit) = Card(
        onClick = onClick, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Raspberry Pi hinzufügen")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                choice(tr("Mein Pi läuft schon"), tr("Adresse, Benutzer und Passwort eintragen"), onExisting)
                choice(tr("Mein Pi ist ganz neu"), tr("SD-Karte direkt am Handy beschreiben, ohne PC. Du brauchst einen USB-Kartenleser."), onNew)
                choice(tr("Ich habe noch keinen Pi"), tr("Die App mit einem erfundenen Pi ausprobieren"), onDemo)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) } }
    )
}
