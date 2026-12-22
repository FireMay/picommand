package de.firemay.picommand.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Paint
import android.graphics.RectF
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.data.Device
import de.firemay.picommand.desktop.DesktopSession
import de.firemay.picommand.desktop.Keys
import de.firemay.picommand.desktop.Viewport
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

private const val LEFT = 1
private const val RIGHT = 4
private const val WHEEL_UP = 8
private const val WHEEL_DOWN = 16
private const val FIELD = "  "

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** Die normale Oberfläche des Pi auf dem Handy: Bild, Maus und Tastatur durch die SSH-Verbindung */
@Composable
fun DesktopScreen(device: Device, onBack: () -> Unit, onHelp: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.activity() }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    var session by remember(device.id) { mutableStateOf(DesktopSession(device)) }
    val state by session.state.collectAsState()
    val memory by session.memoryMb.collectAsState()
    var fullscreen by remember { mutableStateOf(false) }
    var touchpad by remember { mutableStateOf(AppSettings.desktopTouchpad) }
    var showKeys by remember { mutableStateOf(false) }
    var hintSeen by remember { mutableStateOf(false) }
    val mods = remember { mutableStateListOf<Int>() }
    val focus = remember { FocusRequester() }
    var field by remember { mutableStateOf(TextFieldValue(FIELD, TextRange(FIELD.length))) }
    val running = state is DesktopSession.State.Running

    DisposableEffect(session) {
        // Festhalten: beim Aufräumen zeigt "session" schon auf die nächste Verbindung
        val own = session
        own.start()
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) own.rfb?.setPaused(true)
            if (e == Lifecycle.Event.ON_START) own.rfb?.setPaused(false)
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); own.close() }
    }
    DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }
    // Vollbild: quer und ohne Systemleisten, beim Verlassen alles wie vorher
    DisposableEffect(fullscreen) {
        val win = activity?.window
        if (fullscreen && win != null) {
            val before = activity.requestedOrientation
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            val bars = WindowCompat.getInsetsController(win, view)
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
            onDispose {
                activity.requestedOrientation = before
                bars.show(WindowInsetsCompat.Type.systemBars())
            }
        } else onDispose { }
    }
    BackHandler(enabled = fullscreen) { fullscreen = false }

    fun tap(key: Int) { session.tapKey(key, mods.toList()); mods.clear() }
    fun type(text: String) { session.type(text, mods.toList()); mods.clear() }

    fun toggleKeyboard() {
        showKeys = !showKeys
        if (!showKeys) keyboard?.hide()
    }
    // Beim Wechsel ins Vollbild entsteht das Eingabefeld neu und braucht den Fokus wieder
    LaunchedEffect(showKeys, fullscreen) { if (showKeys) { kotlinx.coroutines.delay(150); runCatching { focus.requestFocus() }; keyboard?.show() } }

    fun paste() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (text.isEmpty()) { Toast.makeText(context, tr("Die Zwischenablage ist leer."), Toast.LENGTH_SHORT).show(); return }
        if (text.length > 5000) { Toast.makeText(context, tr("Der Text ist zu lang zum Eintippen."), Toast.LENGTH_LONG).show(); return }
        mods.clear()
        session.type(text)
    }

    fun copyFromPi() {
        val text = session.piClipboard.value
        if (text == null) {
            Toast.makeText(context, tr("Kopiere zuerst auf dem Pi einen Text, zum Beispiel mit Strg+C."), Toast.LENGTH_LONG).show()
            return
        }
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Pi", text))
        Toast.makeText(context, tr("Text vom Pi kopiert"), Toast.LENGTH_SHORT).show()
    }

    fun fit() {
        if (session.rfb?.canResize != true) {
            Toast.makeText(context, tr("Dieser Pi lässt das nicht zu."), Toast.LENGTH_LONG).show()
            return
        }
        val m = context.resources.displayMetrics
        val long = maxOf(m.widthPixels, m.heightPixels)
        val short = minOf(m.widthPixels, m.heightPixels)
        session.fitTo(1280, (1280L * short / long).toInt().coerceIn(560, 1024) / 8 * 8)
        val before = session.size.value
        scope.launch {
            kotlinx.coroutines.delay(2500)
            if (session.size.value == before) Toast.makeText(context,
                tr("Die Auflösung hat sich nicht geändert. Das klappt nur, wenn am Pi kein Monitor hängt."), Toast.LENGTH_LONG).show()
        }
    }

    val controls: @Composable () -> Unit = {
        var menu by remember { mutableStateOf(false) }
        if (running) {
            IconButton(onClick = { toggleKeyboard() }) { Icon(Icons.Filled.Keyboard, tr("Tastatur"), tint = if (showKeys) PiGreen else Color.White) }
            IconButton(onClick = { fullscreen = !fullscreen }) {
                Icon(if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, if (fullscreen) tr("Vollbild beenden") else tr("Vollbild"), tint = Color.White)
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, tr("Mehr"), tint = Color.White) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (running) {
                    DropdownMenuItem(
                        text = { Text(if (touchpad) tr("Direkt antippen statt Touchpad") else tr("Touchpad statt direkt antippen")) },
                        onClick = { menu = false; touchpad = !touchpad; AppSettings.desktopTouchpad = touchpad }
                    )
                    DropdownMenuItem(text = { Text(tr("Text vom Handy eintippen")) }, onClick = { menu = false; paste() })
                    DropdownMenuItem(text = { Text(tr("Kopierten Text vom Pi holen")) }, onClick = { menu = false; copyFromPi() })
                    DropdownMenuItem(text = { Text(tr("Auflösung ans Handy anpassen")) }, onClick = { menu = false; fit() })
                }
                DropdownMenuItem(text = { Text(tr("Hilfe")) }, onClick = { menu = false; fullscreen = false; onHelp() })
            }
        }
    }

    val body: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.fillMaxSize().background(Color.Black).imePadding()) {
            if (running && memory in 1..900 && !hintSeen && !fullscreen) {
                Row(Modifier.fillMaxWidth().background(Color(0xFF2A2310)).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Dieser Pi hat nur $memory MB Arbeitsspeicher. Öffne hier besser keinen Browser, sonst kann er hängen bleiben."),
                        color = Amber, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).padding(vertical = 6.dp))
                    TextButton(onClick = { hintSeen = true }) { Text(tr("OK")) }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (val s = state) {
                    is DesktopSession.State.Connecting -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text(tr("Desktop wird geöffnet …"), color = Muted, modifier = Modifier.padding(top = 14.dp))
                    }
                    is DesktopSession.State.Failed -> DesktopProblem(device, s, Modifier.align(Alignment.Center)) { session = DesktopSession(device) }
                    is DesktopSession.State.Running -> DesktopView(session, touchpad, onKeyboard = { toggleKeyboard() })
                }
                // Kleiner Griff am linken Rand: oben rechts säße er auf dem Schließen-Knopf der Pi-Fenster
                if (fullscreen) {
                    var open by remember { mutableStateOf(false) }
                    Column(Modifier.align(Alignment.CenterStart).background(Color(0x99000000), RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp))) {
                        IconButton(onClick = { open = !open }, modifier = Modifier.size(if (open) 48.dp else 32.dp)) {
                            Icon(if (open) Icons.Filled.ChevronLeft else Icons.Filled.ChevronRight, tr("Bedienleiste"), tint = Color.White)
                        }
                        if (open) controls()
                    }
                }
            }
            if (running && showKeys) {
                DesktopKeys(mods, onKey = { tap(it) })
                // Unsichtbares Eingabefeld: jedes Zeichen geht sofort an den Pi
                BasicTextField(
                    value = field,
                    onValueChange = { v ->
                        val t = v.text
                        when {
                            t.length < FIELD.length -> repeat(FIELD.length - t.length) { tap(Keys.BACKSPACE) }
                            t.startsWith(FIELD) && t.length > FIELD.length -> type(t.substring(FIELD.length))
                            t != FIELD -> t.replaceFirst(" ", "").replaceFirst(" ", "").takeIf { it.isNotEmpty() }?.let { type(it) }
                        }
                        field = TextFieldValue(FIELD, TextRange(FIELD.length))
                    },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
                    cursorBrush = SolidColor(Color.Transparent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false,
                        capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { tap(Keys.RETURN) }, onDone = { tap(Keys.RETURN) }),
                    modifier = Modifier.size(1.dp).focusRequester(focus)
                )
            }
        }
    }

    if (fullscreen && running) body(Modifier)
    else PiScaffold(title = "Desktop", subtitle = device.displayName, onBack = onBack, actions = { controls() }) { pad -> body(Modifier.padding(pad)) }
    LaunchedEffect(state) { if (!running) fullscreen = false }
}

