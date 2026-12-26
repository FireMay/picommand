package de.firemay.picommand.update

import de.firemay.picommand.i18n.tr

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.screens.DONATE_URL
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.formatBytes

/**
 * Zeigt ein verfügbares Update an. "Jetzt aktualisieren" lädt die APK über den Browser;
 * nach dem Download einfach die Benachrichtigung bzw. Datei antippen und installieren.
 */
@Composable
fun UpdateDialog(info: UpdateInfo, onDismiss: () -> Unit, onSkip: (() -> Unit)? = null) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Update verfügbar")) },
        text = {
            Column {
                Text(if (info.title.contains("(Build")) info.title else tr("${info.title} (Build ${info.build})"))
                Text(
                    tr("Installiert: ${Updater.currentVersionName(context)} (Build ${Updater.currentBuild(context)})") +
                            (if (info.size > 0) tr(" · Download ${formatBytes(info.size)}") else ""),
                    color = Muted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
                if (info.notes.isNotBlank()) {
                    Text(tr("Was ist neu:"), style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.padding(top = 12.dp))
                    Text(
                        info.notes,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())
                    )
                }
                if (DONATE_URL.isNotBlank() && AppSettings.donateLine) Text(
                    tr("Gefällt dir das Update? Spendier mir einen Kaffee ☕"),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 12.dp).clickable {
                        AppSettings.donateOpened()
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DONATE_URL))) }
                    }
                )
                Text(
                    tr("Der Download startet im Browser. Danach die heruntergeladene Datei antippen und ") +
                            tr("„Aktualisieren“ wählen – deine Geräte und Einstellungen bleiben erhalten."),
                    color = Muted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { Updater.openDownload(context, info); onDismiss() }) { Text(tr("Jetzt aktualisieren")) }
        },
        dismissButton = {
            Column {
                TextButton(onClick = onDismiss) { Text(tr("Später")) }
                if (onSkip != null) TextButton(onClick = onSkip) { Text(tr("Diese Version überspringen")) }
            }
        }
    )
}
