package de.firemay.picommand.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ErrorCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.formatBytes
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private data class Part(
    val name: String, val path: String, val size: Long, val fs: String, val label: String, val uuid: String,
    val mount: String, val disk: String, val diskModel: String, val tran: String, val inFstab: Boolean
) {
    /** Systemlaufwerk (Root, Boot) – nicht anfassen */
    val isSystem get() = mount == "/" || mount.startsWith("/boot") || mount == "[SWAP]"
    val suggestedDir get() = "/mnt/" + (label.ifBlank { name }).replace(Regex("[^A-Za-z0-9._-]"), "_")
}

/** USB-Laufwerke und Partitionen: einbinden, aushängen, dauerhaft beim Start einbinden (fstab). */
@Composable
fun DrivesScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    var parts by remember { mutableStateOf<List<Part>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        loading = true
        try {
            val r = client.exec(
                "export LC_ALL=C; lsblk -J -b -o NAME,PATH,SIZE,FSTYPE,LABEL,UUID,MOUNTPOINT,TRAN,TYPE,MODEL 2>&1; echo '@@FSTAB@@'; " +
                    "grep -v '^[[:space:]]*#' /etc/fstab 2>/dev/null", 20_000
            )
            val json = r.out.substringBefore("@@FSTAB@@")
            val fstab = r.out.substringAfter("@@FSTAB@@", "")
            val list = mutableListOf<Part>()
            fun walk(arr: JSONArray?, disk: String, model: String, tran: String) {
                if (arr == null) return
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val type = o.optString("type")
                    val name = o.optString("name")
                    val m = o.optString("model").takeIf { it != "null" }?.trim().orEmpty().ifBlank { model }
                    val t = o.optString("tran").takeIf { it != "null" }.orEmpty().ifBlank { tran }
                    val fs = o.optString("fstype").takeIf { it != "null" }.orEmpty()
                    if ((type == "part" || (type == "disk" && !o.has("children"))) && fs.isNotBlank()) {
                        val uuid = o.optString("uuid").takeIf { it != "null" }.orEmpty()
                        list += Part(
                            name, o.optString("path", "/dev/$name"), o.optLong("size"), fs,
                            o.optString("label").takeIf { it != "null" }.orEmpty(), uuid,
                            o.optString("mountpoint").takeIf { it != "null" }.orEmpty(),
                            if (type == "disk") name else disk, m, t,
                            uuid.isNotBlank() && fstab.contains("UUID=$uuid")
                        )
                    }
                    walk(o.optJSONArray("children"), if (type == "disk") name else disk, m, t)
                }
            }
            val root = runCatching { JSONObject(json.substring(json.indexOf('{'))) }.getOrNull()
                ?: throw IllegalStateException(r.text.ifBlank { tr("lsblk lieferte keine Daten") })
            walk(root.optJSONArray("blockdevices"), "", "", "")
            parts = list.filter { !it.name.startsWith("zram") && !it.name.startsWith("loop") }
                .sortedWith(compareBy({ it.isSystem }, { it.disk }, { it.name }))
            error = null
        } catch (e: Exception) {
            error = friendlyError(e)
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

    /** Mount-Optionen: FAT/exFAT/NTFS gehören sonst root – mit uid/gid darf der normale Benutzer schreiben */
    fun opts(p: Part) = when (p.fs) {
        "vfat", "exfat", "ntfs", "ntfs3" -> "defaults,nofail,x-systemd.device-timeout=10,uid=\$(id -u ${shQuote(device.user)}),gid=\$(id -g ${shQuote(device.user)}),umask=002"
        else -> "defaults,nofail,x-systemd.device-timeout=10"
    }
    fun fsType(p: Part) = if (p.fs == "ntfs") "ntfs3" else p.fs

    PiScaffold(
        title = tr("Laufwerke"),
        subtitle = device.displayName,
        onBack = onBack,
        actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) } }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { ErrorCard(it, Modifier.padding(12.dp)) }
            LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(tr("USB-Sticks und Festplatten hier einbinden. „Beim Start einbinden“ trägt das Laufwerk dauerhaft ein – fehlt es einmal, startet der Pi trotzdem normal."),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                items(parts, key = { it.path }) { p ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(p.label.ifBlank { p.name } + " · " + formatBytes(p.size), fontWeight = FontWeight.SemiBold)
                            Text(listOf(p.path, p.fs, p.diskModel, p.tran.uppercase()).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Muted)
                            Text(
                                if (p.mount.isNotBlank()) tr("Eingebunden unter ${p.mount}") else tr("Nicht eingebunden"),
                                color = if (p.mount.isNotBlank()) PiGreen else Muted, style = MaterialTheme.typography.bodySmall
                            )
                            if (p.isSystem) {
                                Text(tr("Systemlaufwerk – wird hier nicht verändert."), style = MaterialTheme.typography.bodySmall, color = Amber)
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (p.mount.isBlank()) {
                                        OutlinedButton(enabled = !running, onClick = {
                                            val d = shQuote(p.suggestedDir)
                                            act(tr("Einbinden"), "mkdir -p $d && mount -t ${shQuote(fsType(p))} -o ${opts(p).replace("nofail,x-systemd.device-timeout=10,", "")} ${shQuote(p.path)} $d && echo \"OK: ${p.suggestedDir}\"")
                                        }) { Text(tr("Einbinden")) }
                                    } else {
                                        OutlinedButton(enabled = !running, onClick = {
                                            act(tr("Aushängen"), "sync; umount ${shQuote(p.mount)} && echo OK || { echo; echo '" +
                                                tr("Wird noch benutzt – Programme schließen, die auf das Laufwerk zugreifen.") + "'; fuser -vm ${shQuote(p.mount)} 2>&1; exit 1; }")
                                        }) { Text(tr("Aushängen")) }
                                    }
                                }
                                if (de.firemay.picommand.ssh.ShellSafe.isUuid(p.uuid)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(tr("Beim Start einbinden"))
                                            Text(if (p.inFstab) tr("Eingetragen") else p.suggestedDir, style = MaterialTheme.typography.bodySmall, color = Muted)
                                        }
                                        Switch(checked = p.inFstab, enabled = !running, onCheckedChange = { on ->
                                            val uuid = p.uuid
                                            if (on) {
                                                val dir = p.mount.ifBlank { p.suggestedDir }
                                                act(tr("Dauerhaft einbinden"),
                                                    "cp /etc/fstab /etc/fstab.picommand-bak && mkdir -p ${shQuote(dir)} && " +
                                                        de.firemay.picommand.ssh.ShellSafe.fstabAppend(uuid, dir, fsType(p), opts(p)) + " && " +
                                                        "systemctl daemon-reload && (findmnt --verify --tab-file /etc/fstab >/dev/null 2>&1 || true) && " +
                                                        "(mountpoint -q ${shQuote(dir)} || mount ${shQuote(dir)}) && echo '" + tr("Eingetragen. Sicherung: /etc/fstab.picommand-bak") + "'")
                                            } else {
                                                act(tr("Nicht mehr automatisch einbinden"),
                                                    "cp /etc/fstab /etc/fstab.picommand-bak && sed -i '/^UUID=$uuid[[:space:]]/d' /etc/fstab && " +
                                                        "systemctl daemon-reload && echo '" + tr("Aus /etc/fstab entfernt. Das Laufwerk bleibt bis zum Aushängen eingebunden.") + "'")
                                            }
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
                if (!loading && parts.none { !it.isSystem }) {
                    item { Text(tr("Keine weiteren Laufwerke gefunden. USB-Stick oder Festplatte anstecken und aktualisieren."), color = Muted) }
                }
            }
        }
    }
    output?.let { (title, text) ->
        OutputDialog(title, text, running, onDismiss = { if (!running) output = null })
    }
}
