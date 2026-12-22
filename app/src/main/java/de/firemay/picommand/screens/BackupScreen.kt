package de.firemay.picommand.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.ShellSafe
import de.firemay.picommand.ssh.b64Pipe
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Sicherungsskript auf dem Pi. Liest /etc/picommand-backup.conf (PATHS, TARGET, KEEP); optional Ziel als 1. Argument. */
private val BACKUP_SCRIPT = """#!/bin/sh
# PiCommand-Backup – erstellt ein .tar.gz der eingestellten Ordner
. /etc/picommand-backup.conf || exit 1
T="${'$'}{1:-${'$'}TARGET}"
[ -n "${'$'}T" ] || { echo "Kein Ziel"; exit 1; }
mkdir -p "${'$'}T" || exit 1
# Sicherungen enthalten Passwörter und Schlüssel: nur root darf sie lesen (auch die älteren)
umask 077
chmod 600 "${'$'}T"/${'$'}(hostname)-*.tar.gz 2>/dev/null
ERR=${'$'}(mktemp) || exit 1
trap 'rm -f "${'$'}ERR"' EXIT
f="${'$'}T/${'$'}(hostname)-${'$'}(date +%Y-%m-%d_%H%M).tar.gz"
cd / || exit 1
tar -czpf "${'$'}f.part" --exclude='*/.cache' --exclude='*/.picommand-trash' --exclude='*/.picommand-tmp' ${'$'}PATHS 2>"${'$'}ERR"
rc=${'$'}?
# tar meldet 1, wenn sich Dateien während der Sicherung geändert haben – das ist ok
if [ ${'$'}rc -le 1 ] && [ -s "${'$'}f.part" ]; then mv "${'$'}f.part" "${'$'}f"; else rm -f "${'$'}f.part"; cat "${'$'}ERR"; exit 1; fi
if [ -z "${'$'}1" ] && [ "${'$'}{KEEP:-0}" -gt 0 ]; then
  ls -1t "${'$'}T"/${'$'}(hostname)-*.tar.gz 2>/dev/null | tail -n +${'$'}((KEEP+1)) | while IFS= read -r x; do rm -f -- "${'$'}x"; done
fi
echo "${'$'}f"
"""

