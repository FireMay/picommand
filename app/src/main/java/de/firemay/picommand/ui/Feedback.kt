package de.firemay.picommand.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.i18n.I18n
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.update.Updater
import kotlinx.coroutines.launch

private const val ISSUES_URL = "https://github.com/FireMay/picommand/issues/new"

/**
 * Fehler melden / Idee vorschlagen: bereitet ein GitHub-Issue mit App-, Handy- und (optional) Pi-Infos vor.
 * Ohne GitHub-Konto lässt sich der Text kopieren und z. B. in Facebook einfügen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeedbackDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val devices by DeviceStore.devices.collectAsState()
    var bug by remember { mutableStateOf(true) }
    var title by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var deviceId by remember { mutableStateOf<String?>(devices.firstOrNull()?.id) }
    var busy by remember { mutableStateOf(false) }

    suspend fun body(): String {
        val sb = StringBuilder()
        sb.appendLine(text.trim().ifBlank { if (bug) tr("(Was ist passiert? Was hättest du erwartet?)") else tr("(Beschreibe deine Idee)") })
        sb.appendLine()
        sb.appendLine("---")
        sb.appendLine("PiCommand ${Updater.currentVersionName(context)} (Build ${Updater.currentBuild(context)})")
        sb.appendLine("Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL} · App-Sprache ${I18n.current}")
        if (bug) {
            val d = devices.firstOrNull { it.id == deviceId }
            if (d != null) {
                val info = runCatching {
                    SshManager.get(d).exec(
                        "export LC_ALL=C; echo \"Pi: $(tr -d '\\0' < /proc/device-tree/model 2>/dev/null || uname -n)\"; " +
                            ". /etc/os-release 2>/dev/null; echo \"System: \$PRETTY_NAME ($(uname -m), Kernel $(uname -r))\"; " +
                            "echo \"RAM: $(awk '/MemTotal/{printf \"%.1f GB\", \$2/1048576}' /proc/meminfo)\"; " +
                            "echo \"Systemsprache: \${LANG:-?} / $(locale 2>/dev/null | grep -m1 LC_MESSAGES | cut -d= -f2)\"", 15_000
                    ).out.trim()
                }.getOrElse { tr("(Pi-Infos nicht abrufbar)") }
                sb.appendLine(info)
            }
        }
        return sb.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Feedback")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = bug, onClick = { bug = true }, label = { Text(tr("Fehler melden")) })
                    FilterChip(selected = !bug, onClick = { bug = false }, label = { Text(tr("Idee vorschlagen")) })
                }
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Kurz in einem Satz")) })
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), minLines = 3, label = { Text(tr("Beschreibung")) })
                if (bug && devices.isNotEmpty()) {
                    Text(tr("Infos von diesem Pi anhängen (Modell, System, Sprache):"), style = MaterialTheme.typography.bodySmall, color = Muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = deviceId == null, onClick = { deviceId = null }, label = { Text(tr("keinen")) })
                        devices.forEach { d ->
                            FilterChip(selected = deviceId == d.id, onClick = { deviceId = d.id }, label = { Text(d.displayName) })
                        }
                    }
                }
                Text(tr("Öffnet GitHub mit vorausgefülltem Text (GitHub-Konto nötig). Ohne Konto: „Text kopieren“ und z. B. bei Facebook einfügen. Passwörter oder IP-Adressen werden nicht mitgeschickt."),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && title.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    val b = body()
                    val url = Uri.parse(ISSUES_URL).buildUpon()
                        .appendQueryParameter("title", title.trim())
                        .appendQueryParameter("body", b)
                        .appendQueryParameter("labels", if (bug) "bug" else "enhancement")
                        .build()
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    busy = false
                    onDismiss()
                }
            }) { Text(tr("Auf GitHub melden")) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    val b = title.trim() + "\n\n" + body()
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("PiCommand Feedback", b))
                    Toast.makeText(context, tr("Text kopiert"), Toast.LENGTH_SHORT).show()
                    busy = false
                }
            }) { Text(tr("Text kopieren")) }
        }
    )
}
