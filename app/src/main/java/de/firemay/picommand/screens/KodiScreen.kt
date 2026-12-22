package de.firemay.picommand.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshClient
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.b64
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.SecretShell
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Kodi-Fernsteuerung über JSON-RPC – läuft per SSH auf dem Pi (curl an 127.0.0.1), daher auch unterwegs per Tunnel. */
private class KodiRpc(private val client: SshClient, private val d: Device) {
    class Result(val ok: Boolean, val json: JSONObject?, val problem: String?)

    suspend fun call(method: String, params: JSONObject? = null): Result {
        val req = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method)
        if (params != null) req.put("params", params)
        // Zugangsdaten und Text (kann ein Passwort sein) per Eingabe an curl, nicht in der Kommandozeile
        val conf = listOfNotNull(
            if (d.kodiUser.isNotBlank() || d.kodiPassword.isNotBlank()) SecretShell.curlOption("user", d.kodiUser + ":" + d.kodiPassword) else null,
            SecretShell.curlOption("data-binary", req.toString())
        ).joinToString("\n")
        val cmd = "command -v curl >/dev/null || { echo '@@NOCURL@@'; exit 0; }; " +
            "printf '%s\\n' ${shQuote(conf)} | curl -s -m 20 -K - -H 'Content-Type: application/json' " +
            "-w '\\n@@HTTP=%{http_code}' http://127.0.0.1:${d.kodiPort}/jsonrpc"
        val r = client.exec(cmd, 30_000, secret = true)
        if (r.out.contains("@@NOCURL@@")) return Result(false, null, tr("Auf dem Pi fehlt „curl“."))
        val code = Regex("@@HTTP=(\\d+)").find(r.out)?.groupValues?.get(1) ?: "000"
        val body = r.out.substringBefore("\n@@HTTP=").trim()
        return when (code) {
            "200" -> {
                val o = runCatching { JSONObject(body) }.getOrNull()
                val err = o?.optJSONObject("error")
                if (err != null) Result(false, o, err.optString("message"))
                else Result(true, o, null)
            }
            "401" -> Result(false, null, tr("Kodi hat Benutzername oder Passwort abgelehnt. Prüfe die Zugangsdaten über das Zahnrad oben."))
            "000" -> Result(false, null, tr("Kodi antwortet nicht. Läuft Kodi, und ist „Steuerung über HTTP erlauben“ eingeschaltet?"))
            else -> Result(false, null, tr("Kodi meldet HTTP-Fehler $code."))
        }
    }
}