private data class BackupFile(val path: String, val size: String, val date: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val home = if (device.user == "root") "root" else "home/${device.user}"

    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    var pHome by remember { mutableStateOf(true) }
    var pEtc by remember { mutableStateOf(true) }
    var pDocker by remember { mutableStateOf(false) }
    var extra by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var interval by remember { mutableStateOf("off") } // off, daily, weekly
    var keep by remember { mutableStateOf("7") }
    var files by remember { mutableStateOf<List<BackupFile>>(emptyList()) }
    var mounts by remember { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }
    var restore by remember { mutableStateOf<String?>(null) }
    var imageState by remember { mutableStateOf("") }
    var askImage by remember { mutableStateOf(false) }

    fun toast(m: String) = Toast.makeText(context, m, Toast.LENGTH_LONG).show()
    val badExtra = extra.split('\n', ',').map { it.trim().trimStart('/') }.filter { it.isNotBlank() && !ShellSafe.isListedPath(it) }
    fun paths(): String = buildList {
        if (pHome) add(home)
        if (pEtc) add("etc")
        if (pDocker) { add("opt"); add("var/lib/docker/volumes") }
        extra.split('\n', ',').map { it.trim().trimStart('/') }.filter { ShellSafe.isListedPath(it) }.forEach { add(it) }
    }.distinct().joinToString(" ")

    // Ältere Versionen haben die Kopie fürs Handy auf dem Pi liegen lassen: Reste (älter als ein Tag) entfernen
    LaunchedEffect(Unit) {
        val dir = shQuote("/$home/.picommand-tmp")
        runCatching { client.exec(client.sudo("[ -d $dir ] && find $dir -xdev -type f -mmin +1440 -delete"), 30_000) }
    }

    LaunchedEffect(refresh) {
        loading = true
        try {
            val r = client.exec(
                "cat /etc/picommand-backup.conf 2>/dev/null; echo '@@CRON@@'; cat /etc/cron.d/picommand-backup 2>/dev/null; echo '@@MNT@@'; " +
                    "findmnt -rn -o TARGET -t ext4,vfat,exfat,ntfs,ntfs3,btrfs,xfs,nfs,nfs4,cifs | grep -E '^/(mnt|media|srv)/' ; echo '@@IMG@@'; " +
                    "systemctl is-active picommand-image 2>/dev/null; cat /run/picommand-image.state 2>/dev/null", 20_000
            )
            val conf = r.out.substringBefore("@@CRON@@")
            fun v(k: String) = Regex("^$k=\"?([^\"\\n]*)\"?", RegexOption.MULTILINE).find(conf)?.groupValues?.get(1)
            v("PATHS")?.let { p ->
                val list = p.split(' ').filter { it.isNotBlank() }
                pHome = home in list; pEtc = "etc" in list; pDocker = "opt" in list
                extra = list.filter { it !in setOf(home, "etc", "opt", "var/lib/docker/volumes") }.joinToString("\n") { "/$it" }
            }
            v("TARGET")?.let { target = it }
            v("KEEP")?.let { keep = it }
            val cron = r.out.substringAfter("@@CRON@@").substringBefore("@@MNT@@")
            interval = when {
                cron.contains("picommand-backup") && Regex("\\s\\*\\s\\*\\s0\\s").containsMatchIn(cron) -> "weekly"
                cron.contains("picommand-backup") -> "daily"
                else -> "off"
            }
            mounts = r.out.substringAfter("@@MNT@@").substringBefore("@@IMG@@").lines().map { it.trim() }.filter { it.isNotBlank() }
            imageState = r.out.substringAfter("@@IMG@@").trim()
            if (target.isNotBlank()) {
                val l = client.exec("ls -1t ${shQuote(target)}/*.tar.gz ${shQuote(target)}/*.img.gz 2>/dev/null | head -30 | while read f; do " +
                    "echo \"\$f|\$(du -h \"\$f\" | cut -f1)|\$(date -r \"\$f\" '+%d.%m.%Y %H:%M')\"; done", 20_000)
                files = l.out.lines().filter { it.contains('|') }.map { val p = it.split('|'); BackupFile(p[0], p.getOrElse(1) { "" }, p.getOrElse(2) { "" }) }
            } else files = emptyList()
        } catch (e: Exception) {
            toast(friendlyError(e))
        }
        loading = false
    }

    // Läuft gerade ein Image-Backup? Dann regelmäßig nachsehen
    LaunchedEffect(imageState) {
        if (imageState.startsWith("active")) { delay(10_000); refresh++ }
    }

    val targetOk = ShellSafe.isPath(target)
    fun install(): String = "cat > /etc/picommand-backup.conf <<'EOF'\nPATHS=\"${paths()}\"\nTARGET=\"${target.takeIf { targetOk }.orEmpty()}\"\nKEEP=\"${keep.toIntOrNull() ?: 7}\"\nEOF\n" +
        b64Pipe(BACKUP_SCRIPT) + " > /usr/local/bin/picommand-backup && chmod 755 /usr/local/bin/picommand-backup"

    fun run(title: String, cmd: String, reload: Boolean = true) {
        output = title to null
        running = true
        scope.launch {
            val text = try {
                val r = client.exec(client.sudo(cmd), 60 * 60_000)
                r.text.ifBlank { tr("Erledigt.") }
            } catch (e: Exception) { tr("Fehler: ") + friendlyError(e) }
            output = title to text
            running = false
            if (reload) refresh++
        }
    }

    // Sicherung aufs Handy: auf dem Pi packen, herunterladen, aufräumen
    val phoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gzip")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = tr("Sichere auf dem Pi …")
        scope.launch {
            try {
                val tmp = "/" + home + "/.picommand-tmp"
                val r = client.exec(client.sudo(install() + " && f=\$(/usr/local/bin/picommand-backup ${shQuote(tmp)}) && chown ${shQuote(device.user)} \"\$f\" && echo \"@@FILE=\$f\""), 60 * 60_000)
                val f = Regex("@@FILE=(\\S+)").find(r.out)?.groupValues?.get(1) ?: throw IllegalStateException(r.text)
                busy = tr("Lade aufs Handy …")
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)!!.use { os -> client.sftp { it.get(f, os) } } }
                toast(tr("Backup gespeichert"))
            } catch (e: Exception) {
                toast(tr("Fehler: ") + friendlyError(e))
            }
            // Der Ordner gehört root – ohne sudo bliebe die Kopie auf dem Pi liegen
            runCatching { client.exec(client.sudo("rm -rf ${shQuote("/$home/.picommand-tmp")}"), 30_000) }
            busy = null
        }
    }

    // Wiederherstellen von einer Datei auf dem Handy
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = tr("Übertrage Backup …")
        scope.launch {
            try {
                val tmp = "/" + home + "/.picommand-tmp/restore.tar.gz"
                val dir = shQuote(tmp.substringBeforeLast('/'))
                client.exec(client.sudo("rm -rf $dir"), 30_000)
                client.exec("mkdir -p $dir && chmod 700 $dir", 10_000)
                withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { ins -> client.sftp { it.put(ins, tmp) } } }
                restore = tmp
            } catch (e: Exception) {
                toast(tr("Fehler: ") + friendlyError(e))
            }
            busy = null
        }
    }

    PiScaffold(
        title = tr("Backup"),
        subtitle = device.displayName,
        onBack = onBack,
        actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) } }
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            busy?.let { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(it, color = Muted) }

            BSection(tr("Was wird gesichert?")) {
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(pHome, { pHome = it }); Text(tr("Benutzerordner") + " (/$home)") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(pEtc, { pEtc = it }); Text(tr("Systemeinstellungen (/etc)")) }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(pDocker, { pDocker = it }); Text(tr("Docker-Daten (/opt und Docker-Volumes)")) }
                OutlinedTextField(extra, { extra = it }, Modifier.fillMaxWidth(), label = { Text(tr("Weitere Ordner (einer pro Zeile)")) },
                    isError = badExtra.isNotEmpty(), minLines = 2,
                    supportingText = { Text(if (badExtra.isEmpty()) tr("z. B. /var/www – Pfade ohne Leerzeichen") else tr("Wird nicht gesichert (Leer- oder Sonderzeichen): ") + badExtra.joinToString(", ")) })
            }

            BSection(tr("Aufs Handy")) {
                Text(tr("Packt die Ordner auf dem Pi und lädt das Archiv aufs Handy."), style = MaterialTheme.typography.bodySmall, color = Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = busy == null && paths().isNotBlank(), onClick = {
                        phoneLauncher.launch("${device.displayName}-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date()) + ".tar.gz")
                    }) { Text(tr("Jetzt sichern")) }
                    OutlinedButton(enabled = busy == null, onClick = { restoreLauncher.launch(arrayOf("*/*")) }) { Text(tr("Vom Handy zurückspielen")) }
                }
            }

            BSection(tr("Automatisch auf ein Laufwerk oder NAS")) {
                Text(tr("Der Pi sichert selbst nach Zeitplan – auch wenn das Handy aus ist. Ziel am besten ein USB-Laufwerk oder eine eingebundene NAS-Freigabe, nicht die SD-Karte selbst."),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                OutlinedTextField(target, { target = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Zielordner auf dem Pi")) },
                    isError = target.isNotBlank() && !targetOk,
                    supportingText = if (target.isNotBlank() && !targetOk) { { Text(tr("Bitte mit / beginnen und ohne Anführungszeichen, \$, ` oder \\.")) } } else null)
                if (mounts.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    mounts.forEach { m -> FilterChip(selected = target.startsWith(m), onClick = { target = "$m/picommand-backup" }, label = { Text(m) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = interval == "off", onClick = { interval = "off" }, label = { Text(tr("Aus")) })
                    FilterChip(selected = interval == "daily", onClick = { interval = "daily" }, label = { Text(tr("Täglich 3 Uhr")) })
                    FilterChip(selected = interval == "weekly", onClick = { interval = "weekly" }, label = { Text(tr("Sonntags 3 Uhr")) })
                }
                OutlinedTextField(keep, { keep = it.filter(Char::isDigit).take(3) }, singleLine = true, label = { Text(tr("Anzahl Sicherungen behalten")) })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !running && targetOk && paths().isNotBlank(), onClick = {
                        val cron = when (interval) {
                            "daily" -> "printf 'SHELL=/bin/sh\\n0 3 * * * root /usr/local/bin/picommand-backup >/var/log/picommand-backup.log 2>&1\\n' > /etc/cron.d/picommand-backup"
                            "weekly" -> "printf 'SHELL=/bin/sh\\n0 3 * * 0 root /usr/local/bin/picommand-backup >/var/log/picommand-backup.log 2>&1\\n' > /etc/cron.d/picommand-backup"
                            else -> "rm -f /etc/cron.d/picommand-backup"
                        }
                        run(tr("Einstellungen speichern"), install() + " && $cron && echo '" + tr("Gespeichert.") + "'")
                    }) { Text(tr("Speichern")) }
                    OutlinedButton(enabled = !running && targetOk && paths().isNotBlank(), onClick = {
                        run(tr("Backup jetzt"), install() + " && /usr/local/bin/picommand-backup && ls -lh ${shQuote(target)} | tail -5")
                    }) { Text(tr("Jetzt sichern")) }
                }
            }

            if (target.isNotBlank()) BSection(tr("Vorhandene Sicherungen")) {
                if (files.isEmpty()) Text(tr("Noch keine Sicherungen in $target"), color = Muted)
                files.forEach { f ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(f.path.substringAfterLast('/'), fontWeight = FontWeight.SemiBold)
                        Text("${f.date} · ${f.size}", style = MaterialTheme.typography.bodySmall, color = Muted)
                        Row {
                            if (f.path.endsWith(".tar.gz")) TextButton(enabled = !running, onClick = { restore = f.path }) { Text(tr("Wiederherstellen")) }
                            TextButton(enabled = !running, onClick = { run(tr("Löschen"), "rm -f ${shQuote(f.path)} && echo OK") }) { Text(tr("Löschen"), color = Danger) }
                        }
                    }
                }
            }

            BSection(tr("Ganze SD-Karte als Image")) {
                Text(tr("Sichert die komplette Karte (System und alles) als .img.gz in den Zielordner. Damit lässt sich eine neue Karte 1:1 bespielen – mit PiCommand („Neuen Pi einrichten“) oder dem Raspberry Pi Imager. Dauert je nach Größe 10–60 Minuten, der Pi läuft dabei weiter."),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                when {
                    imageState.startsWith("active") -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(tr("Image wird erstellt … ") + imageState.substringAfter('\n', "").trim(), color = Amber)
                    }
                    imageState.contains("DONE") -> Text(tr("Letztes Image fertig: ") + imageState.substringAfter("DONE").trim(), color = PiGreen)
                    imageState.contains("FAIL") -> Text(tr("Letztes Image fehlgeschlagen: ") + imageState.substringAfter("FAIL").trim(), color = Danger)
                }
                OutlinedButton(enabled = !running && targetOk && !imageState.startsWith("active"), onClick = { askImage = true }) {
                    Text(tr("Image erstellen"))
                }
            }
        }
    }

    restore?.let { file ->
        ConfirmDialog(
            tr("Backup zurückspielen?"),
            tr("Die Dateien aus dem Backup werden an ihre ursprünglichen Orte zurückgeschrieben und überschreiben den aktuellen Stand. Neuere Dateien, die nicht im Backup sind, bleiben erhalten. Danach ist ein Neustart empfehlenswert."),
            tr("Zurückspielen"), danger = true,
            onConfirm = {
                restore = null
                val cleanup = if (file.contains("/.picommand-tmp/")) " ; rm -f ${shQuote(file)}" else ""
                run(tr("Wiederherstellen"), "cd / && tar -xzpf ${shQuote(file)} && echo '" + tr("Zurückgespielt. Bitte den Pi neu starten.") + "'$cleanup")
            },
            onDismiss = { restore = null }
        )
    }
    if (askImage) {
        ConfirmDialog(
            tr("SD-Karte als Image sichern?"),
            tr("Der Zielordner muss auf einem anderen Laufwerk liegen und genug Platz haben (bis zur Kartengröße, durch Komprimierung meist deutlich weniger). Während der Sicherung möglichst keine großen Änderungen am Pi machen."),
            tr("Starten"),
            onConfirm = {
                askImage = false
                val t = shQuote(target)
                run(tr("Image erstellen"),
                    "D=/dev/\$(lsblk -no pkname \"\$(findmnt -no SOURCE /)\"); " +
                        "TD=\$(lsblk -no pkname \"\$(df --output=source $t 2>/dev/null | tail -1)\" 2>/dev/null); " +
                        "if [ \"/dev/\$TD\" = \"\$D\" ]; then echo '" + tr("Der Zielordner liegt auf der SD-Karte selbst – bitte ein anderes Laufwerk wählen.") + "'; exit 1; fi; " +
                        "mkdir -p $t && F=$t/\$(hostname)-image-\$(date +%Y-%m-%d).img.gz && " +
                        "systemd-run --unit=picommand-image --collect sh -c \"echo RUN > /run/picommand-image.state; umask 077; sync; " +
                        "if dd if=\$D bs=4M status=none | gzip -1 > '\$F'; then echo DONE '\$F' > /run/picommand-image.state; else echo FAIL '\$F' > /run/picommand-image.state; fi\" && " +
                        "echo '" + tr("Gestartet. Der Fortschritt erscheint hier im Backup-Bereich.") + "'")
            },
            onDismiss = { askImage = false }
        )
    }
    output?.let { (t, text) -> OutputDialog(t, text, running, onDismiss = { if (!running) output = null }) }
}

@Composable
private fun BSection(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}
