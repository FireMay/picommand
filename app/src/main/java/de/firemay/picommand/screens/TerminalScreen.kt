package de.firemay.picommand.screens

import de.firemay.picommand.ui.CommandExplainDialog
import de.firemay.picommand.i18n.tr

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.Device
import de.firemay.picommand.monitor.Monitor
import de.firemay.picommand.terminal.TerminalEmulator
import de.firemay.picommand.terminal.TerminalService
import de.firemay.picommand.terminal.TerminalSessions
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import de.firemay.picommand.ui.Raspberry
import kotlinx.coroutines.delay

private val TERM_BG = Color(0xFF0B0C0E)
private val TERM_FG = Color(0xFFDDE3DA)

/** xterm-Grundpalette (dunkles Theme) */
private val PALETTE16 = intArrayOf(
    0xFF1B1D22.toInt(), 0xFFE5534B.toInt(), 0xFF6CC24A.toInt(), 0xFFD9B44A.toInt(),
    0xFF539BF5.toInt(), 0xFFC678DD.toInt(), 0xFF39C5CF.toInt(), 0xFFC9D1D9.toInt(),
    0xFF5C6370.toInt(), 0xFFFF7B72.toInt(), 0xFF8EE16A.toInt(), 0xFFF2CC60.toInt(),
    0xFF6CB6FF.toInt(), 0xFFDCBDFB.toInt(), 0xFF56D4DD.toInt(), 0xFFFFFFFF.toInt()
)

private val CUBE_STEPS = intArrayOf(0, 95, 135, 175, 215, 255)

private fun colorOf(c: Int, default: Int): Int = when {
    c == TerminalEmulator.DEFAULT -> default
    c >= 0x1000000 -> 0xFF000000.toInt() or (c and 0xFFFFFF)
    c < 16 -> PALETTE16[c]
    c < 232 -> {
        val i = c - 16
        val r = CUBE_STEPS[i / 36]
        val g = CUBE_STEPS[(i / 6) % 6]
        val b = CUBE_STEPS[i % 6]
        0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
    }
    else -> {
        val v = 8 + (c - 232) * 10
        0xFF000000.toInt() or (v shl 16) or (v shl 8) or v
    }
}

