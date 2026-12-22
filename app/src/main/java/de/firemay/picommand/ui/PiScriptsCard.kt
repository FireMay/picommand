package de.firemay.picommand.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.PiScripts

/** Hinweis im Gerätemenü: Auf dem Pi liegt noch ein Stand von einer älteren App-Version */
@Composable
fun PiScriptsCard(list: List<PiScripts.Outdated>, busy: Boolean, error: String?, onUpdate: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Amber.copy(alpha = 0.16f))) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("Sicherheitsupdate für diesen Pi"), fontWeight = FontWeight.SemiBold, color = Amber)
            Text(tr("Auf dem Pi liegen noch Dateien einer älteren PiCommand-Version:"), style = MaterialTheme.typography.bodySmall)
            list.forEach { Text("• " + PiScripts.title(it.kind), style = MaterialTheme.typography.bodySmall) }
            Text(tr("Deine Einstellungen, Zeitpläne und Daten bleiben erhalten."), style = MaterialTheme.typography.bodySmall, color = Muted)
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Danger) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(enabled = !busy, onClick = onUpdate) { Text(tr("Jetzt aktualisieren")) }
        }
    }
}
