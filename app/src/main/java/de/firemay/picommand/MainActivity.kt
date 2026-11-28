package de.firemay.picommand

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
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
import de.firemay.picommand.screens.ScanScreen
import de.firemay.picommand.screens.SensorsScreen
import de.firemay.picommand.screens.TerminalScreen
import de.firemay.picommand.ssh.Scripts
import de.firemay.picommand.ui.PiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DeviceStore.init(this)
        Scripts.init(this)
        setContent {
            PiTheme {
                AppNav()
            }
        }
    }
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "devices") {
        composable("devices") {
            DeviceListScreen(
                onOpen = { nav.navigate("device/$it") },
                onAdd = { nav.navigate("edit/new") },
                onEdit = { nav.navigate("edit/$it") },
                onScan = { nav.navigate("scan") },
                onAbout = { nav.navigate("about") }
            )
        }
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
                    onEdit = { nav.navigate("edit/${d.id}") }
                )
            }
        }
        composable("device/{id}/{feature}") { entry ->
            val feature = entry.arguments?.getString("feature") ?: ""
            WithDevice(nav, entry.arguments?.getString("id")) { d ->
                val back: () -> Unit = { nav.popBackStack() }
                when (feature) {
                    "dashboard" -> DashboardScreen(d, back)
                    "terminal" -> TerminalScreen(d, back)
                    "files" -> FilesScreen(d, back)
                    "commands" -> CommandsScreen(d, back)
                    "processes" -> ProcessesScreen(d, back)
                    "gpio" -> GpioScreen(d, back)
                    "camera" -> CameraScreen(d, back)
                    "sensors" -> SensorsScreen(d, back)
                    "info" -> InfoScreen(d, back)
                    "pinout" -> PinoutScreen(back)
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
