package de.firemay.picommand.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.ssh.HostKeyUtil
import de.firemay.picommand.ssh.KeyTools
import de.firemay.picommand.ssh.SshClient
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch

@Composable
fun DeviceEditScreen(
    deviceId: String,
    onDone: () -> Unit,
    prefillHost: String = "",
    prefillName: String = "",
    prefillPort: Int = 22
) {
    val original = remember(deviceId) {
        DeviceStore.get(deviceId) ?: Device(host = prefillHost, name = prefillName, port = prefillPort)
    }
    val isNew = DeviceStore.get(deviceId) == null

    var name by remember { mutableStateOf(original.name) }
    var host by remember { mutableStateOf(original.host) }
    var port by remember { mutableStateOf(original.port.toString()) }
    var user by remember { mutableStateOf(original.user) }
    var password by remember { mutableStateOf(original.password) }
    var useKey by remember { mutableStateOf(original.privateKey.isNotBlank()) }
    var key by remember { mutableStateOf(original.privateKey) }
    var passphrase by remember { mutableStateOf(original.keyPassphrase) }
    var mac by remember { mutableStateOf(original.mac) }
    var python by remember { mutableStateOf(original.python) }
    var monitor by remember { mutableStateOf(original.monitor) }
    var showPw by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var testing by remember { mutableStateOf(false) }
    var resetHostKey by remember { mutableStateOf(false) }
    var keyBusy by remember { mutableStateOf(false) }
    var keyResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val storedDevices by DeviceStore.devices.collectAsState()
    val currentHostKey = if (resetHostKey) "" else (storedDevices.firstOrNull { it.id == deviceId }?.hostKey ?: original.hostKey)
    val scope = rememberCoroutineScope()

    fun build(): Device = original.copy(
        name = name.trim(),
        host = host.trim(),
        port = port.toIntOrNull() ?: 22,
        user = user.trim(),
        password = password,
        privateKey = if (useKey) key else "",
        keyPassphrase = if (useKey) passphrase else "",
        mac = mac.trim(),
        python = python.trim().ifBlank { "python3" },
        monitor = monitor,
        hostKey = currentHostKey,
        hostKeyType = if (currentHostKey.isEmpty()) "" else
            (DeviceStore.get(deviceId)?.hostKeyType ?: original.hostKeyType)
    )

    val valid = host.isNotBlank() && user.isNotBlank() && (password.isNotEmpty() || (useKey && key.isNotBlank()))

    PiScaffold(
        title = if (isNew) "Neues Gerät" else "Gerät bearbeiten",
        onBack = onDone,
        actions = {
            IconButton(enabled = valid, onClick = { DeviceStore.save(build()); onDone() }) {
                Icon(Icons.Filled.Check, "Speichern")
            }
        }
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(name, { name = it }, label = { Text("Name (z. B. Pi Garage)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(host, { host = it }, label = { Text("IP / Hostname") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrect = false,
                        capitalization = KeyboardCapitalization.None), modifier = Modifier.weight(1f))
                OutlinedTextField(port, { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(0.4f))
            }
            OutlinedTextField(
                user, { user = it.trim() }, label = { Text("Benutzer") }, singleLine = true,
                // keine Autokorrektur / Großschreibung – sonst wird aus "pi" schnell "Pi"
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    autoCorrect = false,
                    capitalization = KeyboardCapitalization.None
                ),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                password, { password = it },
                label = { Text(if (useKey) "Passwort (optional, für sudo)" else "Passwort") },
                singleLine = true,
                visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showPw = !showPw }) {
                        Icon(if (showPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, null)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !useKey, onClick = { useKey = false }, label = { Text("Passwort") })
                FilterChip(selected = useKey, onClick = { useKey = true }, label = { Text("SSH-Schlüssel") })
            }
            if (useKey) {
                OutlinedTextField(
                    key, { key = it },
                    label = { Text("Privater Schlüssel (RSA / ED25519, kompletter Text)") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth().height(160.dp)
                )
                OutlinedTextField(passphrase, { passphrase = it }, label = { Text("Passphrase (optional)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            }

            Text("Optional", style = MaterialTheme.typography.titleSmall, color = Muted, modifier = Modifier.padding(top = 8.dp))
            OutlinedTextField(mac, { mac = it }, label = { Text("MAC-Adresse für Wake-on-LAN") }, singleLine = true,
                placeholder = { Text("AA:BB:CC:DD:EE:FF") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(python, { python = it }, label = { Text("Python für Sensoren") }, singleLine = true,
                supportingText = { Text("z. B. python3 oder /home/pi/venv/bin/python") }, modifier = Modifier.fillMaxWidth())
            CheckRow("In Hintergrund-Überwachung und Widget einbeziehen", monitor) { monitor = it }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    enabled = valid && !testing,
                    onClick = {
                        testing = true
                        testResult = null
                        scope.launch {
                            val client = SshClient(build())
                            testResult = try {
                                val r = client.exec("echo ok; hostname; tr -d '\\0' < /proc/device-tree/model 2>/dev/null")
                                true to r.out.lines().drop(1).filter { it.isNotBlank() }.joinToString(" · ")
                            } catch (e: Exception) {
                                false to friendlyError(e)
                            } finally {
                                client.disconnect()
                                testing = false
                            }
                        }
                    }
                ) { Text(if (testing) "Teste …" else "Verbindung testen") }
                Button(enabled = valid, onClick = { DeviceStore.save(build()); onDone() }) { Text("Speichern") }
            }
            testResult?.let { (ok, msg) ->
                Text(
                    (if (ok) "✓ Verbunden: " else "✗ ") + msg,
                    color = if (ok) PiGreen else Danger
                )
            }

            // ---------- Anmeldung per Schlüssel ----------
            Text("Anmeldung ohne Passwort", style = MaterialTheme.typography.titleSmall, color = Muted,
                modifier = Modifier.padding(top = 16.dp))
            Text(
                "Erzeugt einen sicheren SSH-Schlüssel auf dem Handy und trägt ihn auf dem Pi ein. " +
                        "Danach meldet sich die App mit dem Schlüssel an. Das Passwort bleibt nur für sudo gespeichert.",
                style = MaterialTheme.typography.bodySmall, color = Muted
            )
            OutlinedButton(
                enabled = valid && !keyBusy && password.isNotEmpty(),
                onClick = {
                    keyBusy = true
                    keyResult = null
                    scope.launch {
                        keyResult = try {
                            val (updated, type) = KeyTools.setupKeyLogin(build())
                            key = updated.privateKey
                            passphrase = ""
                            useKey = true
                            DeviceStore.save(updated)
                            true to "$type-Schlüssel eingerichtet und gespeichert."
                        } catch (e: Exception) {
                            false to friendlyError(e)
                        } finally {
                            keyBusy = false
                        }
                    }
                }
            ) { Text(if (keyBusy) "Richte ein …" else "SSH-Schlüssel erzeugen & übertragen") }
            if (password.isEmpty()) {
                Text("Dafür muss zuerst das Passwort eingetragen sein.", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            keyResult?.let { (ok, msg) -> Text((if (ok) "✓ " else "✗ ") + msg, color = if (ok) PiGreen else Danger) }

            // ---------- Host-Schlüssel ----------
            Text("Host-Schlüssel des Pi", style = MaterialTheme.typography.titleSmall, color = Muted,
                modifier = Modifier.padding(top = 16.dp))
            if (currentHostKey.isEmpty()) {
                Text(
                    "Noch nicht gespeichert – wird bei der nächsten Verbindung gemerkt. Ändert er sich später, warnt die App.",
                    style = MaterialTheme.typography.bodySmall, color = Muted
                )
            } else {
                Text(
                    HostKeyUtil.fingerprint(currentHostKey),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )
                OutlinedButton(onClick = { resetHostKey = true }) { Text("Zurücksetzen (nach Neuinstallation des Pi)") }
            }
            if (resetHostKey) {
                Text("Wird beim Speichern zurückgesetzt und bei der nächsten Verbindung neu gemerkt.",
                    style = MaterialTheme.typography.bodySmall, color = Danger)
            }
        }
    }
}
