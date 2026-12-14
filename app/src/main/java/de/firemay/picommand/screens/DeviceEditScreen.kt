package de.firemay.picommand.screens

import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.i18n.tr

import de.firemay.picommand.ui.Amber
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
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
    var altHost by remember { mutableStateOf(original.altHost) }
    var port by remember { mutableStateOf(original.port.toString()) }
    var user by remember { mutableStateOf(original.user) }
    var password by remember { mutableStateOf(original.password) }
    var useKey by remember { mutableStateOf(original.privateKey.isNotBlank()) }
    var key by remember { mutableStateOf(original.privateKey) }
    var passphrase by remember { mutableStateOf(original.keyPassphrase) }
    var mac by remember { mutableStateOf(original.mac) }
    var python by remember { mutableStateOf(original.python) }
    var monitor by remember { mutableStateOf(original.monitor) }
    var useTmux by remember { mutableStateOf(original.useTmux) }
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
        altHost = altHost.trim(),
        port = port.toIntOrNull() ?: 22,
        user = user.trim(),
        password = password,
        privateKey = if (useKey) key else "",
        keyPassphrase = if (useKey) passphrase else "",
        mac = mac.trim(),
        python = python.trim().ifBlank { "python3" },
        monitor = monitor,
        useTmux = useTmux,
        hostKey = currentHostKey,
        hostKeyType = if (currentHostKey.isEmpty()) "" else
            (DeviceStore.get(deviceId)?.hostKeyType ?: original.hostKeyType)
    )

    val valid = host.isNotBlank() && user.isNotBlank() && (password.isNotEmpty() || (useKey && key.isNotBlank()))

    PiScaffold(
        title = if (isNew) tr("Neues Gerät") else tr("Gerät bearbeiten"),
        onBack = onDone,
        actions = {
            IconButton(enabled = valid, onClick = { DeviceStore.save(build()); onDone() }) {
                Icon(Icons.Filled.Check, tr("Speichern"))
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
            OutlinedTextField(name, { name = it }, label = { Text(tr("Name (z. B. Pi Garage)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(host, { host = it }, label = { Text(tr("IP / Hostname")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrect = false,
                        capitalization = KeyboardCapitalization.None), modifier = Modifier.weight(1f))
                OutlinedTextField(port, { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(0.4f))
            }
            OutlinedTextField(altHost, { altHost = it.trim() }, label = { Text(tr("Adresse unterwegs (optional)")) }, singleLine = true,
                supportingText = { Text(tr("z. B. die Tailscale-Adresse 100.x.y.z – wird automatisch genutzt, wenn die normale Adresse nicht erreichbar ist.")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrect = false, capitalization = KeyboardCapitalization.None),
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                user, { user = it.trim() }, label = { Text(tr("Benutzer")) }, singleLine = true,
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
                label = { Text(if (useKey) tr("Passwort (optional, für sudo)") else tr("Passwort")) },
                singleLine = true,
                visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrect = false,
                    capitalization = KeyboardCapitalization.None
                ),
                trailingIcon = {
                    IconButton(onClick = { showPw = !showPw }) {
                        Icon(if (showPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, null)
                    }
                },
                supportingText = {
                    if (password.isNotEmpty()) {
                        Text(tr("${password.length} Zeichen · Prüfsumme ${CharCheck.checksum(password)}"), color = Muted)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            // Warnung bei Zeichen, die gleich aussehen, aber anders sind (z. B. ’ statt ')
            val oddPw = remember(password) { CharCheck.suspicious(password) }
            val oddUser = remember(user) { CharCheck.suspicious(user) }
            if (oddPw.isNotEmpty() || oddUser.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF3A2A10)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(tr("Achtung: ungewöhnliche Zeichen gefunden"), color = Amber, fontWeight = FontWeight.SemiBold)
                        (oddUser.map { tr("Benutzer") to it } + oddPw.map { tr("Passwort") to it }).forEach { (field, c) ->
                            Text(
                                "$field: ${CharCheck.describe(c)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Text(
                            tr("Diese Zeichen sehen aus wie normale Zeichen, sind für den Pi aber andere. ") +
                                    tr("Das passiert oft durch die Tastatur (z. B. Fire-Tablets)."),
                            style = MaterialTheme.typography.bodySmall, color = Muted,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        if (CharCheck.canFix(password) || CharCheck.canFix(user)) {
                            TextButton(onClick = {
                                password = CharCheck.fix(password)
                                user = CharCheck.fix(user)
                            }) { Text(tr("In normale Zeichen umwandeln")) }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !useKey, onClick = { useKey = false }, label = { Text(tr("Passwort")) })
                FilterChip(selected = useKey, onClick = { useKey = true }, label = { Text(tr("SSH-Schlüssel")) })
            }
            if (useKey) {
                OutlinedTextField(
                    key, { key = it },
                    label = { Text(tr("Privater Schlüssel (RSA / ED25519, kompletter Text)")) },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth().height(160.dp)
                )
                OutlinedTextField(passphrase, { passphrase = it }, label = { Text(tr("Passphrase (optional)")) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            }

            Text(tr("Optional"), style = MaterialTheme.typography.titleSmall, color = Muted, modifier = Modifier.padding(top = 8.dp))
            OutlinedTextField(mac, { mac = it }, label = { Text(tr("MAC-Adresse für Wake-on-LAN")) }, singleLine = true,
                placeholder = { Text("AA:BB:CC:DD:EE:FF") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(python, { python = it }, label = { Text(tr("Python für Sensoren")) }, singleLine = true,
                supportingText = { Text(tr("z. B. python3 oder /home/pi/venv/bin/python")) }, modifier = Modifier.fillMaxWidth())
            CheckRow(tr("In Hintergrund-Überwachung und Widget einbeziehen"), monitor) { monitor = it }
            CheckRow(tr("Terminal in tmux starten (übersteht Verbindungsabbrüche)"), useTmux) { useTmux = it }
            if (useTmux) {
                Text(
                    tr("Programme laufen auf dem Pi weiter, auch wenn die Verbindung abreißt. Die App verbindet sich ") +
                            tr("automatisch neu. Voraussetzung auf dem Pi: sudo apt install tmux"),
                    style = MaterialTheme.typography.bodySmall, color = Muted
                )
            }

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
                ) { Text(if (testing) tr("Teste …") else tr("Verbindung testen")) }
                Button(enabled = valid, onClick = { DeviceStore.save(build()); onDone() }) { Text(tr("Speichern")) }
            }
            testResult?.let { (ok, msg) ->
                Text(
                    (if (ok) tr("✓ Verbunden: ") else "✗ ") + msg,
                    color = if (ok) PiGreen else Danger
                )
            }

            // ---------- Anmeldung per Schlüssel ----------
            Text(tr("Anmeldung ohne Passwort"), style = MaterialTheme.typography.titleSmall, color = Muted,
                modifier = Modifier.padding(top = 16.dp))
            Text(
                tr("Erzeugt einen sicheren SSH-Schlüssel auf dem Handy und trägt ihn auf dem Pi ein. ") +
                        tr("Danach meldet sich die App mit dem Schlüssel an. Das Passwort bleibt nur für sudo gespeichert."),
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
                            true to tr("$type-Schlüssel eingerichtet und gespeichert.")
                        } catch (e: Exception) {
                            false to friendlyError(e)
                        } finally {
                            keyBusy = false
                        }
                    }
                }
            ) { Text(if (keyBusy) tr("Richte ein …") else tr("SSH-Schlüssel erzeugen & übertragen")) }
            if (password.isEmpty()) {
                Text(tr("Dafür muss zuerst das Passwort eingetragen sein."), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            keyResult?.let { (ok, msg) -> Text((if (ok) "✓ " else "✗ ") + msg, color = if (ok) PiGreen else Danger) }

            // ---------- Passwort-Anmeldung am Pi abschalten ----------
            if (useKey && key.isNotBlank() && password.isNotEmpty() && user != "root") {
                var pwBusy by remember { mutableStateOf(false) }
                var pwMsg by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
                var askDisable by remember { mutableStateOf(false) }
                Text(tr("Passwort-Anmeldung am Pi"), style = MaterialTheme.typography.titleSmall, color = Muted,
                    modifier = Modifier.padding(top = 12.dp))
                Text(
                    tr("Wenn die Schlüssel-Anmeldung funktioniert, kannst du die Anmeldung per Passwort am Pi ganz abschalten. ") +
                        tr("Dann kann niemand mehr Passwörter durchprobieren. Andere Geräte (PC, zweites Handy) brauchen danach ebenfalls einen Schlüssel."),
                    style = MaterialTheme.typography.bodySmall, color = Muted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !pwBusy, onClick = { askDisable = true }) { Text(tr("Abschalten")) }
                    OutlinedButton(enabled = !pwBusy, onClick = {
                        pwBusy = true; pwMsg = null
                        scope.launch {
                            pwMsg = try {
                                val c = de.firemay.picommand.ssh.SshClient(build())
                                try {
                                    val r = c.exec(c.sudo("rm -f /etc/ssh/sshd_config.d/10-picommand.conf && sshd -t && " +
                                        "(systemctl reload ssh 2>/dev/null || systemctl reload sshd) && echo '@@OK@@'"), 30_000)
                                    if (!r.out.contains("@@OK@@")) throw IllegalStateException(r.text)
                                } finally { c.disconnect() }
                                true to tr("Passwort-Anmeldung ist wieder erlaubt.")
                            } catch (e: Exception) { false to friendlyError(e) } finally { pwBusy = false }
                        }
                    }) { Text(tr("Wieder erlauben")) }
                }
                pwMsg?.let { (ok, msg) -> Text((if (ok) "✓ " else "✗ ") + msg, color = if (ok) PiGreen else Danger) }
                if (askDisable) {
                    ConfirmDialog(
                        tr("Passwort-Anmeldung abschalten?"),
                        tr("PiCommand prüft zuerst, ob die Anmeldung nur mit dem Schlüssel klappt, und schaltet erst dann ab. ") +
                            tr("Danach kommst du nur noch mit diesem Schlüssel (oder am Pi selbst mit Tastatur) hinein. Rückgängig machen geht hier über „Wieder erlauben“."),
                        tr("Abschalten"), danger = true,
                        onConfirm = {
                            askDisable = false
                            pwBusy = true; pwMsg = null
                            scope.launch {
                                pwMsg = try {
                                    val d = build()
                                    // 1. Gegenprobe: nur Schlüssel, ohne Passwort
                                    val keyOnly = de.firemay.picommand.ssh.SshClient(d.copy(password = ""))
                                    try {
                                        if (!keyOnly.exec("echo ok", 15_000).out.contains("ok"))
                                            throw IllegalStateException(tr("Anmeldung nur mit Schlüssel klappt nicht – Abbruch, nichts geändert."))
                                    } finally { keyOnly.disconnect() }
                                    // 2. Abschalten über eine eigene Datei in sshd_config.d (sauber rückgängig zu machen)
                                    val c = de.firemay.picommand.ssh.SshClient(d)
                                    try {
                                        val r = c.exec(c.sudo(
                                            "grep -qE '^[[:space:]]*Include[[:space:]]+/etc/ssh/sshd_config.d' /etc/ssh/sshd_config || { echo '@@NOINC@@'; exit 0; }; " +
                                                "mkdir -p /etc/ssh/sshd_config.d && " +
                                                "printf 'PasswordAuthentication no\nKbdInteractiveAuthentication no\n' > /etc/ssh/sshd_config.d/10-picommand.conf && " +
                                                "if sshd -t; then (systemctl reload ssh 2>/dev/null || systemctl reload sshd) && echo '@@OK@@'; " +
                                                "else rm -f /etc/ssh/sshd_config.d/10-picommand.conf; echo '@@BAD@@'; fi"), 30_000)
                                        when {
                                            r.out.contains("@@NOINC@@") -> throw IllegalStateException(tr("Dieses System liest keine Zusatzdateien für SSH ein. Bitte von Hand in /etc/ssh/sshd_config ändern (siehe Hilfe „SSH-Schlüssel“)."))
                                            r.out.contains("@@BAD@@") -> throw IllegalStateException(tr("SSH-Prüfung fehlgeschlagen – nichts geändert."))
                                            !r.out.contains("@@OK@@") -> throw IllegalStateException(r.text)
                                        }
                                    } finally { c.disconnect() }
                                    true to tr("Passwort-Anmeldung am Pi ist abgeschaltet. Nur noch Schlüssel funktionieren.")
                                } catch (e: Exception) { false to friendlyError(e) } finally { pwBusy = false }
                            }
                        },
                        onDismiss = { askDisable = false }
                    )
                }
            }

            // ---------- Host-Schlüssel ----------
            Text(tr("Host-Schlüssel des Pi"), style = MaterialTheme.typography.titleSmall, color = Muted,
                modifier = Modifier.padding(top = 16.dp))
            if (currentHostKey.isEmpty()) {
                Text(
                    tr("Noch nicht gespeichert – wird bei der nächsten Verbindung gemerkt. Ändert er sich später, warnt die App."),
                    style = MaterialTheme.typography.bodySmall, color = Muted
                )
            } else {
                Text(
                    HostKeyUtil.fingerprint(currentHostKey),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )
                OutlinedButton(onClick = { resetHostKey = true }) { Text(tr("Zurücksetzen (nach Neuinstallation des Pi)")) }
            }
            if (resetHostKey) {
                Text(tr("Wird beim Speichern zurückgesetzt und bei der nächsten Verbindung neu gemerkt."),
                    style = MaterialTheme.typography.bodySmall, color = Danger)
            }
        }
    }
}
