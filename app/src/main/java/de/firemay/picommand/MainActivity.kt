package de.firemay.picommand

import de.firemay.picommand.i18n.tr

import android.net.Uri
import android.os.Bundle
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.monitor.Monitor
import de.firemay.picommand.terminal.TerminalSessions
import de.firemay.picommand.screens.SettingsScreen
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.demo.DemoPi
import de.firemay.picommand.monitor.PiMessages
import de.firemay.picommand.screens.AboutScreen
import de.firemay.picommand.screens.CameraScreen
import de.firemay.picommand.screens.CommandsScreen
import de.firemay.picommand.screens.DashboardScreen
import de.firemay.picommand.screens.DeviceEditScreen
import de.firemay.picommand.screens.DeviceHomeScreen
import de.firemay.picommand.screens.DeviceListScreen
import de.firemay.picommand.screens.FilesScreen
import de.firemay.picommand.screens.GpioScreen
import de.firemay.picommand.screens.InfoScreen
import de.firemay.picommand.screens.PinoutScreen
import de.firemay.picommand.screens.ProcessesScreen
import de.firemay.picommand.screens.ServicesScreen
import de.firemay.picommand.screens.DockerScreen
import de.firemay.picommand.screens.DrivesScreen
import de.firemay.picommand.screens.DoctorScreen
import de.firemay.picommand.screens.BackupScreen
import de.firemay.picommand.screens.AppStoreScreen
import de.firemay.picommand.screens.TailscaleScreen
import de.firemay.picommand.screens.KodiScreen
import de.firemay.picommand.screens.LogsScreen
import de.firemay.picommand.screens.NetworkToolsScreen
import de.firemay.picommand.screens.WebScreen
import de.firemay.picommand.screens.HelpListScreen
import de.firemay.picommand.screens.HelpArticleScreen
import de.firemay.picommand.screens.PiNotifyScreen
import de.firemay.picommand.screens.LedMatrixScreen
import de.firemay.picommand.screens.CronScreen
import de.firemay.picommand.screens.BootConfigScreen
import de.firemay.picommand.screens.HomeAssistantScreen
import de.firemay.picommand.screens.OverviewScreen
import de.firemay.picommand.screens.ScanScreen
import de.firemay.picommand.screens.SensorsScreen
import de.firemay.picommand.screens.TerminalScreen
import de.firemay.picommand.ssh.Scripts
import de.firemay.picommand.ui.PiTheme

class MainActivity : FragmentActivity() {
    private val locked = mutableStateOf(false)
    private var stoppedAt = 0L