/** Bild vom Pi samt Gesten */
@Composable
private fun DesktopView(session: DesktopSession, touchpad: Boolean, onKeyboard: () -> Unit) {
    val version by session.version.collectAsState()
    val size by session.size.collectAsState()
    val cursor by session.cursor.collectAsState()
    val haptic = LocalHapticFeedback.current
    val showKeyboard by rememberUpdatedState(onKeyboard)
    var vp by remember { mutableStateOf(Viewport()) }
    // Mauszeiger in Pi-Koordinaten
    var mouse by remember(session) { mutableStateOf(Offset(-1f, -1f)) }
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }

    fun resized(w: Float, h: Float) {
        vp = vp.withSizes(w, h, size.first, size.second)
        if (mouse.x < 0 || mouse.x >= size.first || mouse.y >= size.second) mouse = Offset(size.first / 2f, size.second / 2f)
    }
    LaunchedEffect(size) { resized(vp.viewW, vp.viewH) }

    fun move(p: Offset, buttons: Int) {
        mouse = Offset(p.x.coerceIn(0f, size.first - 1f), p.y.coerceIn(0f, size.second - 1f))
        session.rfb?.move(mouse.x.toInt(), mouse.y.toInt(), buttons)
    }
    fun button(buttons: Int) { session.rfb?.pointer(mouse.x.toInt(), mouse.y.toInt(), buttons) }
    fun click(b: Int) { button(0); button(b); button(0) }

    Canvas(
        Modifier.fillMaxSize()
            .onSizeChanged { resized(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(session, touchpad, size) {
                val slop = viewConfiguration.touchSlop
                val wheelStep = 22.dp.toPx()
                var lastTap = Offset.Unspecified
                var lastTapAt = 0L
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    first.consume()
                    val start = first.position
                    var now = first.uptimeMillis
                    var fingers = 1
                    var moved = false
                    var held = false
                    var dragging = false
                    var pinch = false
                    var scroll = false
                    var travel = Offset.Zero
                    var spread = 1f
                    var wheel = 0f
                    fun at(p: Offset) = Offset(vp.toDesktopX(p.x), vp.toDesktopY(p.y))
                    try {
                        while (true) {
                            val wait = viewConfiguration.longPressTimeoutMillis - (now - first.uptimeMillis)
                            val ev = if (!moved && !held && fingers == 1) {
                                if (wait <= 0) null else withTimeoutOrNull(wait) { awaitPointerEvent() }
                            } else awaitPointerEvent()
                            if (ev == null) {
                                // Lange gedrückt: loslassen = Rechtsklick, ziehen = mit gedrückter Maustaste ziehen
                                held = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                continue
                            }
                            now = ev.changes.maxOf { it.uptimeMillis }
                            val down = ev.changes.filter { it.pressed }
                            ev.changes.forEach { it.consume() }
                            if (down.isEmpty()) break
                            if (down.size > fingers) fingers = down.size
                            if (fingers == 1) {
                                val c = down[0]
                                val d = c.position - c.previousPosition
                                travel += d
                                if (!moved && travel.getDistance() > slop) {
                                    moved = true
                                    if (held || !touchpad) {
                                        if (!touchpad) move(at(start), 0)
                                        button(LEFT)
                                        dragging = true
                                    }
                                }
                                if (moved) {
                                    if (touchpad) {
                                        // Langsam = genau, schnell = weit
                                        val dt = (c.uptimeMillis - c.previousUptimeMillis).coerceAtLeast(1)
                                        val speed = hypot(d.x, d.y) / density / dt
                                        val gain = (0.8f + speed * 1.2f).coerceAtMost(3f)
                                        move(mouse + d * (gain / vp.scale), if (dragging) LEFT else 0)
                                        vp = vp.follow(mouse.x, mouse.y)
                                    } else move(at(c.position), LEFT)
                                }
                            } else if (!dragging && down.size >= 2) {
                                val a = down[0]
                                val b = down[1]
                                val mid = (a.position + b.position) / 2f
                                val before = (a.previousPosition + b.previousPosition) / 2f
                                val dist = (a.position - b.position).getDistance().coerceAtLeast(1f)
                                val distBefore = (a.previousPosition - b.previousPosition).getDistance().coerceAtLeast(1f)
                                travel += mid - before
                                spread *= dist / distBefore
                                if (!pinch && !scroll) {
                                    if (abs(spread - 1f) > 0.08f) pinch = true
                                    else if (travel.getDistance() > slop) scroll = true
                                }
                                if (pinch) vp = vp.zoomBy(dist / distBefore, mid.x, mid.y).panBy(mid.x - before.x, mid.y - before.y)
                                if (scroll) {
                                    if (!touchpad && wheel == 0f) move(at(mid), 0)
                                    wheel += mid.y - before.y
                                    while (abs(wheel) >= wheelStep) {
                                        click(if (wheel > 0) WHEEL_UP else WHEEL_DOWN)
                                        wheel -= if (wheel > 0) wheelStep else -wheelStep
                                    }
                                }
                                if (pinch || scroll) moved = true
                            }
                        }
                        if (!moved && !dragging) when (fingers) {
                            1 -> {
                                if (!touchpad) {
                                    // Zweites Antippen fast an derselben Stelle: Doppelklick braucht exakt dieselbe
                                    val again = lastTapAt > 0 && first.uptimeMillis - lastTapAt < 450 && (start - lastTap).getDistance() < 28.dp.toPx()
                                    if (!again) { move(at(start), 0); lastTap = start }
                                    lastTapAt = now
                                }
                                click(if (held) RIGHT else LEFT)
                            }
                            2 -> { if (!touchpad) move(at(start), 0); click(RIGHT) }
                            else -> showKeyboard()
                        }
                    } finally {
                        if (dragging) button(0)
                    }
                }
            }
    ) {
        if (version < 0) return@Canvas // "version" lesen, damit jedes neue Bild gezeichnet wird
        val bmp = session.bitmap ?: return@Canvas
        val s = vp.scale
        drawIntoCanvas { c ->
            c.nativeCanvas.drawBitmap(bmp, null, RectF(vp.x, vp.y, vp.x + bmp.width * s, vp.y + bmp.height * s), paint)
            cursor?.let { (info, img) ->
                val x = vp.x + (mouse.x - info.hotX) * s
                val y = vp.y + (mouse.y - info.hotY) * s
                c.nativeCanvas.drawBitmap(img, null, RectF(x, y, x + info.width * s, y + info.height * s), paint)
            }
        }
        // Zeigt sofort, wo die Maus ist, auch wenn das Bild vom Pi noch unterwegs ist
        if (touchpad) {
            val p = Offset(vp.x + mouse.x * s, vp.y + mouse.y * s)
            drawCircle(Color.Black.copy(alpha = 0.5f), 9.dp.toPx(), p, style = Stroke(3.dp.toPx()))
            drawCircle(PiGreen, 9.dp.toPx(), p, style = Stroke(1.5.dp.toPx()))
        }
    }
}

