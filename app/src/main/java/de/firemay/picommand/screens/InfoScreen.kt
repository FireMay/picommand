package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.CenterLoading
import de.firemay.picommand.ui.ErrorCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold

/** Wertet vcgencmd get_throttled aus. */
fun describeThrottled(raw: String): String {
    val v = raw.trim().removePrefix("0x").toLongOrNull(16) ?: return raw
    if (v == 0L) return tr("OK – keine Unterspannung oder Drosselung")
    val now = mutableListOf<String>()
    val past = mutableListOf<String>()
    if (v and 0x1L != 0L) now += tr("Unterspannung")
    if (v and 0x2L != 0L) now += tr("Takt begrenzt")
    if (v and 0x4L != 0L) now += "gedrosselt"
    if (v and 0x8L != 0L) now += tr("Temperaturgrenze")
    if (v and 0x10000L != 0L) past += tr("Unterspannung")
    if (v and 0x20000L != 0L) past += tr("Takt begrenzt")
    if (v and 0x40000L != 0L) past += "gedrosselt"
    if (v and 0x80000L != 0L) past += tr("Temperaturgrenze")
    return buildString {
        append(raw.trim())
        if (now.isNotEmpty()) append(tr("\nAktuell: ") + now.joinToString(", "))
        if (past.isNotEmpty()) append(tr("\nSeit Start aufgetreten: ") + past.joinToString(", "))
    }
}

@Composable
fun InfoScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    var info by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(refresh) {
        try {
            val r = client.script("info.sh", timeoutMs = 20_000)
            info = r.out.lines().mapNotNull { l ->
                val i = l.indexOf('|')
                if (i <= 0) return@mapNotNull null
                val key = l.substring(0, i)
                var value = l.substring(i + 1).trim()
                if (value.isEmpty()) return@mapNotNull null
                if (key == "Throttling") value = describeThrottled(value)
                if (key == "CPU-Takt") value = value.toLongOrNull()?.let { "${it / 1_000_000} MHz" } ?: value
                if (key == "Speicher /") Regex("""^(\S+) von (\S+) belegt \((\S+)\)$""").find(value)?.destructured?.let { (a, b, c) ->
                    value = tr("$a von $b belegt ($c)")
                }
                tr(key) to value
            }
            error = null
        } catch (e: Exception) {
            error = friendlyError(e)
        }
    }

    PiScaffold(
        title = tr("Geräte-Info"),
        subtitle = device.displayName,
        onBack = onBack,
        actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Aktualisieren")) } }
    ) { pad ->
        val list = info
        if (list == null && error == null) {
            CenterLoading()
            return@PiScaffold
        }
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            error?.let { ErrorCard(it, Modifier.padding(bottom = 12.dp)) }
            if (list != null) {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    SelectionContainer {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            list.forEachIndexed { idx, (k, v) ->
                                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                    Text(k, style = MaterialTheme.typography.labelMedium, color = Muted)
                                    Text(v, style = MaterialTheme.typography.bodyLarge)
                                }
                                if (idx < list.size - 1) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