private const val SENTINEL = "  "

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TerminalScreen(device: Device, onBack: () -> Unit) {
    val context = LocalContext.current
    // Sitzung lebt in TerminalSessions weiter – auch wenn dieser Bildschirm verlassen wird
    var session by remember(device.id) { mutableStateOf(TerminalSessions.getOrStart(device)) }
    val version by session.version.collectAsState()
    val connected by session.connected.collectAsState()
    val closed by session.closed.collectAsState()
    val status by session.status.collectAsState()
    val emulator = session.emulator

    var fontSize by remember { mutableFloatStateOf(12f) }
    var scrollOffset by remember { mutableIntStateOf(0) }
    var confirmClose by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var ctrlArmed by remember { mutableStateOf(false) }
    var directManual by remember { mutableStateOf(false) }
    var line by remember { mutableStateOf(TextFieldValue("")) }
    var keysOpen by remember { mutableStateOf(false) }
    // Kurzes Aufleuchten des Eingabefelds, wenn man ins Terminal tippt
    var lit by remember { mutableStateOf(false) }
    LaunchedEffect(lit) { if (lit) { delay(450); lit = false } }
    var explain by remember { mutableStateOf<String?>(null) }
    var directValue by remember { mutableStateOf(TextFieldValue(SENTINEL, TextRange(SENTINEL.length))) }
    val haptic = LocalHapticFeedback.current
    val focus = remember { FocusRequester() }
    val lineFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // Handy-Tastatur und Tastenfeld gleichzeitig wären zu viel für den Bildschirm
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible) { if (imeVisible) keysOpen = false }
    val keyboard = LocalSoftwareKeyboardController.current
    val history = session.history
    var historyIndex by remember { mutableIntStateOf(-1) }
    var showSelect by remember { mutableStateOf(false) }
    var pressMenu by remember { mutableStateOf<Offset?>(null) }

    // Vollbild-Programme (nano, htop, mc …) schalten automatisch auf Direkteingabe
    val altScreen = remember(version) { emulator.useAlt }
    val appCursor = remember(version) { emulator.appCursorKeys }
    val direct = directManual || altScreen

    // Ohne Benachrichtigungs-Erlaubnis blendet Android den Hinweis "Terminal läuft" aus
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        TerminalService.updateNotification(context)
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !Monitor.canNotify(context)) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun send(text: String) {
        scrollOffset = 0
        session.send(text)
    }

    fun withCtrl(text: String): String {
        if (!ctrlArmed || text.isEmpty()) return text
        ctrlArmed = false
        val c = text[0]
        val ctrl = when (c) {
            in 'a'..'z' -> (c.code - 'a'.code + 1).toChar()
            in 'A'..'Z' -> (c.code - 'A'.code + 1).toChar()
            ' ', '@', '2' -> '\u0000'
            '[', '3' -> '\u001b'
            '\\', '4' -> '\u001c'
            ']', '5' -> '\u001d'
            else -> c
        }
        return ctrl + text.substring(1)
    }

    fun setLine(text: String) { line = TextFieldValue(text, TextRange(text.length)) }

    /** Setzt Text an der Schreibmarke im Eingabefeld ein */
    fun insert(text: String) {
        val sel = line.selection
        line = TextFieldValue(line.text.replaceRange(sel.min, sel.max, text), TextRange(sel.min + text.length))
    }

    fun sendLine() {
        if (!connected) return
        val text = line.text
        if (text.isNotBlank()) {
            history.remove(text)
            history.add(text)
            while (history.size > 100) history.removeAt(0)
        }
        historyIndex = -1
        send(text.replace('\n', '\r') + "\r")
        setLine("")
    }

    fun editLine(v: TextFieldValue) {
        // Enter auf einer echten Tastatur schickt den Befehl ab, statt eine neue Zeile zu beginnen
        val enter = v.text.length == line.text.length + 1 && v.text.count { it == '\n' } > line.text.count { it == '\n' }
        if (enter) sendLine() else line = v
    }

    /** Zeilenmodus: ↑/↓ blättern durch die letzten Befehle im Eingabefeld */
    fun historyStep(up: Boolean) {
        if (history.isEmpty()) return
        historyIndex = when {
            up && historyIndex == -1 -> history.size - 1
            up -> (historyIndex - 1).coerceAtLeast(0)
            historyIndex == -1 -> -1
            else -> historyIndex + 1
        }
        if (historyIndex >= history.size) historyIndex = -1
        setLine(if (historyIndex == -1) "" else history[historyIndex])
    }

    /** Fügt die Zwischenablage ein. Im Zeilenmodus landet ein einzelner Befehl im Eingabefeld, damit man ihn vor dem Senden sieht. */
    fun paste() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (text.isEmpty()) {
            Toast.makeText(context, tr("Die Zwischenablage ist leer."), Toast.LENGTH_SHORT).show()
            return
        }
        val single = text.trimEnd('\n', '\r')
        if (!direct && '\n' !in single && '\r' !in single) {
            insert(single)
            return
        }
        val body = text.replace("\r\n", "\r").replace('\n', '\r')
        send(if (emulator.bracketedPaste) "\u001b[200~$body\u001b[201~" else body)
    }

    fun copyAll() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Terminal", emulator.allText()))
        Toast.makeText(context, tr("Terminal-Text kopiert"), Toast.LENGTH_SHORT).show()
    }

    fun showKeyboard() {
        runCatching { (if (direct) focus else lineFocus).requestFocus() }
        if (!direct) lit = true
        keyboard?.show()
    }

    PiScaffold(
        title = "Terminal",
        subtitle = "${device.user}@${device.host}" + when {
            closed -> tr(" · beendet")
            connected && device.useTmux -> tr(" · tmux · läuft im Hintergrund")
            connected -> tr(" · läuft auch im Hintergrund")
            else -> tr(" · verbinde …")
        },
        onBack = onBack,
        actions = {
            if (closed) {
                IconButton(onClick = { session = TerminalSessions.getOrStart(device) }) {
                    Icon(Icons.Filled.Refresh, tr("Neu verbinden"))
                }
            } else {
                IconButton(onClick = { confirmClose = true }) { Icon(Icons.Filled.Close, tr("Sitzung beenden")) }
            }
            IconButton(onClick = { fontSize = (fontSize - 1).coerceAtLeast(7f) }) { Icon(Icons.Filled.ZoomOut, tr("Kleiner")) }
            IconButton(onClick = { fontSize = (fontSize + 1).coerceAtMost(24f) }) { Icon(Icons.Filled.ZoomIn, tr("Größer")) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, tr("Mehr")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (directManual) tr("Zeileneingabe verwenden") else tr("Direkteingabe verwenden")) },
                        onClick = { menu = false; directManual = !directManual }
                    )
                    DropdownMenuItem(text = { Text(tr("Einfügen")) }, onClick = { menu = false; paste() })
                    DropdownMenuItem(text = { Text(tr("Text markieren & kopieren")) }, onClick = { menu = false; showSelect = true })
                    DropdownMenuItem(text = { Text(tr("Alles kopieren")) }, onClick = { menu = false; copyAll() })
                    DropdownMenuItem(text = { Text(tr("Bildschirm leeren")) }, onClick = { menu = false; session.clear() })
                }
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            status?.let {
                Text(
                    it, color = Amber, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF2A2310))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
            TerminalCanvas(
                emulator = emulator,
                version = version,
                fontSizeSp = fontSize,
                scrollOffset = scrollOffset,
                showCursor = connected && scrollOffset == 0,
                onResize = { c, r -> session.resize(c, r) },
                onScroll = { delta -> scrollOffset = (scrollOffset + delta).coerceIn(0, emulator.scrollbackSize()) },
                onTap = { showKeyboard() },
                onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); pressMenu = it },
                modifier = Modifier.fillMaxSize()
            )
                // Langes Drücken: Menü direkt am Finger, wie man es von Android kennt
                pressMenu?.let { p ->
                    Box(Modifier.offset { IntOffset(p.x.toInt(), p.y.toInt()) }) {
                        DropdownMenu(expanded = true, onDismissRequest = { pressMenu = null }) {
                            DropdownMenuItem(text = { Text(tr("Einfügen")) }, onClick = { pressMenu = null; paste() })
                            DropdownMenuItem(text = { Text(tr("Text markieren & kopieren")) }, onClick = { pressMenu = null; showSelect = true })
                            DropdownMenuItem(text = { Text(tr("Alles kopieren")) }, onClick = { pressMenu = null; copyAll() })
                        }
                    }
                }
            }
            KeyBar(
                appCursor = appCursor,
                ctrlArmed = ctrlArmed,
                direct = direct,
                open = keysOpen,
                onToggle = {
                    keysOpen = !keysOpen
                    if (keysOpen) { if (!direct) focusManager.clearFocus(); keyboard?.hide() }
                },
                onCtrl = { ctrlArmed = !ctrlArmed },
                onSend = { send(it) },
                onChar = { if (direct) send(it) else insert(it) },
                onHistory = { up -> historyStep(up) }
            )
            if (direct) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(6.dp)
                        .background(Color(0xFF16181C), RoundedCornerShape(10.dp))
                        .pointerInput(Unit) { detectTapGestures { showKeyboard() } }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Keyboard, null, tint = PiGreen)
                    Box(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(
                            if (altScreen) tr("Direkteingabe – Tasten gehen sofort an das Programm")
                            else tr("Direkteingabe aktiv – hier tippen für die Tastatur"),
                            color = Muted, style = MaterialTheme.typography.bodySmall
                        )
                        // Unsichtbares Eingabefeld: jede Taste wird sofort gesendet
                        BasicTextField(
                            value = directValue,
                            onValueChange = { v ->
                                val t = v.text
                                when {
                                    t.length < SENTINEL.length ->
                                        repeat(SENTINEL.length - t.length) { send("\u007f") }
                                    t.startsWith(SENTINEL) && t.length > SENTINEL.length ->
                                        send(withCtrl(t.substring(SENTINEL.length).replace('\n', '\r')))
                                    t != SENTINEL -> {
                                        val typed = t.replace(" ", "")
                                        if (typed.isNotEmpty()) send(withCtrl(typed.replace('\n', '\r')))
                                    }
                                }
                                directValue = TextFieldValue(SENTINEL, TextRange(SENTINEL.length))
                            },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
                            cursorBrush = SolidColor(Color.Transparent),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrect = false,
                                capitalization = KeyboardCapitalization.None,
                                imeAction = ImeAction.Send
                            ),
                            keyboardActions = KeyboardActions(onSend = { send("\r") }, onDone = { send("\r") }),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus)
                        )
                    }
                }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            } else {
                CommandBox(
                    value = line,
                    label = when {
                        connected -> tr("Hier Befehl eintippen")
                        closed -> tr("Sitzung beendet")
                        else -> tr("Verbinde …")
                    },
                    lit = lit,
                    focus = lineFocus,
                    onChange = { editLine(it) },
                    onPaste = { paste() },
                    onClear = { setLine("") },
                    onExplain = { explain = line.text },
                    onSend = { sendLine() }
                )
            }
        }
    }

    explain?.let { CommandExplainDialog(it, onDismiss = { explain = null }) }

    if (showSelect) {
        val text = remember { emulator.allText() }
        Dialog(onDismissRequest = { showSelect = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(TERM_BG).padding(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Text markieren: lange drücken und ziehen"), color = Muted,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { copyAll(); showSelect = false }) { Text(tr("Alles kopieren")) }
                    TextButton(onClick = { showSelect = false }) { Text(tr("Schließen")) }
                }
                val vs = rememberScrollState()
                LaunchedEffect(Unit) { vs.scrollTo(vs.maxValue) }
                SelectionContainer(Modifier.weight(1f).fillMaxWidth().verticalScroll(vs)) {
                    Text(text, color = TERM_FG, fontFamily = FontFamily.Monospace, fontSize = fontSize.sp)
                }
            }
        }
    }

    if (confirmClose) {
        ConfirmDialog(
            title = tr("Sitzung beenden?"),
            text = if (device.useTmux)
                tr("Die Verbindung wird getrennt. Programme in der tmux-Sitzung laufen auf dem Pi weiter.")
            else tr("Die SSH-Verbindung wird getrennt. Laufende Programme im Terminal werden dabei beendet."),
            confirmLabel = tr("Beenden"),
            danger = true,
            onConfirm = { TerminalSessions.close(device.id); onBack() },
            onDismiss = { confirmClose = false }
        )
    }
}

