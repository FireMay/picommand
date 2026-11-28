package de.firemay.picommand.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.firemay.picommand.R
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold

/** Spendenlink (Ko-fi). Leer = Spenden-Button wird ausgeblendet. */
const val DONATE_URL = "https://ko-fi.com/firemay95701"
const val SOURCE_URL = "https://github.com/FireMay/picommand"

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    PiScaffold(title = "Über PiCommand", onBack = onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painterResource(R.drawable.logo), contentDescription = null,
                modifier = Modifier.size(120.dp).clip(RoundedCornerShape(28.dp))
            )
            Text("PiCommand", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Version $version", color = Muted)
            Text(
                "Raspberry Pis per SSH steuern – Monitor, Terminal, Dateien, GPIO, Kamera, Sensoren und mehr. " +
                        "Ohne Werbung, ohne Abo, ohne Tracking.",
                textAlign = TextAlign.Center
            )

            if (DONATE_URL.isNotBlank()) {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "PiCommand ist kostenlos und bleibt es. Wenn dir die App gefällt, freue ich mich über einen Kaffee.",
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { open(DONATE_URL) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF29ABE0)),
                            modifier = Modifier.padding(top = 12.dp)
                        ) {
                            Icon(Icons.Filled.Favorite, null)
                            Text("Einen Kaffee spendieren", Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }

            OutlinedButton(onClick = { open(SOURCE_URL) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Code, null)
                Text("Quellcode auf GitHub", Modifier.padding(start = 8.dp))
            }

            Text(
                "Lizenz: GNU GPL v3. Du darfst die App frei nutzen, verändern und weitergeben, " +
                        "solange abgeleitete Versionen ebenfalls unter der GPL veröffentlicht werden.",
                color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
            )
            Text(
                "Raspberry Pi ist eine Marke von Raspberry Pi Ltd. PiCommand ist ein unabhängiges Projekt " +
                        "und steht in keiner Verbindung zu Raspberry Pi Ltd.",
                color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
            )
            Text(
                "Verwendet: JSch (mwiede), Bouncy Castle, Jetpack Compose.",
                color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
            )
        }
    }
}
