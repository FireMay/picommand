package de.firemay.picommand.screens

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.flash.FirstBoot
import de.firemay.picommand.flash.FlashJob
import de.firemay.picommand.flash.OsCatalog
import de.firemay.picommand.flash.OsImage
import de.firemay.picommand.flash.UsbMsc
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.KeyTools
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import de.firemay.picommand.ui.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.TimeZone

private const val ACTION_USB = "de.firemay.picommand.USB_PERMISSION"

/** Neuen Pi einrichten: Raspberry Pi OS direkt vom Handy auf eine SD-Karte im USB-Kartenleser schreiben. */
@Composable
fun FlashScreen(onBack: () -> Unit, onDeviceCreated: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val usb = remember { context.getSystemService(Context.USB_SERVICE) as UsbManager }
    val st by FlashJob.state.collectAsState()

    var images by remember { mutableStateOf<List<OsImage>>(OsCatalog.fallback) }
    var imagesLoaded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<OsImage?>(null) }
    var localUri by remember { mutableStateOf<Uri?>(null) }
    var localName by remember { mutableStateOf("") }
    var onlyConfigure by remember { mutableStateOf(false) }
    var doConfig by remember { mutableStateOf(true) }
    var verify by remember { mutableStateOf(true) }

    var hostname by remember { mutableStateOf("raspberrypi") }
    var user by remember { mutableStateOf("pi") }
    var password by remember { mutableStateOf("") }
    var ssid by remember { mutableStateOf("") }
    var wifiPw by remember { mutableStateOf("") }
    var country by remember { mutableStateOf(Locale.getDefault().country.ifBlank { "DE" }) }
    val timezone = remember { TimeZone.getDefault().id }
    var keymap by remember { mutableStateOf(if (Locale.getDefault().language == "de") "de" else "us") }

    var usbDevices by remember { mutableStateOf<List<UsbDevice>>(emptyList()) }
    var usbDev by remember { mutableStateOf<UsbDevice?>(null) }
    var msc by remember { mutableStateOf<UsbMsc?>(null) }
    var usbInfo by remember { mutableStateOf("") }
    var usbError by remember { mutableStateOf<String?>(null) }
    var usbTick by remember { mutableIntStateOf(0) }
    var askStart by remember { mutableStateOf(false) }
    var newKey by remember { mutableStateOf<Pair<String, String>?>(null) } // private, public

    // Bildschirm anlassen, solange geschrieben wird
    val activity = context as? android.app.Activity
    DisposableEffect(st.phase) {
        val busy = st.phase in setOf("write", "verify", "configure")
        if (busy) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    LaunchedEffect(Unit) {
        if (!FlashJob.running) FlashJob.reset()
        runCatching { withContext(Dispatchers.IO) { OsCatalog.load() } }.onSuccess { images = it; imagesLoaded = true }
        if (selected == null) selected = images.firstOrNull()
    }

    // USB-Geräte suchen, Berechtigung abfragen
    fun openUsb(d: UsbDevice) {
        usbError = null
        scope.launch {
            try {
                val m = withContext(Dispatchers.IO) { UsbMsc(usb, d).apply { open() } }
                msc?.close()
                msc = m
                usbDev = d
                val pi = withContext(Dispatchers.IO) { FlashJob.looksLikePiCard(m) }
                usbInfo = (m.vendor.ifBlank { d.productName ?: tr("Kartenleser") }) + " · " + formatBytes(m.capacityBytes) +
                    (if (pi) tr(" · enthält schon ein Raspberry-Pi-System") else "")
            } catch (e: Exception) {
                usbError = e.message ?: e.toString()
            }
        }
    }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    ACTION_USB -> {
                        val d: UsbDevice? = if (android.os.Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                        else @Suppress("DEPRECATION") i.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                        if (d != null && usb.hasPermission(d)) openUsb(d) else usbError = tr("Zugriff auf den Kartenleser wurde nicht erlaubt.")
                    }
                    UsbManager.ACTION_USB_DEVICE_ATTACHED, UsbManager.ACTION_USB_DEVICE_DETACHED -> usbTick++
                }
            }
        }
        val f = IntentFilter().apply { addAction(ACTION_USB); addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED); addAction(UsbManager.ACTION_USB_DEVICE_DETACHED) }
        ContextCompat.registerReceiver(context, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
            // Kartenleser freigeben, falls kein Schreibvorgang ihn übernommen hat (dann ist msc null)
            runCatching { msc?.close() }
        }
    }
    LaunchedEffect(usbTick) {
        usbDevices = usb.deviceList.values.filter { UsbMsc.isMassStorage(it) }
        if (usbDev != null && usbDevices.none { it.deviceName == usbDev?.deviceName }) { msc?.close(); msc = null; usbDev = null; usbInfo = "" }
    }
    fun requestUsb(d: UsbDevice) {
        if (usb.hasPermission(d)) { openUsb(d); return }
        val pi = PendingIntent.getBroadcast(context, 0, Intent(ACTION_USB).setPackage(context.packageName), PendingIntent.FLAG_MUTABLE)
        usb.requestPermission(d, pi)
    }

    val localLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            localUri = uri
            localName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: uri.lastPathSegment.orEmpty()
            selected = null
            onlyConfigure = false
            // Eigene Sicherung (Image eines eingerichteten Pi) nicht neu einrichten
            doConfig = !localName.contains("-image-")
        }
    }

    val hostOk = Regex("^[a-z0-9][a-z0-9-]{0,62}$").matches(hostname)
    val userOk = Regex("^[a-z_][a-z0-9_-]{0,31}$").matches(user) && user != "root"
    val cfgOk = !doConfig || (hostOk && userOk && password.length >= 4 && (ssid.isBlank() || wifiPw.length >= 8))
    val srcOk = onlyConfigure || selected != null || localUri != null
    val canStart = msc != null && srcOk && cfgOk && (!onlyConfigure || doConfig) && !FlashJob.running

    PiScaffold(title = tr("Neuen Pi einrichten"), subtitle = tr("SD-Karte vom Handy beschreiben (Beta)"), onBack = onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (st.phase != "idle") {
                val cfg = FlashJob.pendingConfig
                FlashProgress(st, onCancel = { FlashJob.cancel() }, onDone = {
                    if (cfg != null) {
                        val d = Device(name = cfg.hostname, host = "${cfg.hostname}.local", user = cfg.user, password = cfg.password,
                            privateKey = FlashJob.pendingKey)
                        DeviceStore.save(d)
                        FlashJob.pendingConfig = null; FlashJob.pendingKey = ""
                        FlashJob.reset()
                        onDeviceCreated(d.id)
                    } else { FlashJob.reset(); onBack() }
                }, onReset = { FlashJob.reset() }, hostname = cfg?.hostname ?: hostname, configured = cfg != null)
                return@Column
            }

            Text(tr("Du brauchst einen USB-Kartenleser (USB-C oder mit OTG-Adapter). PiCommand lädt Raspberry Pi OS herunter, schreibt es auf die Karte und richtet WLAN, Benutzer und SSH ein – kein PC nötig."),
                style = MaterialTheme.typography.bodySmall, color = Muted)

            // 1. System
            FCard("1. " + tr("Betriebssystem")) {
                if (!imagesLoaded) Text(tr("Lade aktuelle Liste …"), style = MaterialTheme.typography.bodySmall, color = Muted)
                images.forEach { img ->
                    Row(Modifier.fillMaxWidth().clickable { selected = img; localUri = null; onlyConfigure = false; doConfig = true },
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected == img && !onlyConfigure && localUri == null, { selected = img; localUri = null; onlyConfigure = false; doConfig = true })
                        Column {
                            Text(img.name)
                            Text(listOf(img.releaseDate, if (img.downloadSize > 0) formatBytes(img.downloadSize) else "", img.description.take(80))
                                .filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { localLauncher.launch(arrayOf("*/*")) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(localUri != null, { localLauncher.launch(arrayOf("*/*")) })
                    Column {
                        Text(tr("Eigene Datei vom Handy"))
                        Text(if (localUri != null) localName else tr(".img, .img.xz, .img.gz oder .zip – z. B. ein SD-Karten-Image aus dem PiCommand-Backup"),
                            style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { onlyConfigure = true; doConfig = true; localUri = null }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(onlyConfigure, { onlyConfigure = true; doConfig = true; localUri = null })
                    Column {
                        Text(tr("Nur einrichten"))
                        Text(tr("Die Karte ist schon mit Raspberry Pi OS beschrieben – nur WLAN, Benutzer und SSH eintragen."),
                            style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            }

            // 2. Einstellungen
            FCard("2. " + tr("Einstellungen für den ersten Start")) {
                if (!onlyConfigure) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(doConfig, { doConfig = it }); Text(tr("Pi vorab einrichten"))
                }
                if (doConfig) {
                    OutlinedTextField(hostname, { hostname = it.lowercase().trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Gerätename")) },
                        isError = !hostOk, supportingText = { Text(tr("Im Netz erreichbar als $hostname.local")) })
                    OutlinedTextField(user, { user = it.lowercase().trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Benutzer")) }, isError = !userOk)
                    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Passwort")) },
                        visualTransformation = PasswordVisualTransformation(), isError = password.isNotEmpty() && password.length < 4)
                    OutlinedTextField(ssid, { ssid = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("WLAN-Name (leer = nur Netzwerkkabel)")) })
                    if (ssid.isNotBlank()) {
                        OutlinedTextField(wifiPw, { wifiPw = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("WLAN-Passwort")) },
                            visualTransformation = PasswordVisualTransformation(), isError = wifiPw.isNotEmpty() && wifiPw.length < 8)
                        OutlinedTextField(country, { country = it.uppercase().take(2) }, singleLine = true, label = { Text(tr("WLAN-Land")) })
                    }
                    OutlinedTextField(keymap, { keymap = it.lowercase().trim() }, singleLine = true, label = { Text(tr("Tastatur-Layout")) })
                    Text(tr("Zeitzone: $timezone · SSH wird eingeschaltet · PiCommand legt einen eigenen SSH-Schlüssel an und trägt das Gerät danach automatisch ein."),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }

            // 3. Kartenleser
            FCard("3. " + tr("SD-Karte")) {
                if (usbDevices.isEmpty()) Text(tr("Kein USB-Kartenleser gefunden. Kartenleser mit SD-Karte anstecken."), color = Amber)
                usbDevices.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(usbDev?.deviceName == d.deviceName, { requestUsb(d) })
                        Text((d.manufacturerName.orEmpty() + " " + d.productName.orEmpty()).trim().ifBlank { tr("USB-Speicher") }, Modifier.clickable { requestUsb(d) })
                    }
                }
                if (usbInfo.isNotBlank()) Text(usbInfo, color = PiGreen, style = MaterialTheme.typography.bodySmall)
                usbError?.let { Text(it, color = Danger, style = MaterialTheme.typography.bodySmall) }
                if (!onlyConfigure) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(verify, { verify = it }); Text(tr("Nach dem Schreiben prüfen (dauert länger, empfohlen)"))
                }
            }

            Button(enabled = canStart, onClick = { askStart = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (onlyConfigure) tr("Karte einrichten") else tr("Karte beschreiben"))
            }
            if (!canStart && !FlashJob.running) Text(
                when {
                    msc == null -> tr("Bitte zuerst den Kartenleser auswählen.")
                    !cfgOk -> tr("Bitte Gerätename, Benutzer, Passwort (mind. 4 Zeichen) und ggf. WLAN-Passwort (mind. 8 Zeichen) prüfen.")
                    else -> ""
                }, style = MaterialTheme.typography.bodySmall, color = Muted
            )
        }
    }

    if (askStart) {
        ConfirmDialog(
            if (onlyConfigure) tr("Karte einrichten?") else tr("Karte jetzt beschreiben?"),
            if (onlyConfigure) tr("Die Einstellungen werden auf der Boot-Partition gespeichert. Sonst wird nichts verändert.")
            else tr("ALLE Daten auf der Karte ($usbInfo) werden gelöscht. Das dauert je nach Karte und Internet 10–30 Minuten – App bitte geöffnet lassen und den Kartenleser nicht abziehen."),
            if (onlyConfigure) tr("Einrichten") else tr("Beschreiben"), danger = !onlyConfigure,
            onConfirm = {
                askStart = false
                val m = msc ?: return@ConfirmDialog
                scope.launch {
                    var cfg: FirstBoot? = null
                    if (doConfig) {
                        val key = runCatching { KeyTools.generate("picommand@$hostname") }.getOrNull()
                        newKey = key?.let { it.privateKey to it.publicKey }
                        cfg = FirstBoot(hostname, user, password, ssid.trim(), wifiPw, country.ifBlank { "DE" }, timezone, keymap, key?.publicKey.orEmpty())
                    }
                    FlashJob.pendingConfig = cfg
                    FlashJob.pendingKey = newKey?.first.orEmpty()
                    msc = null // gehört jetzt dem Schreibvorgang
                    usbDev = null
                    FlashJob.start(context.applicationContext, m, selected.takeIf { localUri == null && !onlyConfigure }, localUri, cfg, verify, onlyConfigure)
                }
            },
            onDismiss = { askStart = false }
        )
    }
}

@Composable
private fun FlashProgress(st: FlashJob.State, onCancel: () -> Unit, onDone: () -> Unit, onReset: () -> Unit, hostname: String, configured: Boolean) {
    FCard(tr("Fortschritt")) {
        when (st.phase) {
            "write", "verify" -> {
                val frac = if (st.total > 0) (st.written.toFloat() / st.total).coerceIn(0f, 1f)
                    else if (st.downloadTotal > 0) (st.downloaded.toFloat() / st.downloadTotal).coerceIn(0f, 1f) else 0f
                Text(if (st.phase == "write") tr("Lade und schreibe …") else tr("Prüfe die Karte …"), fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                Text(formatBytes(st.written) + (if (st.total > 0) " / " + formatBytes(st.total) else "") +
                    " · " + String.format(Locale.ROOT, "%.1f MB/s", st.speed) +
                    (if (st.phase == "write" && st.downloadTotal > 0) " · " + tr("Download ${(st.downloaded * 100 / st.downloadTotal)} %") else ""),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                Text(tr("App bitte geöffnet lassen und den Kartenleser nicht abziehen."), style = MaterialTheme.typography.bodySmall, color = Amber)
                TextButton(onClick = onCancel) { Text(tr("Abbrechen"), color = Danger) }
            }
            "configure" -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(tr("Richte den ersten Start ein …"))
            }
            "done" -> {
                Text("✓ " + tr("Fertig!"), color = PiGreen, fontWeight = FontWeight.SemiBold)
                Text(
                    if (configured) tr("Karte abziehen, in den Pi stecken und einschalten. Der erste Start dauert 2–5 Minuten (der Pi startet dabei einmal neu). Danach ist er als $hostname.local erreichbar.")
                    else tr("Karte abziehen, in den Pi stecken und einschalten."),
                    style = MaterialTheme.typography.bodySmall
                )
                Button(onClick = onDone) { Text(if (configured) tr("Gerät in PiCommand anlegen") else tr("Schließen")) }
            }
            "error" -> {
                Text("✗ " + (st.error ?: tr("Fehler")), color = Danger)
                OutlinedButton(onClick = onReset) { Text(tr("Zurück")) }
            }
        }
    }
}

@Composable
private fun FCard(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}