@Composable
private fun TerminalCanvas(
    emulator: TerminalEmulator,
    version: Long,
    fontSizeSp: Float,
    scrollOffset: Int,
    showCursor: Boolean,
    onResize: (Int, Int) -> Unit,
    onScroll: (Int) -> Unit,
    onTap: () -> Unit,
    onLongPress: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val textPx = with(density) { fontSizeSp.sp.toPx() }
    val paint = remember(textPx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = textPx
        }
    }
    val cellW = remember(paint) { paint.measureText("M") }
    val ascent = remember(paint) { paint.fontMetrics.ascent }
    val cellH = remember(paint) { (paint.fontMetrics.descent - paint.fontMetrics.ascent) * 1.08f }
    val bgPaint = remember { Paint() }
    val defFg = TERM_FG.toArgb()
    val defBg = TERM_BG.toArgb()
    var dragAccum by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier
            .background(TERM_BG)
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .pointerInput(cellH) {
                detectVerticalDragGestures { _, drag ->
                    dragAccum += drag
                    val lines = (dragAccum / cellH).toInt()
                    if (lines != 0) {
                        onScroll(lines)
                        dragAccum -= lines * cellH
                    }
                }
            }
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }, onLongPress = { onLongPress(it) }) }
    ) {
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val cols = (wPx / cellW).toInt().coerceAtLeast(10)
        val rows = (hPx / cellH).toInt().coerceAtLeast(4)
        LaunchedEffect(cols, rows) { onResize(cols, rows) }

        Canvas(Modifier.fillMaxSize()) {
            // "version" lesen, damit bei jeder Änderung neu gezeichnet wird
            if (version < 0) return@Canvas
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                emulator.read { screen, sb ->
                    val off = scrollOffset.coerceAtMost(sb.size)
                    val visible = minOf(rows, screen.size)
                    for (r in 0 until visible) {
                        val srcIndex = r - off
                        val line = (if (srcIndex < 0) sb.getOrNull(sb.size + srcIndex) else screen.getOrNull(srcIndex))
                            ?: continue
                        val y = r * cellH
                        val baseline = y - ascent
                        val n = minOf(line.chars.size, cols)
                        var i = 0
                        while (i < n) {
                            val fgC = line.fg[i]
                            val bgC = line.bg[i]
                            val fl = line.flags[i].toInt()
                            var j = i + 1
                            while (j < n && line.fg[j] == fgC && line.bg[j] == bgC && line.flags[j].toInt() == fl) j++
                            var fg = colorOf(fgC, defFg)
                            var bg = colorOf(bgC, defBg)
                            if (fl and TerminalEmulator.BOLD.toInt() != 0 && fgC in 0..7) fg = PALETTE16[fgC + 8]
                            if (fl and TerminalEmulator.INVERSE.toInt() != 0) {
                                val t = fg
                                fg = bg
                                bg = t
                            }
                            if (bg != defBg) {
                                bgPaint.color = bg
                                nc.drawRect(i * cellW, y, j * cellW, y + cellH, bgPaint)
                            }
                            paint.color = fg
                            paint.isFakeBoldText = fl and TerminalEmulator.BOLD.toInt() != 0
                            paint.isUnderlineText = fl and TerminalEmulator.UNDERLINE.toInt() != 0
                            nc.drawText(line.chars, i, j - i, i * cellW, baseline, paint)
                            i = j
                        }
                    }
                    if (showCursor && emulator.cursorVisible && off == 0) {
                        bgPaint.color = 0x996CC24A.toInt()
                        val cx = emulator.cursorX * cellW
                        val cy = emulator.cursorY * cellH
                        nc.drawRect(cx, cy, cx + cellW, cy + cellH, bgPaint)
                    }
                }
                paint.isFakeBoldText = false
                paint.isUnderlineText = false
            }
        }
        if (scrollOffset > 0) {
            Text(
                tr("Verlauf −$scrollOffset Zeilen · nach oben wischen zum Zurückkehren"),
                color = Muted, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopEnd).background(Color(0xCC16181C)).padding(4.dp)
            )
        }
    }
}

