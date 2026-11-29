package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcraft.jsch.ChannelSftp
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.ErrorCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RemoteFile(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val isLink: Boolean,
    val size: Long,
    val mtime: Long,
    val perms: String,
    val uid: Int,
    val gid: Int
)

private fun join(dir: String, name: String) = if (dir.endsWith("/")) dir + name else "$dir/$name"
private fun parent(path: String): String {
    if (path == "/" || path.isEmpty()) return "/"
    val p = path.trimEnd('/').substringBeforeLast('/')
    return p.ifEmpty { "/" }
}

private val dateFmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY)

@Composable
fun FilesScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var path by remember { mutableStateOf<String?>(null) }
    var files by remember { mutableStateOf<List<RemoteFile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showHidden by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    var renameTarget by remember { mutableStateOf<RemoteFile?>(null) }
    var deleteTarget by remember { mutableStateOf<RemoteFile?>(null) }
    var infoTarget by remember { mutableStateOf<RemoteFile?>(null) }
    var newDialog by remember { mutableStateOf<String?>(null) } // "dir" oder "file"
    var pendingDownload by remember { mutableStateOf<RemoteFile?>(null) }
    var editing by remember { mutableStateOf<RemoteFile?>(null) }
    var editText by remember { mutableStateOf("") }
    var editDirty by remember { mutableStateOf(false) }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    fun run(label: String, block: suspend () -> Unit) {
        scope.launch {
            busy = label
            try {
                block()
            } catch (e: Exception) {
                toast(tr("Fehler: ") + friendlyError(e))
            } finally {
                busy = null
            }
        }
    }

    LaunchedEffect(path, reload) {
        loading = true
        try {
            val (resolved, list) = client.sftp { sftp ->
                val p = path ?: sftp.home
                val entries = sftp.ls(p).filterIsInstance<ChannelSftp.LsEntry>()
                p to entries.filter { it.filename != "." && it.filename != ".." }.map { e ->
                    val a = e.attrs
                    RemoteFile(
                        name = e.filename,
                        path = join(p, e.filename),
                        isDir = a.isDir || (a.isLink && runCatching { sftp.stat(join(p, e.filename)).isDir }.getOrDefault(false)),
                        isLink = a.isLink,
                        size = a.size,
                        mtime = a.mTime.toLong() * 1000,
                        perms = a.permissionsString ?: "",
                        uid = a.uId,
                        gid = a.gId
                    )
                }
            }
            if (path == null) path = resolved
            files = list.sortedWith(compareBy<RemoteFile>({ !it.isDir }, { it.name.lowercase() }))
            error = null
        } catch (e: Exception) {
            error = friendlyError(e)
        } finally {
            loading = false
        }
    }

    val downloadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri: Uri? ->
        val f = pendingDownload
        pendingDownload = null
        if (uri != null && f != null) {
            run(tr("Lade ${f.name} herunter …")) {
                withContext(Dispatchers.IO) {
                    val os = context.contentResolver.openOutputStream(uri) ?: throw IllegalStateException(tr("Ziel nicht beschreibbar"))
                    os.use { stream -> client.sftp { it.get(f.path, stream) } }
                }
                toast(tr("${f.name} gespeichert"))
            }
        }
    }

    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        val dir = path ?: return@rememberLauncherForActivityResult
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        run(tr("Lade ${uris.size} Datei(en) hoch …")) {
            uris.forEach { uri ->
                val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                } ?: "upload_${System.currentTimeMillis()}"
                withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException(tr("Datei nicht lesbar"))
                    input.use { stream -> client.sftp { it.put(stream, join(dir, name)) } }
                }
            }
            toast(tr("Hochgeladen"))
            reload++
        }
    }

    // ---------- Texteditor ----------
    val edit = editing
    if (edit != null) {
        var askDiscard by remember { mutableStateOf(false) }
        val close: () -> Unit = { if (editDirty) { askDiscard = true } else { editing = null } }
        BackHandler { close() }
        PiScaffold(
            title = edit.name,
            subtitle = if (editDirty) tr("geändert") else edit.path,
            onBack = close,
            actions = {
                IconButton(onClick = {
                    run(tr("Speichere …")) {
                        val bytes = editText.toByteArray(Charsets.UTF_8)
                        client.sftp { it.put(ByteArrayInputStream(bytes), edit.path) }
                        editDirty = false
                        toast(tr("Gespeichert"))
                        reload++
                    }
                }) { Icon(Icons.Filled.Save, tr("Speichern")) }
            }
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
                busy?.let { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it; editDirty = true },
                    modifier = Modifier.fillMaxSize().padding(8.dp).horizontalScroll(rememberScrollState()),
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color.White),
                    keyboardOptions = KeyboardOptions(autoCorrect = false, capitalization = KeyboardCapitalization.None)
                )
            }
        }
        if (askDiscard) {
            ConfirmDialog(tr("Änderungen verwerfen?"), tr("Die Datei wurde geändert und noch nicht gespeichert."), tr("Verwerfen"), danger = true,
                onConfirm = { editing = null; editDirty = false }, onDismiss = { askDiscard = false })
        }
        return
    }

    fun openFile(f: RemoteFile) {
        if (f.isDir) {
            path = f.path
            return
        }
        if (f.size > 2 * 1024 * 1024) {
            toast(tr("Zu groß für den Editor – bitte herunterladen"))
            return
        }
        run(tr("Öffne ${f.name} …")) {
            val bytes = client.sftp { sftp -> sftp.get(f.path).use { it.readBytes() } }
            if (bytes.take(4000).any { it == 0.toByte() }) {
                toast(tr("Binärdatei – bitte herunterladen"))
            } else {
                editText = String(bytes, Charsets.UTF_8)
                editDirty = false
                editing = f
            }
        }
    }

    val currentPath = path
    BackHandler(enabled = currentPath != null && currentPath != "/") {
        path = parent(currentPath ?: "/")
    }

    PiScaffold(
        title = tr("Dateien"),
        subtitle = currentPath ?: "…",
        onBack = onBack,
        actions = {
            IconButton(onClick = { path = parent(currentPath ?: "/") }) { Icon(Icons.Filled.ArrowUpward, tr("Ebene höher")) }
            IconButton(onClick = { path = null }) { Icon(Icons.Filled.Home, "Home") }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, tr("Mehr")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(tr("Aktualisieren")) }, leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                        onClick = { menu = false; reload++ })
                    DropdownMenuItem(text = { Text(if (showHidden) tr("Versteckte ausblenden") else tr("Versteckte anzeigen")) },
                        leadingIcon = { Icon(if (showHidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, null) },
                        onClick = { menu = false; showHidden = !showHidden })
                    DropdownMenuItem(text = { Text(tr("Neuer Ordner")) }, leadingIcon = { Icon(Icons.Filled.CreateNewFolder, null) },
                        onClick = { menu = false; newDialog = "dir" })
                    DropdownMenuItem(text = { Text(tr("Neue Datei")) }, leadingIcon = { Icon(Icons.Filled.NoteAdd, null) },
                        onClick = { menu = false; newDialog = "file" })
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { uploadLauncher.launch(arrayOf("*/*")) }) {
                Icon(Icons.Filled.Upload, tr("Hochladen"))
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (loading || busy != null) LinearProgressIndicator(Modifier.fillMaxWidth())
            busy?.let { Text(it, color = Muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
            error?.let { ErrorCard(it, Modifier.padding(16.dp)) }
            val visible = files.filter { showHidden || !it.name.startsWith(".") }
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(visible, key = { it.path }) { f ->
                    FileRow(
                        f,
                        onClick = { openFile(f) },
                        onDownload = { pendingDownload = f; downloadLauncher.launch(f.name) },
                        onEdit = { openFile(f) },
                        onRename = { renameTarget = f },
                        onDelete = { deleteTarget = f },
                        onInfo = { infoTarget = f }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                }
                if (!loading && visible.isEmpty() && error == null) {
                    item { Text(tr("Ordner ist leer"), color = Muted, modifier = Modifier.padding(24.dp)) }
                }
            }
        }
    }

    renameTarget?.let { f ->
        TextInputDialog(tr("Umbenennen"), tr("Neuer Name"), f.name, onDismiss = { renameTarget = null }) { newName ->
            run(tr("Benenne um …")) {
                client.sftp { it.rename(f.path, join(parent(f.path), newName)) }
                reload++
            }
        }
    }
    newDialog?.let { kind ->
        TextInputDialog(if (kind == "dir") tr("Neuer Ordner") else tr("Neue Datei"), "Name", "", onDismiss = { newDialog = null }) { name ->
            val dir = currentPath ?: return@TextInputDialog
            run(tr("Erstelle …")) {
                client.sftp {
                    if (kind == "dir") it.mkdir(join(dir, name)) else it.put(ByteArrayInputStream(ByteArray(0)), join(dir, name))
                }
                reload++
            }
        }
    }
    deleteTarget?.let { f ->
        ConfirmDialog(
            tr("Löschen?"),
            if (f.isDir) tr("Ordner \"${f.name}\" mit gesamtem Inhalt löschen?") else tr("Datei \"${f.name}\" löschen?"),
            tr("Löschen"), danger = true,
            onConfirm = {
                run(tr("Lösche …")) {
                    if (f.isDir && !f.isLink) {
                        val r = client.exec("rm -rf " + shQuote(f.path))
                        if (!r.ok) throw IllegalStateException(r.text)
                    } else {
                        client.sftp { it.rm(f.path) }
                    }
                    reload++
                }
            },
            onDismiss = { deleteTarget = null }
        )
    }
    infoTarget?.let { f ->
        AlertDialog(
            onDismissRequest = { infoTarget = null },
            title = { Text(f.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    InfoLine(tr("Pfad"), f.path)
                    InfoLine(tr("Typ"), when {
                        f.isLink && f.isDir -> tr("Link auf Ordner")
                        f.isLink -> "Link"
                        f.isDir -> tr("Ordner")
                        else -> tr("Datei")
                    })
                    if (!f.isDir) InfoLine(tr("Größe"), tr("${formatBytes(f.size)} (${f.size} Bytes)"))
                    InfoLine(tr("Geändert"), dateFmt.format(Date(f.mtime)))
                    InfoLine(tr("Rechte"), f.perms)
                    InfoLine(tr("UID / GID"), "${f.uid} / ${f.gid}")
                }
            },
            confirmButton = { TextButton(onClick = { infoTarget = null }) { Text("OK") } }
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Muted)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun FileRow(
    f: RemoteFile,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onEdit: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onInfo: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val icon = when {
            f.isDir -> Icons.Filled.Folder
            f.isLink -> Icons.Filled.Link
            f.name.endsWith(".txt") || f.name.endsWith(".py") || f.name.endsWith(".sh") ||
                    f.name.endsWith(".conf") || f.name.endsWith(".yaml") || f.name.endsWith(".json") -> Icons.Filled.Description
            else -> Icons.Filled.InsertDriveFile
        }
        Icon(icon, null, tint = if (f.isDir) Amber else Muted)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (if (f.isDir) "" else formatBytes(f.size) + " · ") + dateFmt.format(Date(f.mtime)) + " · " + f.perms,
                style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1
            )
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, tr("Aktionen")) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (!f.isDir) {
                    DropdownMenuItem(text = { Text(tr("Bearbeiten")) }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                        onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text(tr("Herunterladen")) }, leadingIcon = { Icon(Icons.Filled.Download, null) },
                        onClick = { menu = false; onDownload() })
                }
                DropdownMenuItem(text = { Text(tr("Umbenennen")) }, leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, null) },
                    onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text(tr("Eigenschaften")) }, leadingIcon = { Icon(Icons.Filled.Info, null) },
                    onClick = { menu = false; onInfo() })
                DropdownMenuItem(text = { Text(tr("Löschen"), color = Danger) }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = Danger) },
                    onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value, { value = it }, label = { Text(label) }, singleLine = true) },
        confirmButton = {
            TextButton(enabled = value.isNotBlank(), onClick = { onConfirm(value.trim()); onDismiss() }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) } }
    )
}