@Composable
private fun DesktopKeys(mods: MutableList<Int>, onKey: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF16181C)).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(tr("Strg") to Keys.CTRL, "Alt" to Keys.ALT, "Shift" to Keys.SHIFT).forEach { (label, key) ->
            AssistChip(
                onClick = { if (!mods.remove(key)) mods.add(key) },
                label = { Text(label) },
                colors = if (key in mods) AssistChipDefaults.assistChipColors(containerColor = PiGreen, labelColor = Color.Black)
                else AssistChipDefaults.assistChipColors()
            )
        }
        val keys = listOf(
            "Esc" to Keys.ESC, "Tab" to Keys.TAB, "↑" to Keys.UP, "↓" to Keys.DOWN, "←" to Keys.LEFT, "→" to Keys.RIGHT,
            tr("Entf") to Keys.DELETE, tr("Pi-Menü") to Keys.SUPER, "Pos1" to Keys.HOME, tr("Ende") to Keys.END,
            "Bild↑" to Keys.PAGE_UP, "Bild↓" to Keys.PAGE_DOWN
        ) + (0..11).map { "F${it + 1}" to Keys.F1 + it }
        keys.forEach { (label, key) -> AssistChip(onClick = { onKey(key) }, label = { Text(label) }) }
    }
}

/** Erklärt, warum kein Desktop kommt, und bietet an, was die App selbst beheben kann */
@Composable
private fun DesktopProblem(device: Device, f: DesktopSession.State.Failed, modifier: Modifier, onRetry: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var installError by remember { mutableStateOf<String?>(null) }
    val (title, text) = when (f.code) {
        "NODESKTOP" -> tr("Kein Desktop installiert") to tr("Auf diesem Pi läuft ein System ohne Oberfläche, zum Beispiel Raspberry Pi OS Lite. Für den Desktop-Modus brauchst du Raspberry Pi OS mit Desktop.")
        "STOPPED" -> tr("Der Desktop läuft gerade nicht") to tr("Er ist installiert, wird aber nicht gestartet. Tippe im Terminal sudo raspi-config ein, stelle unter System Options den Start mit Desktop und automatischer Anmeldung ein und starte den Pi neu.")
        "LOGIN" -> tr("Am Pi ist niemand angemeldet") to tr("Der Desktop wartet auf die Anmeldung. Tippe im Terminal sudo raspi-config ein, schalte unter System Options die automatische Anmeldung am Desktop ein und starte den Pi neu.")
        "USER" -> tr("Der Desktop gehört einem anderen Benutzer") to tr("Der Desktop läuft unter dem Benutzer „${f.detail}“. Verbinde dich in PiCommand mit diesem Benutzer, dann klappt es.")
        "X11" -> tr("Älterer Desktop (X11)") to tr("Der Desktop-Modus braucht das neuere Wayland. Tippe im Terminal sudo raspi-config ein, wähle unter Advanced Options den Punkt Wayland und dort Labwc und starte den Pi neu.")
        "NOVNC" -> tr("WayVNC fehlt") to tr("Das Programm überträgt den Bildschirm. PiCommand kann es jetzt auf dem Pi installieren.")
        "START" -> tr("Die Übertragung startet nicht") to f.detail
        else -> tr("Verbindung beendet") to f.detail.ifBlank { tr("Die Verbindung zum Desktop ist abgerissen.") }
    }
    Column(modifier.verticalScroll(rememberScrollState()).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Color.White)
        Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = Color(0xFFC9CDD3))
        installError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Amber) }
        if (busy) CircularProgressIndicator()
        if (f.code == "NOVNC") Button(enabled = !busy, onClick = {
            busy = true
            installError = null
            scope.launch {
                try {
                    val c = SshManager.get(device)
                    val r = c.exec(c.sudo("export DEBIAN_FRONTEND=noninteractive; apt-get install -y wayvnc || { apt-get update && apt-get install -y wayvnc; }"), 600_000)
                    if (r.ok) onRetry() else installError = r.text.takeLast(400)
                } catch (e: Exception) { installError = friendlyError(e) }
                busy = false
            }
        }) { Text(tr("WayVNC installieren")) }
        OutlinedButton(enabled = !busy, onClick = onRetry) { Text(tr("Nochmal versuchen")) }
    }
}