private val KEY_BG = Color(0xFF23262D)

/** Taste: Beschriftung und darunter bei Bedarf eine kurze Erklärung */
@Composable
private fun Key(
    label: String, modifier: Modifier = Modifier, hint: String? = null,
    bg: Color = KEY_BG, fg: Color = Color.White, onClick: () -> Unit
) {
    Column(
        modifier.heightIn(min = 38.dp).clip(RoundedCornerShape(9.dp)).background(bg).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (hint == null) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Text(label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (hint != null) Text(hint, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Eingabefeld: wächst bei langen Befehlen bis fünf Zeilen mit, danach wird darin geblättert */
@Composable
private fun CommandBox(
    value: TextFieldValue, label: String, lit: Boolean, focus: FocusRequester,
    onChange: (TextFieldValue) -> Unit, onPaste: () -> Unit, onClear: () -> Unit, onExplain: () -> Unit, onSend: () -> Unit
) {
    // Quer gehalten ist neben der Tastatur kaum Platz: dann alles in eine Zeile
    val compact = LocalConfiguration.current.screenHeightDp < 480
    val bg by animateColorAsState(if (lit) Color(0xFF35502B) else Color(0xFF1A2119), label = "feld")
    val shape = RoundedCornerShape(14.dp)

    @Composable
    fun field(modifier: Modifier) = BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.focusRequester(focus).semantics { contentDescription = label },
        maxLines = if (compact) 2 else 5,
        textStyle = TextStyle(fontFamily = FontFamily.Monospace, color = Color.White, fontSize = 15.sp, lineHeight = 21.sp),
        cursorBrush = SolidColor(PiGreen),
        keyboardOptions = KeyboardOptions(
            // Nur so lassen alle Tastaturen Befehle in Ruhe – sonst wird aus „expr“ schnell „Express“. Der Text bleibt lesbar.
            keyboardType = KeyboardType.Password,
            autoCorrect = false,
            capitalization = KeyboardCapitalization.None,
            imeAction = ImeAction.Send
        ),
        keyboardActions = KeyboardActions(onSend = { onSend() }),
        decorationBox = { inner ->
            Box {
                if (value.text.isEmpty()) Text(
                    if (compact) label else tr("zum Beispiel: uptime"), color = Muted,
                    fontFamily = FontFamily.Monospace, fontSize = 15.sp, lineHeight = 21.sp
                )
                inner()
            }
        }
    )

    val grey = Color(0xFF2E352C)
    Column(
        Modifier.fillMaxWidth().padding(8.dp).clip(shape).background(bg).border(2.dp, PiGreen, shape)
            .padding(horizontal = 12.dp, vertical = if (compact) 6.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (compact) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            field(Modifier.weight(1f))
            Key(tr("Einfügen"), bg = grey, onClick = onPaste)
            Key(tr("Senden"), bg = PiGreen, fg = Color.Black, onClick = onSend)
        } else {
            Text(">_ $label", color = Color(0xFF9BE57D), style = MaterialTheme.typography.labelLarge)
            field(Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Key(tr("Einfügen"), Modifier.weight(1f, fill = false), bg = grey, onClick = onPaste)
                    if (value.text.isNotEmpty()) {
                        Key(tr("Leeren"), Modifier.weight(1f, fill = false), bg = grey, onClick = onClear)
                        Key(tr("Erklären"), Modifier.weight(1f, fill = false), bg = grey, onClick = onExplain)
                    }
                }
                Key(tr("Senden"), Modifier.widthIn(min = 80.dp), bg = PiGreen, fg = Color.Black, onClick = onSend)
            }
        }
    }
}

/** Die wichtigsten Tasten sind immer zu sehen, alle übrigen liegen sortiert hinter „Tasten“ */
@Composable
private fun KeyBar(
    appCursor: Boolean,
    ctrlArmed: Boolean,
    direct: Boolean,
    open: Boolean,
    onToggle: () -> Unit,
    onCtrl: () -> Unit,
    onSend: (String) -> Unit,
    onChar: (String) -> Unit,
    onHistory: (Boolean) -> Unit
) {
    fun arrow(c: Char) = if (appCursor) "\u001bO$c" else "\u001b[$c"
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (direct) Key(tr("Strg"), Modifier.weight(1f), bg = if (ctrlArmed) PiGreen else KEY_BG, fg = if (ctrlArmed) Color.Black else Color.White, onClick = onCtrl)
        Key("Tab", Modifier.weight(1f)) { onSend("\t") }
        Key("↑", Modifier.weight(0.9f)) { if (direct) onSend(arrow('A')) else onHistory(true) }
        Key("↓", Modifier.weight(0.9f)) { if (direct) onSend(arrow('B')) else onHistory(false) }
        Key(tr("Strg+C"), Modifier.weight(1.4f)) { onSend("\u0003") }
        Key(
            tr("Tasten") + if (open) " ▾" else " ▴", Modifier.weight(1.5f),
            bg = if (open) Raspberry else Color(0xFF3A2430), fg = if (open) Color.White else Color(0xFFFF8FB0), onClick = onToggle
        )
    }
    if (!open) return

    @Composable
    fun group(title: String?, columns: Int, keys: List<Triple<String, String, String?>>, press: (String) -> Unit = onSend) {
        if (title != null) Text(title, color = Muted, style = MaterialTheme.typography.labelMedium)
        keys.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (label, seq, hint) -> Key(label, Modifier.weight(1f), hint) { press(seq) } }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.45f).dp).background(Color(0xFF181B22))
            .verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        group(tr("Befehle"), 3, listOf(
            Triple(tr("Strg+C"), "\u0003", tr("Abbrechen")), Triple(tr("Strg+D"), "\u0004", tr("Abmelden")),
            Triple(tr("Strg+Z"), "\u001a", tr("Anhalten")), Triple(tr("Strg+L"), "\u000c", tr("Aufräumen")),
            Triple(tr("Strg+O"), "\u000f", tr("Speichern (nano)")), Triple(tr("Strg+X"), "\u0018", tr("Beenden (nano)"))
        ))
        group(tr("Bewegen"), 5, listOf(
            Triple("←", arrow('D'), null), Triple("→", arrow('C'), null),
            Triple(tr("Pos1"), if (appCursor) "\u001bOH" else "\u001b[H", null), Triple(tr("Ende"), if (appCursor) "\u001bOF" else "\u001b[F", null),
            Triple("Esc", "\u001b", null)
        ))
        // Seitenweise blättern und Zeichen, die auf Handy-Tastaturen versteckt sind
        group(null, 6, listOf(
            Triple(tr("Bild↑"), "\u001b[5~", null), Triple(tr("Bild↓"), "\u001b[6~", null),
            Triple("|", "|", null), Triple("/", "/", null), Triple("-", "-", null), Triple("~", "~", null)
        )) { if (it.length == 1) onChar(it) else onSend(it) }
        group(tr("F-Tasten"), 5, listOf("OP", "OQ", "OR", "OS", "[15~", "[17~", "[18~", "[19~", "[20~", "[21~")
            .mapIndexed { i, q -> Triple("F${i + 1}", "\u001b$q", null) })
    }
}
