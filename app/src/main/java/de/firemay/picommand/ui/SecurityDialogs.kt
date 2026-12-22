package de.firemay.picommand.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.HostKeyPrompt

/** Sicherheitsabfragen, die über jedem Bildschirm erscheinen können */
@Composable
fun SecurityDialogs() {
    val context = LocalContext.current
    val req by HostKeyPrompt.request.collectAsState()
    val secure by DeviceStore.secure.collectAsState()
    var hideStorage by remember { mutableStateOf(false) }

    req?.let { r ->
        val file = when {
            r.type.contains("ed25519") -> "ssh_host_ed25519_key.pub"
            r.type.contains("ecdsa") -> "ssh_host_ecdsa_key.pub"
            else -> "ssh_host_rsa_key.pub"
        }
        AlertDialog(
            onDismissRequest = {},
            title = { Text(tr("Ist das dein Pi?")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("PiCommand verbindet sich zum ersten Mal mit „${r.name}“ (${r.host}). Der Pi weist sich mit diesem Fingerabdruck aus:"))
                    SelectionContainer { Text(r.fingerprint, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                    Text(r.type, style = MaterialTheme.typography.labelSmall, color = Muted)
                    Text(tr("In deinem Heimnetz kannst du das normalerweise bestätigen. Wer sichergehen will, vergleicht den Fingerabdruck direkt am Pi:"),
                        style = MaterialTheme.typography.bodySmall)
                    SelectionContainer { Text("ssh-keygen -lf /etc/ssh/$file", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                    Text(tr("Das Passwort wird erst nach deiner Bestätigung gesendet. Ändert sich der Schlüssel später, warnt PiCommand und verbindet sich nicht."),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            },
            confirmButton = { TextButton(onClick = { HostKeyPrompt.answer(true) }) { Text(tr("Ja, verbinden")) } },
            dismissButton = { TextButton(onClick = { HostKeyPrompt.answer(false) }) { Text(tr("Abbrechen")) } }
        )
    }

    if (!secure && !hideStorage && req == null) {
        AlertDialog(
            onDismissRequest = { hideStorage = true },
            title = { Text(tr("Verschlüsselter Speicher nicht verfügbar")) },
            text = {
                Text(tr("Dieses Handy kann den verschlüsselten Speicher gerade nicht öffnen. PiCommand speichert Passwörter und Schlüssel deshalb nicht: Du musst sie nach jedem Start neu eingeben.\n\nStarte zuerst das Handy neu. Hilft das nicht, kannst du den Speicher neu anlegen. Die dort gespeicherten Geräte sind danach weg."))
            },
            confirmButton = { TextButton(onClick = { DeviceStore.recreateSecureStorage(context) }) { Text(tr("Speicher neu anlegen"), color = Danger) } },
            dismissButton = { TextButton(onClick = { hideStorage = true }) { Text(tr("Später")) } }
        )
    }
}