    override fun onResume() {
        super.onResume()
        // Meldungen vom Pi beim Öffnen abholen
        if (DeviceStore.devices.value.any { it.ntfyTopic.isNotBlank() }) {
            Thread { kotlinx.coroutines.runBlocking { runCatching { PiMessages.poll(applicationContext) } } }.start()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Monitor.initAll(this)
        TerminalSessions.init(this)
        if (savedInstanceState == null) AppSettings.registerLaunch()
        Monitor.schedule(this)
        locked.value = AppSettings.appLock
        // Nur Debug-Builds (automatische Screenshots): Beispielgeräte anlegen und direkt eine Seite öffnen
        val demoRoute = de.firemay.picommand.demo.Demo.handle(this, intent)
        setContent {
            PiTheme {
                // Die App bleibt unter der Sperre erhalten (Terminal, offene Bildschirme)
                Box(Modifier.fillMaxSize()) {
                    AppNav(demoRoute)
                    if (!locked.value) de.firemay.picommand.ui.SecurityDialogs()
                    if (locked.value) {
                        LockScreen(onUnlock = { promptUnlock() })
                        LaunchedEffect(Unit) { promptUnlock() }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = System.currentTimeMillis()
        de.firemay.picommand.ssh.HostKeyPrompt.uiVisible = false
    }

    override fun onStart() {
        super.onStart()
        de.firemay.picommand.ssh.HostKeyPrompt.uiVisible = true
        // Nach mehr als 30 Sekunden im Hintergrund erneut sperren
        if (AppSettings.appLock && stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > 30_000) {
            locked.value = true
        }
    }

    private fun promptUnlock() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    locked.value = false
                }
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(tr("PiCommand entsperren"))
            .setSubtitle(tr("Fingerabdruck, Gesicht oder Geräte-PIN"))
            .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
            .build()
        runCatching { prompt.authenticate(info) }
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Klicks abfangen, damit nichts darunter bedienbar ist
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painterResource(R.drawable.logo), contentDescription = null,
                modifier = Modifier.size(120.dp).clip(RoundedCornerShape(28.dp))
            )
            Text(tr("PiCommand ist gesperrt"), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 20.dp))
            Button(onClick = onUnlock, modifier = Modifier.padding(top = 20.dp)) {
                Icon(Icons.Filled.Fingerprint, null)
                Text(tr("Entsperren"), Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
fun AppNav(demoRoute: String? = null) {
    val nav = rememberNavController()
    if (demoRoute != null) LaunchedEffect(Unit) { runCatching { nav.navigate(demoRoute) } }
    NavHost(navController = nav, startDestination = "devices") {
        composable("devices") {
            DeviceListScreen(
                onOpen = { nav.navigate("device/$it") },
                onAdd = { nav.navigate("edit/new") },
                onDemo = { DeviceStore.save(DemoPi.device()); nav.navigate("device/${DemoPi.ID}") },
                onEdit = { nav.navigate("edit/$it") },
                onScan = { nav.navigate("scan") },
                onAbout = { nav.navigate("about") },
                onSettings = { nav.navigate("settings") },
                onOverview = { nav.navigate("overview") },
                onHelp = { nav.navigate("help") },
                onFlash = { nav.navigate("flash") },
                onAlerts = { nav.navigate("alerts") }
            )
        }
        composable("alerts") { de.firemay.picommand.screens.AlertLogScreen(onBack = { nav.popBackStack() }) }
        composable("flash") {
            de.firemay.picommand.screens.FlashScreen(
                onBack = { nav.popBackStack() },
                onDeviceCreated = { id -> nav.popBackStack(); nav.navigate("edit/$id") }
            )
        }
        composable(
            "help?device={device}",
            arguments = listOf(navArgument("device") { type = NavType.StringType; defaultValue = "" })
        ) { entry ->
            val dev = entry.arguments?.getString("device").orEmpty()
            HelpListScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate("help/$it?device=$dev") })
        }
        composable(
            "help/{slug}?device={device}",
            arguments = listOf(navArgument("device") { type = NavType.StringType; defaultValue = "" })
        ) { entry ->
            val dev = entry.arguments?.getString("device").orEmpty()
            HelpArticleScreen(
                slug = entry.arguments?.getString("slug").orEmpty(),
                device = DeviceStore.devices.value.firstOrNull { it.id == dev },
                onBack = { nav.popBackStack() },
                onOpenArticle = { nav.navigate("help/$it?device=$dev") },
                onAction = { d, f -> if (f == "edit") nav.navigate("edit/${d.id}") else nav.navigate("device/${d.id}/$f") }
            )
        }
        composable("overview") {
            OverviewScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate("device/$it") })
        }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
        composable("about") { AboutScreen(onBack = { nav.popBackStack() }) }
        composable("scan") {
            ScanScreen(
                onBack = { nav.popBackStack() },
                onAdd = { host, name, port ->
                    nav.navigate("edit/new?host=${Uri.encode(host)}&name=${Uri.encode(name)}&port=$port")
                }
            )
        }
        composable(
            "edit/{id}?host={host}&name={name}&port={port}",
            arguments = listOf(
                navArgument("host") { type = NavType.StringType; defaultValue = "" },
                navArgument("name") { type = NavType.StringType; defaultValue = "" },
                navArgument("port") { type = NavType.StringType; defaultValue = "22" }
            )
        ) { entry ->
            val id = entry.arguments?.getString("id") ?: "new"
            DeviceEditScreen(
                deviceId = id,
                prefillHost = entry.arguments?.getString("host").orEmpty(),
                prefillName = entry.arguments?.getString("name").orEmpty(),
                prefillPort = entry.arguments?.getString("port")?.toIntOrNull() ?: 22,
                onDone = { nav.popBackStack() }
            )
        }
        composable("device/{id}") { entry ->
            WithDevice(nav, entry.arguments?.getString("id")) { d ->
                DeviceHomeScreen(
                    device = d,
                    onBack = { nav.popBackStack() },
                    onOpen = { feature -> nav.navigate("device/${d.id}/$feature") },
                    onEdit = { nav.navigate("edit/${d.id}") },
                    onHelp = { nav.navigate("help?device=${d.id}") }
                )
            }
        }
        composable(
            "device/{id}/{feature}?open={open}",
            arguments = listOf(navArgument("open") { type = NavType.StringType; nullable = true; defaultValue = null })
        ) { entry ->
            val feature = entry.arguments?.getString("feature") ?: ""
            WithDevice(nav, entry.arguments?.getString("id")) { d ->
                val back: () -> Unit = { nav.popBackStack() }
                if (DemoPi.isDemo(d) && feature !in DemoPi.SUPPORTED) HelpArticleScreen(
                    slug = DemoPi.helpSlug(feature), device = d, onBack = back,
                    onOpenArticle = { nav.navigate("help/$it?device=${d.id}") }, onAction = { dev, f -> if (f in DemoPi.SUPPORTED) nav.navigate("device/${dev.id}/$f") },
                    note = tr("Das braucht einen echten Pi. Hier siehst du, was die Funktion kann.")
                )
                else when (feature) {
                    "dashboard" -> DashboardScreen(d, back)
                    "terminal" -> TerminalScreen(d, back)
                    "desktop" -> de.firemay.picommand.screens.DesktopScreen(d, back) { nav.navigate("help/43-desktop?device=${d.id}") }
                    "files" -> FilesScreen(d, back, entry.arguments?.getString("open"))
                    "commands" -> CommandsScreen(d, back)
                    "processes" -> ProcessesScreen(d, back)
                    "services" -> ServicesScreen(d, back)
                    "docker" -> DockerScreen(d, back) { nav.navigate("help/$it?device=${d.id}") }
                    "logs" -> LogsScreen(d, back)
                    "network" -> NetworkToolsScreen(d, back)
                    "drives" -> DrivesScreen(d, back)
                    "doctor" -> DoctorScreen(d, back)
                    "backup" -> BackupScreen(d, back)
                    "appstore" -> AppStoreScreen(d, back)
                    "tailscale" -> TailscaleScreen(d, back)
                    "web" -> WebScreen(d, back)
                    "cron" -> CronScreen(d, back)
                    "bootconfig" -> BootConfigScreen(d, back)
                    "homeassistant" -> HomeAssistantScreen(d, back)
                    "gpio" -> GpioScreen(d, back, onHelp = { nav.navigate("help/$it?device=${d.id}") }, onProjects = { nav.navigate("device/${d.id}/gpioprojects") })
                    "gpioprojects" -> de.firemay.picommand.screens.GpioProjectsScreen(d, back)
                    "samba" -> de.firemay.picommand.screens.SambaScreen(d, back)
                    "firewall" -> de.firemay.picommand.screens.FirewallScreen(d, back)
                    "ai" -> de.firemay.picommand.screens.AiAccessScreen(d, back) { nav.navigate("help/$it?device=${d.id}") }
                    "camera" -> CameraScreen(d, back)
                    "sensors" -> SensorsScreen(d, back) { nav.navigate("device/${d.id}/ledmatrix") }
                    "kodi" -> KodiScreen(d, back) { path -> nav.navigate("device/${d.id}/files?open=" + android.net.Uri.encode(path)) }
                    "info" -> InfoScreen(d, back)
                    "pinout" -> PinoutScreen(back)
                    "notify" -> PiNotifyScreen(d, back)
                    "ledmatrix" -> LedMatrixScreen(d, back) { nav.navigate("help/$it?device=${d.id}") }
                    else -> LaunchedEffect(Unit) { back() }
                }
            }
        }
    }
}

@Composable
private fun WithDevice(nav: NavHostController, id: String?, content: @Composable (Device) -> Unit) {
    val devices by DeviceStore.devices.collectAsState()
    val device = devices.firstOrNull { it.id == id }
    if (device == null) {
        LaunchedEffect(Unit) { nav.popBackStack("devices", inclusive = false) }
    } else {
        content(device)
    }
}