private val LOG_ERROR = Regex("\\b(error|fatal)\\b", RegexOption.IGNORE_CASE)
private val LOG_WARN = Regex("\\bwarning\\b", RegexOption.IGNORE_CASE)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KodiScreen(device: Device, onBack: () -> Unit, onOpenFile: (String) -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val devices by DeviceStore.devices.collectAsState()
    val d = devices.firstOrNull { it.id == device.id } ?: device
    val rpc = remember(d.kodiPort, d.kodiUser, d.kodiPassword) { KodiRpc(client, d) }
    val kd = d.kodiDir.ifBlank { "/storage/.kodi" }
    val logPath = "$kd/temp/kodi.log"

    var status by remember { mutableStateOf<String?>(null) }
    var reachable by remember { mutableStateOf<Boolean?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var cacheSize by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var sendText by remember { mutableStateOf("") }
    var notifyText by remember { mutableStateOf("") }
    var settings by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var showLog by remember { mutableStateOf(false) }
    var askReboot by remember { mutableStateOf(false) }

    fun toast(m: String) = Toast.makeText(context, m, Toast.LENGTH_LONG).show()

    fun work(label: String, block: suspend () -> Unit) {
        scope.launch {
            busy = label
            try { block() } catch (e: Exception) { toast(tr("Fehler: ") + friendlyError(e)) } finally { busy = null }
        }
    }

    fun rpcAction(label: String, method: String, params: JSONObject? = null, done: String) = work(label) {
        val r = rpc.call(method, params)
        if (r.ok) toast(done) else { problem = r.problem; toast(r.problem ?: tr("Fehler")) }
    }

    LaunchedEffect(refresh, d.kodiPort, d.kodiUser, d.kodiPassword) {
        try {
            val r = rpc.call("Application.GetProperties", JSONObject().put("properties", org.json.JSONArray(listOf("name", "version"))))
            reachable = r.ok
            problem = r.problem
            status = r.json?.optJSONObject("result")?.let { res ->
                val v = res.optJSONObject("version")
                res.optString("name", "Kodi") + (v?.let { " ${it.optInt("major")}.${it.optInt("minor")}" } ?: "")
            }
            cacheSize = client.exec("du -sh ${shQuote("$kd/userdata/Thumbnails")} 2>/dev/null | cut -f1", 20_000).out.trim().ifBlank { "0" }
        } catch (e: Exception) {
            reachable = false
            problem = friendlyError(e)
        }
    }

    // Backup: erst auf dem Pi packen, dann aufs Handy laden
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gzip")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        work(tr("Erstelle Backup …")) {
            val out = kd.substringBeforeLast('/') + "/picommand-kodi-backup.tar.gz"
            val parent = kd.substringBeforeLast('/').ifBlank { "/" }
            val name = kd.substringAfterLast('/')
            val extra = if (d.isLibreElec) " .config" else ""
            val cmd = "cd ${shQuote(parent)} && (tar -czf ${shQuote(out)} --exclude=${shQuote("$name/userdata/Thumbnails")} --exclude=${shQuote("$name/temp")} ${shQuote(name)}$extra 2>/dev/null " +
                "|| tar -czf ${shQuote(out)} ${shQuote(name)}$extra) && echo '@@OK@@'"
            val r = client.exec(if (d.isLibreElec) client.sudo(cmd) else cmd, 20 * 60_000)
            if (!r.out.contains("@@OK@@")) throw IllegalStateException(r.text.ifBlank { tr("Backup fehlgeschlagen") })
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)!!.use { os -> client.sftp { it.get(out, os) } }
            }
            client.exec("rm -f ${shQuote(out)}", 15_000)
            toast(tr("Backup gespeichert"))
        }
    }

    // Backup wiederherstellen: Datei wählen → Rückfrage → hochladen, Kodi stoppen, entpacken, starten
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) restoreUri = uri
    }

    fun restore(uri: Uri) = work(tr("Spiele Backup ein …")) {
        val parent = kd.substringBeforeLast('/').ifBlank { "/" }
        val name = kd.substringAfterLast('/')
        val tmp = "$parent/picommand-restore.tar.gz"
        withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)!!.use { ins -> client.sftp { it.put(ins, tmp) } }
        }
        // Prüfen, ob es ein Kodi-Backup ist (enthält den Ordner .kodi)
        val check = client.exec("tar -tzf ${shQuote(tmp)} 2>/dev/null | grep -qE '^(\\./)?$name/' && echo '@@KODI@@'", 120_000)
        if (!check.out.contains("@@KODI@@")) {
            client.exec("rm -f ${shQuote(tmp)}", 15_000)
            throw IllegalStateException(tr("Das ist kein Kodi-Backup von PiCommand (Ordner $name nicht gefunden)."))
        }
        val svc = "systemctl list-unit-files 2>/dev/null | grep -q '^kodi.service'"
        val cmd = "if $svc; then systemctl stop kodi; fi; " +
            "tar -xzf ${shQuote(tmp)} -C ${shQuote(parent)}; rc=\$?; rm -f ${shQuote(tmp)}; " +
            "if $svc; then systemctl start kodi; fi; [ \$rc = 0 ] && echo '@@OK@@'"
        val r = client.exec(if (d.isLibreElec) client.sudo(cmd) else cmd, 20 * 60_000)
        if (!r.out.contains("@@OK@@")) throw IllegalStateException(r.text.ifBlank { tr("Wiederherstellen fehlgeschlagen") })
        toast(tr("Backup eingespielt – Kodi startet neu"))
        refresh++
    }

    // LibreELEC-Update: Datei vom Handy nach /storage/.update
    val updateLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        work(tr("Übertrage Update-Datei …")) {
            val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "update.tar"
            if (!(name.endsWith(".tar") || name.endsWith(".img.gz"))) throw IllegalStateException(tr("Bitte eine LibreELEC-Update-Datei (.tar oder .img.gz) wählen."))
            client.exec("mkdir -p /storage/.update", 10_000)
            withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)!!.use { ins -> client.sftp { it.put(ins, "/storage/.update/$name") } }
            }
            askReboot = true
        }
    }

    if (showLog) {
        KodiLogScreen(device, logPath, onBack = { showLog = false })
        return
    }

    PiScaffold(
        title = "Kodi",
        subtitle = (status ?: if (reachable == false) tr("nicht erreichbar") else "…") + " · " + d.displayName,
        onBack = onBack,
        actions = {
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) }
            IconButton(onClick = { settings = true }) { Icon(Icons.Filled.Settings, tr("Zugangsdaten")) }
        }
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            busy?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it, color = Muted, style = MaterialTheme.typography.bodySmall)
            }

            if (reachable == false) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF2A2310))) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("Kodi-Steuerung nicht verfügbar"), fontWeight = FontWeight.SemiBold, color = Amber)
                        Text(problem ?: "", style = MaterialTheme.typography.bodySmall)
                        Text(tr("So schaltest du sie ein: In Kodi Einstellungen → Dienste → Steuerung → „Steuerung über HTTP erlauben“ aktivieren und dort Benutzername und Passwort festlegen. Die gleichen Daten dann hier über das Zahnrad oben eintragen.\n\nWartung, Log und Backup unten funktionieren auch ohne."),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Section(tr("Bibliothek")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { rpcAction(tr("Starte Scan …"), "VideoLibrary.Scan", done = tr("Video-Scan gestartet")) }) { Text(tr("Videos aktualisieren")) }
                    OutlinedButton(onClick = { rpcAction(tr("Bereinige …"), "VideoLibrary.Clean", done = tr("Video-Bereinigung gestartet")) }) { Text(tr("Videos bereinigen")) }
                    OutlinedButton(onClick = { rpcAction(tr("Starte Scan …"), "AudioLibrary.Scan", done = tr("Musik-Scan gestartet")) }) { Text(tr("Musik aktualisieren")) }
                    OutlinedButton(onClick = { rpcAction(tr("Bereinige …"), "AudioLibrary.Clean", done = tr("Musik-Bereinigung gestartet")) }) { Text(tr("Musik bereinigen")) }
                }
                Text(tr("„Aktualisieren“ sucht neue Filme, Serien und Musik. „Bereinigen“ entfernt Einträge, deren Dateien es nicht mehr gibt."),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
            }

            Section(tr("Vom Handy an Kodi")) {
                OutlinedTextField(
                    sendText, { sendText = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(tr("Text in Kodi eingeben")) },
                    supportingText = { Text(tr("Für Suchfelder und Passwörter: In Kodi das Eingabefeld öffnen, hier tippen, senden.")) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        rpcAction(tr("Sende …"), "Input.SendText", JSONObject().put("text", sendText).put("done", true), tr("Text gesendet")); sendText = ""
                    }),
                    trailingIcon = {
                        IconButton(enabled = sendText.isNotEmpty(), onClick = {
                            rpcAction(tr("Sende …"), "Input.SendText", JSONObject().put("text", sendText).put("done", true), tr("Text gesendet")); sendText = ""
                        }) { Icon(Icons.AutoMirrored.Filled.Send, tr("Senden")) }
                    }
                )
                OutlinedTextField(
                    notifyText, { notifyText = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(tr("Nachricht auf dem Fernseher")) },
                    trailingIcon = {
                        IconButton(enabled = notifyText.isNotBlank(), onClick = {
                            rpcAction(tr("Sende …"), "GUI.ShowNotification",
                                JSONObject().put("title", "PiCommand").put("message", notifyText).put("displaytime", 8000), tr("Nachricht angezeigt"))
                            notifyText = ""
                        }) { Icon(Icons.AutoMirrored.Filled.Send, tr("Senden")) }
                    }
                )
            }

            Section(tr("Wartung")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { showLog = true }) { Text(tr("Kodi-Log")) }
                    OutlinedButton(onClick = { confirm = "restart" }) { Text(tr("Kodi neu starten")) }
                    OutlinedButton(onClick = { confirm = "cache" }) { Text(tr("Vorschaubilder leeren") + (cacheSize?.let { " ($it)" } ?: "")) }
                    OutlinedButton(onClick = {
                        backupLauncher.launch("kodi-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date()) + ".tar.gz")
                    }) { Text(tr("Backup aufs Handy")) }
                    OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("*/*")) }) { Text(tr("Backup wiederherstellen")) }
                }
            }

            Section(tr("Einstellungsdateien")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = {
                        val p = "$kd/userdata/advancedsettings.xml"
                        work(tr("Öffne …")) {
                            client.exec("[ -f ${shQuote(p)} ] || printf '<advancedsettings>\\n</advancedsettings>\\n' > ${shQuote(p)}", 10_000)
                            onOpenFile(p)
                        }
                    }) { Text("advancedsettings.xml") }
                    if (d.isLibreElec) {
                        OutlinedButton(onClick = {
                            val p = "/storage/.config/autostart.sh"
                            work(tr("Öffne …")) {
                                client.exec("[ -f $p ] || { printf '#!/bin/sh\\n# Wird beim Start von LibreELEC ausgeführt\\n' > $p; chmod +x $p; }", 10_000)
                                onOpenFile(p)
                            }
                        }) { Text("autostart.sh") }
                    }
                    OutlinedButton(onClick = { onOpenFile("$kd/userdata") }) { Text(tr("userdata-Ordner")) }
                }
            }

            if (d.isLibreElec) {
                Section(tr("LibreELEC-Update")) {
                    Text(tr("Lade die Update-Datei (.tar) von libreelec.tv aufs Handy, wähle sie hier aus und starte den Pi danach neu. LibreELEC installiert das Update beim Start."),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                    OutlinedButton(onClick = { updateLauncher.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Filled.Download, null)
                        Text(tr("Update-Datei auswählen"), Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }

    when (confirm) {
        "restart" -> ConfirmDialog(tr("Kodi neu starten?"), tr("Nur Kodi wird neu gestartet, der Pi läuft weiter. Eine laufende Wiedergabe wird beendet."), tr("Neu starten"),
            onConfirm = {
                confirm = null
                work(tr("Starte Kodi neu …")) {
                    val r = client.exec(client.sudo("systemctl list-unit-files 2>/dev/null | grep -q '^kodi.service' && systemctl restart kodi && echo '@@OK@@'"), 30_000)
                    if (r.out.contains("@@OK@@")) toast(tr("Kodi wird neu gestartet"))
                    else {
                        val q = rpc.call("Application.Quit")
                        toast(if (q.ok) tr("Kodi wurde beendet. Falls es nicht von selbst wieder startet, bitte am Pi neu starten.") else (q.problem ?: tr("Fehler")))
                    }
                }
            }, onDismiss = { confirm = null })
        "cache" -> ConfirmDialog(tr("Vorschaubilder leeren?"),
            tr("Löscht alle gespeicherten Vorschaubilder (Cover, Fanart) und startet Kodi neu. Kodi lädt sie danach nach und nach neu – das kann beim ersten Durchblättern etwas dauern."),
            tr("Leeren"), danger = true,
            onConfirm = {
                confirm = null
                work(tr("Leere Vorschaubilder …")) {
                    val clean = "rm -rf ${shQuote("$kd/userdata/Thumbnails")}/* ; rm -f ${shQuote("$kd/userdata/Database")}/Textures*.db"
                    val svc = "systemctl list-unit-files 2>/dev/null | grep -q '^kodi.service'"
                    val r = client.exec(client.sudo("if $svc; then systemctl stop kodi; $clean; systemctl start kodi; else $clean; fi; echo '@@OK@@'"), 120_000)
                    if (!r.out.contains("@@OK@@")) throw IllegalStateException(r.text)
                    toast(tr("Vorschaubilder geleert"))
                    refresh++
                }
            }, onDismiss = { confirm = null })
    }

    restoreUri?.let { uri ->
        ConfirmDialog(tr("Backup wiederherstellen?"),
            tr("Kodi wird kurz beendet, die Einstellungen, Add-ons und Bibliothek aus dem Backup werden eingespielt und Kodi startet wieder. Deine aktuellen Kodi-Einstellungen werden dabei überschrieben.") +
                (if (!d.isLibreElec) "\n\n" + tr("Bitte Kodi vorher auf dem Pi beenden.") else ""),
            tr("Wiederherstellen"), danger = true,
            onConfirm = { restoreUri = null; restore(uri) }, onDismiss = { restoreUri = null })
    }

    if (askReboot) {
        ConfirmDialog(tr("Update bereit"), tr("Die Update-Datei liegt auf dem Pi. Jetzt neu starten, damit LibreELEC das Update installiert? Das dauert ein paar Minuten – den Pi dabei nicht ausschalten."),
            tr("Jetzt neu starten"),
            onConfirm = {
                askReboot = false
                work(tr("Starte neu …")) {
                    runCatching { client.exec(client.sudo("nohup sh -c 'sleep 1; reboot' >/dev/null 2>&1 &"), 10_000) }
                    SshManager.disconnect(device.id)
                    toast(tr("Pi startet neu und installiert das Update"))
                }
            }, onDismiss = { askReboot = false })
    }

    if (settings) {
        var port by remember { mutableStateOf(d.kodiPort.toString()) }
        var user by remember { mutableStateOf(d.kodiUser) }
        var pass by remember { mutableStateOf(d.kodiPassword) }
        AlertDialog(
            onDismissRequest = { settings = false },
            title = { Text(tr("Kodi-Zugangsdaten")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Die Daten aus Kodi unter Einstellungen → Dienste → Steuerung (Webserver)."), style = MaterialTheme.typography.bodySmall, color = Muted)
                    OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, label = { Text("Port") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(user, { user = it }, label = { Text(tr("Benutzername")) }, singleLine = true)
                    OutlinedTextField(pass, { pass = it }, label = { Text(tr("Passwort")) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    DeviceStore.update(device.id) { it.copy(kodiPort = port.toIntOrNull() ?: 8080, kodiUser = user.trim(), kodiPassword = pass) }
                    settings = false
                }) { Text(tr("Speichern")) }
            },
            dismissButton = { TextButton(onClick = { settings = false }) { Text(tr("Abbrechen")) } }
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

/** Kodi-Log mit Hervorhebung, Filter, Suche, Download und Teilen */
@Composable
fun KodiLogScreen(device: Device, logPath: String, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var onlyProblems by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var useOld by remember { mutableStateOf(false) }
    val path = if (useOld) logPath.replace("kodi.log", "kodi.old.log") else logPath
    val listState = rememberLazyListState()
    BackHandler { onBack() }

    LaunchedEffect(reload, path) {
        loading = true
        try {
            val r = client.exec("tail -n 4000 ${shQuote(path)} 2>&1", 30_000)
            if (!r.ok) throw IllegalStateException(r.text.ifBlank { tr("Log nicht gefunden: $path") })
            lines = r.out.lines()
            error = null
        } catch (e: Exception) {
            error = friendlyError(e)
            lines = emptyList()
        }
        loading = false
    }

    val shown = lines.filter { l ->
        (!onlyProblems || LOG_ERROR.containsMatchIn(l) || LOG_WARN.containsMatchIn(l)) &&
            (query.isBlank() || l.contains(query, ignoreCase = true))
    }
    LaunchedEffect(shown.size, loading) { if (!loading && shown.isNotEmpty()) listState.scrollToItem(shown.size - 1) }

    val downloadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)!!.use { os -> client.sftp { it.get(path, os) } } }
                Toast.makeText(context, tr("Log gespeichert"), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, tr("Fehler: ") + friendlyError(e), Toast.LENGTH_LONG).show()
            }
        }
    }

    fun share() {
        scope.launch {
            try {
                val f = File(context.cacheDir, "share").apply { mkdirs() }.let { File(it, path.substringAfterLast('/')) }
                withContext(Dispatchers.IO) { f.outputStream().use { os -> client.sftp { it.get(path, os) } } }
                val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
                val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_SUBJECT, "kodi.log – ${device.displayName}").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(i, tr("Kodi-Log teilen")))
            } catch (e: Exception) {
                Toast.makeText(context, tr("Fehler: ") + friendlyError(e), Toast.LENGTH_LONG).show()
            }
        }
    }

    PiScaffold(
        title = path.substringAfterLast('/'),
        subtitle = tr("${shown.size} von ${lines.size} Zeilen") + " · " + device.displayName,
        onBack = onBack,
        actions = {
            IconButton(onClick = { reload++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) }
            IconButton(onClick = { downloadLauncher.launch(device.displayName + "-" + path.substringAfterLast('/')) }) { Icon(Icons.Filled.Download, tr("Herunterladen")) }
            IconButton(onClick = { share() }) { Icon(Icons.Filled.Share, tr("Teilen")) }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !onlyProblems, onClick = { onlyProblems = false }, label = { Text(tr("Alles")) })
                FilterChip(selected = onlyProblems, onClick = { onlyProblems = true }, label = { Text(tr("Nur Fehler & Warnungen")) })
                FilterChip(selected = useOld, onClick = { useOld = !useOld }, label = { Text(tr("Vorheriger Start")) })
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true,
                label = { Text(tr("Suchen")) })
            error?.let { Text(it, color = Danger, modifier = Modifier.padding(12.dp)) }
            SelectionContainer {
                LazyColumn(Modifier.fillMaxSize().background(Color(0xFF0B0C0E)).padding(6.dp), state = listState) {
                    itemsIndexed(shown) { _, l ->
                        val c = when {
                            LOG_ERROR.containsMatchIn(l) -> Color(0xFFFF6B6B)
                            LOG_WARN.containsMatchIn(l) -> Amber
                            else -> Color(0xFFD0D3D8)
                        }
                        Text(l, color = c, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp)
                    }
                }
            }
        }
    }
}
