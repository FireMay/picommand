package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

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
import androidx.compose.material.icons.filled.PrivacyTip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.SystemUpdate
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.update.UpdateDialog
import de.firemay.picommand.update.UpdateInfo
import de.firemay.picommand.update.Updater
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.firemay.picommand.BuildConfig
import de.firemay.picommand.R
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold

/** Spendenlink (Ko-fi). Leer = alle Spendenhinweise sind ausgeblendet, z. B. in der Play-Store-Fassung. */
val DONATE_URL: String = if (BuildConfig.PLAY) "" else "https://ko-fi.com/firemay95701"
const val SOURCE_URL = "https://github.com/FireMay/picommand"
const val PRIVACY_URL = "https://github.com/FireMay/picommand/blob/main/PRIVACY.md"

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version = remember { tr("${Updater.currentVersionName(context)} (Build ${Updater.currentBuild(context)})") }
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var checkResult by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    PiScaffold(title = tr("Über PiCommand"), onBack = onBack) { pad ->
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
            Text(tr("Version $version"), color = Muted)
            Text(
                tr("Raspberry Pis per SSH steuern – Monitor, Terminal, Dateien, GPIO, Kamera, Sensoren und mehr. ") +
                        tr("Ohne Werbung, ohne Abo, ohne Tracking."),
                textAlign = TextAlign.Center
            )

            if (DONATE_URL.isNotBlank()) {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            tr("PiCommand ist kostenlos und bleibt es. Wenn dir die App gefällt, freue ich mich über einen Kaffee."),
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { open(DONATE_URL) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF29ABE0)),
                            modifier = Modifier.padding(top = 12.dp)
                        ) {
                            Icon(Icons.Filled.Favorite, null)
                            Text(tr("Einen Kaffee spendieren"), Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }

            if (!BuildConfig.PLAY) OutlinedButton(
                enabled = !checking,
                onClick = {
                    checking = true
                    checkResult = null
                    scope.launch {
                        try {
                            val info = Updater.checkForUpdate(context)
                            AppSettings.lastUpdateCheck = System.currentTimeMillis()
                            if (info != null) { update = info } else { checkResult = tr("Du hast die neueste Version.") }
                        } catch (e: Exception) {
                            checkResult = e.message
                        } finally {
                            checking = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.SystemUpdate, null)
                Text(if (checking) tr("Suche …") else tr("Nach Updates suchen"), Modifier.padding(start = 8.dp))
            }
            checkResult?.let { Text(it, color = Muted, textAlign = TextAlign.Center) }

            OutlinedButton(onClick = { open(SOURCE_URL) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Code, null)
                Text(tr("Quellcode auf GitHub"), Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = { open(PRIVACY_URL) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.PrivacyTip, null)
                Text(tr("Datenschutz"), Modifier.padding(start = 8.dp))
            }

            Text(
                tr("Lizenz: GNU GPL v3. Du darfst die App frei nutzen, verändern und weitergeben, ") +
                        tr("solange abgeleitete Versionen ebenfalls unter der GPL veröffentlicht werden."),
                color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
            )
            Text(
                tr("Raspberry Pi ist eine Marke von Raspberry Pi Ltd. PiCommand ist ein unabhängiges Projekt ") +
                        tr("und steht in keiner Verbindung zu Raspberry Pi Ltd."),
                color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
            )
            Text(
                tr("Verwendet: JSch (mwiede), Bouncy Castle, Jetpack Compose."),
                color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
            )
        }
    }
    update?.let { info -> UpdateDialog(info = info, onDismiss = { update = null }) }
}
