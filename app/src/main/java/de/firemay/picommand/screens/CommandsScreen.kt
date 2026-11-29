package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.CustomCommand
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch

private val examples = listOf(
    CustomCommand(name = tr("System aktualisieren"), command = "apt update && apt -y full-upgrade", sudo = true, confirm = true),
    CustomCommand(name = tr("Python-Skript starten"), command = "python3 /home/pi/skript.py"),
    CustomCommand(name = tr("Freier Speicher"), command = "df -h /", widget = true),
    CustomCommand(name = tr("Dienst neu starten"), command = "systemctl restart DIENSTNAME", sudo = true, confirm = true),
)

@Composable
fun CommandsScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<CustomCommand?>(null) }
    var confirmRun by remember { mutableStateOf<CustomCommand?>(null) }
    var toDelete by remember { mutableStateOf<CustomCommand?>(null) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }

    fun execute(c: CustomCommand) {
        output = c.name to null
        running = true
        scope.launch {
            val text = try {
                val r = client.exec(if (c.sudo) client.sudo(c.command) else c.command, 15 * 60_000)
                (if (r.ok) "" else tr("[Exit-Code ${r.code}]\n")) + r.text
            } catch (e: Exception) {
                tr("Fehler: ") + friendlyError(e)
            }
            output = c.name to text
            running = false
        }
    }

    fun saveCommand(c: CustomCommand) {
        DeviceStore.update(device.id) { d ->
            val list = d.commands.toMutableList()
            val i = list.indexOfFirst { it.id == c.id }
            if (i >= 0) list[i] = c else list.add(c)
            d.copy(commands = list)
        }
    }

    PiScaffold(
        title = tr("Befehle"),
        subtitle = device.displayName,
        onBack = onBack,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = CustomCommand() },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(tr("Neuer Befehl")) }
            )
        }
    ) { pad ->
        if (device.commands.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(pad).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Filled.TouchApp, null, tint = MaterialTheme.colorScheme.primary)
                Text(tr("Ein-Klick-Befehle"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
                Text(
                    tr("Lege Befehle oder Skripte an, die du mit einem Tipp startest. Mit \"Widget\" erscheint die Ausgabe im Monitor."),
                    color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
                )
                TextButton(onClick = { examples.forEach { saveCommand(it.copy(id = java.util.UUID.randomUUID().toString())) } }) {
                    Text(tr("Beispiele hinzufügen"))
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(device.commands, key = { it.id }) { c ->
                    var menu by remember { mutableStateOf(false) }
                    Card(
                        Modifier.fillMaxWidth().clickable { if (c.confirm) { confirmRun = c } else { execute(c) } },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.PlayArrow, null, tint = PiGreen)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(c.name, fontWeight = FontWeight.SemiBold)
                                Text(c.command, fontFamily = FontFamily.Monospace, color = Muted,
                                    style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val tags = listOfNotNull(
                                    if (c.sudo) "sudo" else null,
                                    if (c.confirm) tr("mit Rückfrage") else null,
                                    if (c.widget) "Widget" else null
                                )
                                if (tags.isNotEmpty()) {
                                    Text(tags.joinToString(" · "), style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
                                }
                            }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, tr("Menü")) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text(tr("Bearbeiten")) }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                        onClick = { menu = false; editing = c })
                                    DropdownMenuItem(text = { Text(tr("Löschen"), color = Danger) },
                                        leadingIcon = { Icon(Icons.Filled.Delete, null, tint = Danger) },
                                        onClick = { menu = false; toDelete = c })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { c ->
        CommandEditDialog(c, onDismiss = { editing = null }, onSave = { saveCommand(it); editing = null })
    }
    confirmRun?.let { c ->
        ConfirmDialog(tr("Ausführen?"), tr("\"${c.name}\" jetzt ausführen?\n\n${c.command}"), tr("Ausführen"),
            onConfirm = { execute(c) }, onDismiss = { confirmRun = null })
    }
    toDelete?.let { c ->
        ConfirmDialog(tr("Löschen?"), tr("Befehl \"${c.name}\" löschen?"), tr("Löschen"), danger = true,
            onConfirm = { DeviceStore.update(device.id) { d -> d.copy(commands = d.commands.filterNot { it.id == c.id }) } },
            onDismiss = { toDelete = null })
    }
    output?.let { (title, text) ->
        OutputDialog(title, text, running, onDismiss = { if (!running) output = null })
    }
}

@Composable
private fun CommandEditDialog(initial: CustomCommand, onDismiss: () -> Unit, onSave: (CustomCommand) -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var command by remember { mutableStateOf(initial.command) }
    var sudo by remember { mutableStateOf(initial.sudo) }
    var confirm by remember { mutableStateOf(initial.confirm) }
    var widget by remember { mutableStateOf(initial.widget) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.name.isEmpty()) tr("Neuer Befehl") else tr("Befehl bearbeiten")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    command, { command = it }, label = { Text(tr("Befehl / Skript")) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(autoCorrect = false, capitalization = KeyboardCapitalization.None),
                    modifier = Modifier.fillMaxWidth().height(130.dp)
                )
                CheckRow("Mit sudo (Root-Rechte)", sudo) { sudo = it }
                CheckRow(tr("Vor dem Ausführen nachfragen"), confirm) { confirm = it }
                CheckRow(tr("Als Widget im Monitor anzeigen"), widget) { widget = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && command.isNotBlank(),
                onClick = { onSave(initial.copy(name = name.trim(), command = command.trim(), sudo = sudo, confirm = confirm, widget = widget)) }
            ) { Text(tr("Speichern")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) } }
    )
}

@Composable
fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}
