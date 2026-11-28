package de.firemay.picommand.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.data.Backup
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.monitor.Monitor
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    var monitor by remember { mutableStateOf(AppSettings.monitorEnabled) }
    var interval by remember { mutableIntStateOf(AppSettings.intervalMin) }
    var temp by remember { mutableIntStateOf(AppSettings.tempLimit) }
    var disk by remember { mutableIntStateOf(AppSettings.diskLimit) }
    var backOnline by remember { mutableStateOf(AppSettings.notifyBackOnline) }
    var lock by remember { mutableStateOf(AppSettings.appLock) }
    var autoUpdate by remember { mutableStateOf(AppSettings.autoUpdateCheck) }

    // Sicherung
    var exportPwDialog by remember { mutableStateOf(false) }
    var pendingExportPw by remember { mutableStateOf<String?>(null) }
    var importUri by remember { mutableStateOf<Uri?>(null) }

    fun applyMonitor(on: Boolean) {
        monitor = on
        AppSettings.monitorEnabled = on
        Monitor.schedule(context)
        if (on) Monitor.checkNow(context)
    }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        applyMonitor(true)
        if (!granted) toast("Ohne Benachrichtigungs-Erlaubnis wird nur das Widget aktualisiert.")
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pw = pendingExportPw
        pendingExportPw = null
        if (uri != null && pw != null) {
            scope.launch {
                val msg = try {
                    val data = withContext(Dispatchers.Default) { Backup.export(DeviceStore.devices.value, pw) }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(data) }
                            ?: throw IllegalStateException("Datei nicht beschreibbar")
                    }
                    "Sicherung mit ${DeviceStore.devices.value.size} Gerät(en) gespeichert."
                } catch (e: Exception) {
                    "Fehler: ${e.message}"
                }
                toast(msg)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importUri = uri
    }

    PiScaffold(title = "Einstellungen", onBack = onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Section("Überwachung & Benachrichtigungen") {
                SwitchRow(
                    "Pis im Hintergrund prüfen",
                    "Meldet Offline, Hitze, vollen Speicher und Unterspannung",
                    monitor
                ) { on ->
                    if (on && Build.VERSION.SDK_INT >= 33 && !Monitor.canNotify(context)) {
                        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        applyMonitor(on)
                    }
                }
                Text("Prüfintervall", color = Muted, style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15, 30, 60).forEach { m ->
                        FilterChip(interval == m, {
                            interval = m; AppSettings.intervalMin = m; Monitor.schedule(context)
                        }, { Text("$m Min") })
                    }
                }
                Text("Warnen ab Temperatur", color = Muted, style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(65, 70, 75, 80).forEach { t ->
                        FilterChip(temp == t, { temp = t; AppSettings.tempLimit = t }, { Text("$t °C") })
                    }
                }
                Text("Warnen ab Speicherbelegung", color = Muted, style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(80, 90, 95).forEach { d ->
                        FilterChip(disk == d, { disk = d; AppSettings.diskLimit = d }, { Text("$d %") })
                    }
                }
                SwitchRow("Melden, wenn ein Pi wieder online ist", null, backOnline) {
                    backOnline = it; AppSettings.notifyBackOnline = it
                }
                OutlinedButton(onClick = { Monitor.checkNow(context); toast("Prüfung gestartet …") }) {
                    Text("Jetzt prüfen")
                }
                Text(
                    "Einzelne Pis kannst du unter „Verbindung bearbeiten“ von der Überwachung ausnehmen. " +
                            "Das Widget fügst du über den Homescreen hinzu (lange tippen → Widgets → PiCommand). " +
                            "Android führt Hintergrundprüfungen frühestens alle 15 Minuten aus, im Energiesparmodus auch seltener.",
                    style = MaterialTheme.typography.bodySmall, color = Muted
                )
            }

            Section("Sicherheit") {
                SwitchRow(
                    "App-Sperre",
                    "Beim Öffnen per Fingerabdruck, Gesicht oder Geräte-PIN entsperren",
                    lock
                ) { on ->
                    if (on) {
                        val can = BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                        if (can == BiometricManager.BIOMETRIC_SUCCESS) {
                            lock = true; AppSettings.appLock = true
                        } else {
                            toast("Auf diesem Gerät ist keine Bildschirmsperre bzw. kein Fingerabdruck eingerichtet.")
                        }
                    } else {
                        lock = false; AppSettings.appLock = false
                    }
                }
            }

            Section("Updates") {
                SwitchRow(
                    "Automatisch nach Updates suchen",
                    "Beim Öffnen der App (max. alle 6 Std.) und bei aktiver Überwachung im Hintergrund",
                    autoUpdate
                ) { autoUpdate = it; AppSettings.autoUpdateCheck = it }
            }

            Section("Sicherung") {
                Text(
                    "Speichert alle Geräte inklusive Zugangsdaten, Befehlen und Sensoren verschlüsselt in einer Datei. " +
                            "Ohne das Passwort lässt sich die Datei nicht öffnen.",
                    style = MaterialTheme.typography.bodySmall, color = Muted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { exportPwDialog = true }, modifier = Modifier.weight(1f)) { Text("Sichern") }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                        Text("Wiederherstellen")
                    }
                }
            }
        }
    }

    if (exportPwDialog) {
        PasswordDialog(
            title = "Sicherung verschlüsseln",
            confirmTwice = true,
            onDismiss = { exportPwDialog = false }
        ) { pw ->
            exportPwDialog = false
            pendingExportPw = pw
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.GERMANY).format(Date())
            exportLauncher.launch("PiCommand-Sicherung-$date.picmd")
        }
    }

    importUri?.let { uri ->
        PasswordDialog(title = "Sicherung entschlüsseln", confirmTwice = false, onDismiss = { importUri = null }) { pw ->
            importUri = null
            scope.launch {
                val msg = try {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("Datei nicht lesbar")
                    }
                    val devices = withContext(Dispatchers.Default) { Backup.import(bytes, pw) }
                    devices.forEach { d ->
                        SshManager.disconnect(d.id)
                        DeviceStore.save(d)
                    }
                    "${devices.size} Gerät(e) wiederhergestellt."
                } catch (e: Exception) {
                    "Fehler: ${e.message}"
                }
                toast(msg)
            }
        }
    }
}

@Composable
private fun PasswordDialog(title: String, confirmTwice: Boolean, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    val valid = pw.length >= 6 && (!confirmTwice || pw == pw2)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    pw, { pw = it }, label = { Text("Passwort (mind. 6 Zeichen)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                if (confirmTwice) {
                    OutlinedTextField(
                        pw2, { pw2 = it }, label = { Text("Passwort wiederholen") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        isError = pw2.isNotEmpty() && pw != pw2
                    )
                    Text("Merk dir das Passwort gut – ohne es ist die Sicherung wertlos.",
                        style = MaterialTheme.typography.bodySmall, color = Danger)
                }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onOk(pw) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}
