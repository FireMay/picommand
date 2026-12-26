package de.firemay.picommand.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.firemay.picommand.i18n.tr

/** Macht im Demomodus klar, dass hier nichts echt ist */
@Composable
fun DemoNote(text: String, onEnd: (() -> Unit)? = null) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF1C2B3A))) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = if (onEnd == null) 12.dp else 2.dp)) {
            Text("Demo", fontWeight = FontWeight.SemiBold, color = Color(0xFF7CC4FF))
            Text(text, style = MaterialTheme.typography.bodySmall)
            if (onEnd != null) TextButton(onClick = onEnd) { Text(tr("Demo beenden")) }
        }
    }
}
