package de.firemay.picommand

import de.firemay.picommand.i18n.tr

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.SftpException
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.monitor.Monitor
import de.firemay.picommand.ssh.SshClient
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.PiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Empfängt Dateien über „Teilen“ und lädt sie per SFTP auf einen Pi hoch. */
class ShareActivity : FragmentActivity() {
    private val unlocked = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Monitor.initAll(this)
        val uris = sharedUris(intent)
        if (uris.isEmpty()) {
            Toast.makeText(this, tr("Keine Datei zum Hochladen erhalten"), Toast.LENGTH_SHORT).show()
            finish(); return
        }
        unlocked.value = !AppSettings.appLock
        if (!unlocked.value) promptUnlock()
        setContent {
            PiTheme {
                if (unlocked.value) ShareContent(uris) else {
                    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        Text(tr("PiCommand ist gesperrt"))
                        Button(onClick = { promptUnlock() }, modifier = Modifier.padding(top = 16.dp)) { Text(tr("Entsperren")) }
                    }
                }
            }
        }
    }

    private fun promptUnlock() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked.value = true
                }
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(tr("PiCommand entsperren"))
            .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
            .build()
        runCatching { prompt.authenticate(info) }
    }

    @Suppress("DEPRECATION")
    private fun sharedUris(intent: Intent?): List<Uri> {
        intent ?: return emptyList()
        return when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_STREAM)
            )
            Intent.ACTION_SEND_MULTIPLE ->
                (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)) ?: emptyList()
            else -> emptyList()
        }
    }

    private fun displayName(uri: Uri): String =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "datei_${System.currentTimeMillis()}"

    @androidx.compose.runtime.Composable
    private fun ShareContent(uris: List<Uri>) {
        val devices = DeviceStore.devices.value
        val scope = rememberCoroutineScope()
        var selected by remember { mutableStateOf(devices.firstOrNull()?.id) }
        var folder by remember { mutableStateOf(AppSettings.shareFolder) }
        var progress by remember { mutableStateOf<String?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        val names = remember { uris.map { displayName(it) } }

        PiScaffold(title = tr("Auf Pi hochladen"), subtitle = tr("${uris.size} Datei(en)"), onBack = { finish() }) { pad ->
            Column(
                Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(names.take(5).joinToString("\n") + if (names.size > 5) tr("\n… und ${names.size - 5} weitere") else "",
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                if (devices.isEmpty()) {
                    Text(tr("Noch kein Gerät angelegt. Öffne zuerst PiCommand und füge einen Pi hinzu."), color = Danger)
                    return@Column
                }
                Text(tr("Ziel-Gerät"), style = MaterialTheme.typography.titleSmall)
                devices.forEach { d ->
                    Row(Modifier.fillMaxWidth().clickable { selected = d.id }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected == d.id, onClick = { selected = d.id })
                        Column {
                            Text(d.displayName)
                            Text("${d.user}@${d.host}", style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                    }
                }
                OutlinedTextField(
                    folder, { folder = it }, singleLine = true, label = { Text(tr("Zielordner auf dem Pi")) },
                    supportingText = { Text(tr("~ = Home-Ordner, z. B. ~/Downloads")) },
                    modifier = Modifier.fillMaxWidth()
                )
                progress?.let {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(it, color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = Danger) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = progress == null && selected != null,
                        onClick = {
                            val device = devices.firstOrNull { it.id == selected } ?: return@Button
                            AppSettings.shareFolder = folder.trim().ifBlank { "~/Downloads" }
                            error = null
                            progress = tr("Verbinde …")
                            scope.launch {
                                val client = SshClient(device)
                                try {
                                    withContext(Dispatchers.IO) {
                                        client.sftp { sftp ->
                                            val dir = resolveDir(sftp, folder.trim().ifBlank { "~/Downloads" })
                                            mkdirs(sftp, dir)
                                            uris.forEachIndexed { i, uri ->
                                                progress = tr("Lade ${i + 1}/${uris.size}: ${names[i]}")
                                                contentResolver.openInputStream(uri)?.use { input ->
                                                    sftp.put(input, "$dir/${names[i].replace('/', '_')}")
                                                } ?: throw IllegalStateException(tr("${names[i]} ist nicht lesbar"))
                                            }
                                        }
                                    }
                                    Toast.makeText(this@ShareActivity,
                                        tr("${uris.size} Datei(en) auf ${device.displayName} hochgeladen"), Toast.LENGTH_LONG).show()
                                    finish()
                                } catch (e: Exception) {
                                    error = tr("Fehler: ") + friendlyError(e)
                                } finally {
                                    client.disconnect()
                                    progress = null
                                }
                            }
                        }
                    ) { Text(tr("Hochladen")) }
                    TextButton(onClick = { finish() }) { Text(tr("Abbrechen")) }
                }
            }
        }
    }

    private fun resolveDir(sftp: ChannelSftp, path: String): String {
        val home = sftp.home
        return when {
            path == "~" -> home
            path.startsWith("~/") -> home.trimEnd('/') + "/" + path.removePrefix("~/").trimEnd('/')
            path.startsWith("/") -> path.trimEnd('/').ifEmpty { "/" }
            else -> home.trimEnd('/') + "/" + path.trimEnd('/')
        }
    }

    private fun mkdirs(sftp: ChannelSftp, dir: String) {
        var cur = ""
        for (part in dir.split('/').filter { it.isNotEmpty() }) {
            cur += "/$part"
            try {
                sftp.stat(cur)
            } catch (e: SftpException) {
                sftp.mkdir(cur)
            }
        }
    }
}
