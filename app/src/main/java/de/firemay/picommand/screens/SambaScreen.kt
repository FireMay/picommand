package de.firemay.picommand.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.b64Pipe
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.MissingTool
import de.firemay.picommand.ui.MissingToolCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch

private data class Share(val name: String, val path: String, val writable: Boolean)

/** Eigene Freigaben liegen in einer Datei, die smb.conf einbindet – so bleibt die Original-Konfiguration unberührt. */
private const val SHARES_FILE = "/etc/samba/picommand-shares.conf"

/** Pi als NAS: Ordner per Samba im Heimnetz freigeben (Windows, Mac, Linux, Android, Fernseher). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SambaScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    var installed by remember { mutableStateOf<Boolean?>(null) }
    var active by remember { mutableStateOf(false) }
    var shares by remember { mutableStateOf<List<Share>>(emptyList()) }
    var hasUser by remember { mutableStateOf(false) }
    var mounts by remember { mutableStateOf<List<String>>(emptyList()) }
    var add by remember { mutableStateOf(false) }
    var setPw by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<Share?>(null) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }
    val home = if (device.user == "root") "/root" else "/home/${device.user}"

    LaunchedEffect(refresh) {
        loading = true
        try {
            val r = client.exec(
                "export LC_ALL=C PATH=\"${'$'}PATH:/usr/sbin:/sbin\"; command -v smbd >/dev/null && echo '@@SMB@@'; systemctl is-active smbd 2>/dev/null; echo '@@SHARES@@'; " +
                    "cat $SHARES_FILE 2>/dev/null; echo '@@USERS@@'; " + client.sudo("pdbedit -L 2>/dev/null") + "; echo '@@MNT@@'; " +
                    "findmnt -rn -o TARGET | grep -E '^/(mnt|media|srv)/'", 20_000
            )
            installed = r.out.contains("@@SMB@@")
            active = r.out.substringBefore("@@SHARES@@").lines().any { it.trim() == "active" }
            val conf = r.out.substringAfter("@@SHARES@@").substringBefore("@@USERS@@")
            shares = Regex("""\[([^\]]+)\]([^\[]*)""").findAll(conf).map { m ->
                val body = m.groupValues[2]
                Share(m.groupValues[1].trim(),
                    Regex("""(?m)^\s*path\s*=\s*(.+)$""").find(body)?.groupValues?.get(1)?.trim().orEmpty(),
                    Regex("""(?m)^\s*read only\s*=\s*no""").containsMatchIn(body))
            }.toList()
            hasUser = r.out.substringAfter("@@USERS@@").substringBefore("@@MNT@@").lines().any { it.startsWith(device.user + ":") }
            mounts = r.out.substringAfter("@@MNT@@").lines().map { it.trim() }.filter { it.isNotBlank() }
        } catch (e: Exception) {
            output = tr("Fehler") to friendlyError(e)
        }
        loading = false
    }

    fun act(title: String, cmd: String) {
        output = title to null
        running = true
        scope.launch {
            val text = try {
                val r = client.exec(client.sudo("export LC_ALL=C; $cmd"), 120_000)
                if (r.ok) r.text.ifBlank { tr("Erledigt.") } else tr("Fehler (Exit ${r.code}):\n${r.text}")
            } catch (e: Exception) { tr("Fehler: ") + friendlyError(e) }
            output = title to text
            running = false
            refresh++
        }
    }

    fun writeShares(list: List<Share>): String {
        val conf = buildString {
            appendLine("# Von PiCommand verwaltet – Freigaben bitte in der App ändern")
            list.forEach { s ->
                appendLine()
                appendLine("[${s.name}]")
                appendLine("   path = ${s.path}")
                appendLine("   browseable = yes")
                appendLine("   read only = ${if (s.writable) "no" else "yes"}")
                appendLine("   guest ok = no")
                appendLine("   valid users = ${device.user}")
                appendLine("   force user = ${device.user}")
                appendLine("   create mask = 0664")
                appendLine("   directory mask = 0775")
            }
        }
        return b64Pipe(conf) + " > $SHARES_FILE && " +
            "(grep -q 'include = $SHARES_FILE' /etc/samba/smb.conf || printf '\\n[global]\\n   include = $SHARES_FILE\\n' >> /etc/samba/smb.conf) && " +
            "testparm -s >/dev/null 2>&1 && systemctl restart smbd && systemctl enable smbd >/dev/null 2>&1; echo OK"
    }

    PiScaffold(
        title = tr("Freigaben (NAS)"),
        subtitle = device.displayName,
        onBack = onBack,
        actions = {
            if (installed == true) IconButton(onClick = { add = true }) { Icon(Icons.Filled.Add, tr("Freigabe hinzufügen")) }
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(tr("Gib Ordner oder USB-Laufwerke im Heimnetz frei – dann siehst du sie am PC, Mac, Handy oder Fernseher wie ein Netzlaufwerk."),
                style = MaterialTheme.typography.bodySmall, color = Muted)
            when (installed) {
                null -> {}
                false -> MissingToolCard(
                    device,
                    MissingTool(
                        title = tr("Samba ist nicht installiert"),
                        text = tr("Samba ist das Programm, mit dem Windows, Mac und Android auf Ordner im Netz zugreifen. PiCommand installiert es und legt danach deine Freigaben an."),
                        installLabel = tr("Samba installieren"),
                        installCmd = "apt-get install -y samba || (apt-get update -qq && apt-get install -y samba)"
                    ),
                    onInstalled = { refresh++ }
                )
                true -> {
                    if (!hasUser) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(tr("Zuerst ein Freigabe-Passwort festlegen"), fontWeight = FontWeight.SemiBold)
                            Text(tr("Samba hat eigene Passwörter. Beim Verbinden meldest du dich mit „${device.user}“ und diesem Passwort an."),
                                style = MaterialTheme.typography.bodySmall)
                            Button(onClick = { setPw = true }) { Text(tr("Passwort festlegen")) }
                        }
                    }
                    if (shares.isEmpty()) Text(tr("Noch keine Freigaben. Oben auf + tippen."), color = Muted)
                    shares.forEach { s ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(s.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    Text(if (s.writable) tr("Lesen & Schreiben") else tr("Nur lesen"), style = MaterialTheme.typography.labelMedium, color = Muted)
                                }
                                Text(s.path, style = MaterialTheme.typography.bodySmall, color = Muted)
                                SelectionContainer {
                                    Column {
                                        Text("Windows: \\\\${device.host}\\${s.name}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                                        Text("Mac/Linux/Android: smb://${device.host}/${s.name}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                TextButton(enabled = !running, onClick = { remove = s }) { Text(tr("Freigabe entfernen"), color = Danger) }
                            }
                        }
                    }
                    if (hasUser) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { setPw = true }) { Text(tr("Passwort ändern")) }
                        Text(if (active) "✓ " + tr("Samba läuft") else tr("Samba gestoppt"), color = if (active) PiGreen else Danger,
                            modifier = Modifier.align(Alignment.CenterVertically))
                    }
                }
            }
        }
    }

    if (add) {
        var name by remember { mutableStateOf("") }
        var path by remember { mutableStateOf(home) }
        var writable by remember { mutableStateOf(true) }
        val clean = name.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        val ok = clean.isNotBlank() && path.startsWith("/") && shares.none { it.name.equals(clean, true) }
        AlertDialog(
            onDismissRequest = { add = false },
            title = { Text(tr("Freigabe hinzufügen")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(tr("Name im Netz")) },
                        supportingText = { Text(tr("z. B. Filme, Fotos, Daten")) })
                    OutlinedTextField(path, { path = it.trim() }, singleLine = true, label = { Text(tr("Ordner auf dem Pi")) })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (listOf(home) + mounts).forEach { m -> FilterChip(selected = path == m, onClick = { path = m }, label = { Text(m) }) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(writable, { writable = it }); Text(tr("Schreiben erlauben")) }
                }
            },
            confirmButton = {
                TextButton(enabled = ok, onClick = {
                    add = false
                    act(tr("Freigabe anlegen"), "mkdir -p ${shQuote(path)} && " + writeShares(shares + Share(clean, path, writable)))
                }) { Text(tr("Anlegen")) }
            },
            dismissButton = { TextButton(onClick = { add = false }) { Text(tr("Abbrechen")) } }
        )
    }
    if (setPw) {
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { setPw = false },
            title = { Text(tr("Freigabe-Passwort")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Benutzer: ${device.user}"), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(pw, { pw = it }, singleLine = true, label = { Text(tr("Passwort")) }, visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = {
                TextButton(enabled = pw.length >= 4, onClick = {
                    setPw = false
                    val both = b64Pipe(pw + "\n" + pw + "\n")
                    act(tr("Passwort festlegen"), "$both | smbpasswd -s -a ${shQuote(device.user)} && smbpasswd -e ${shQuote(device.user)} >/dev/null && echo OK")
                }) { Text(tr("Speichern")) }
            },
            dismissButton = { TextButton(onClick = { setPw = false }) { Text(tr("Abbrechen")) } }
        )
    }
    remove?.let { s ->
        ConfirmDialog(tr("Freigabe „${s.name}“ entfernen?"), tr("Nur die Freigabe wird entfernt – die Dateien im Ordner bleiben erhalten."), tr("Entfernen"), danger = true,
            onConfirm = { remove = null; act(tr("Freigabe entfernen"), writeShares(shares.filterNot { it.name == s.name })) },
            onDismiss = { remove = null })
    }
    output?.let { (t, text) -> OutputDialog(t, text, running, onDismiss = { if (!running) output = null }) }
}
