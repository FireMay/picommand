package de.firemay.picommand.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

val Raspberry = Color(0xFFE5245E)
val PiGreen = Color(0xFF6CC24A)
val Amber = Color(0xFFFFB300)
val Danger = Color(0xFFFF5252)
val Muted = Color(0xFF9AA0A6)

private val scheme = darkColorScheme(
    primary = Raspberry,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF5C0F27),
    onPrimaryContainer = Color(0xFFFFD9E0),
    secondary = PiGreen,
    onSecondary = Color(0xFF0B2000),
    secondaryContainer = Color(0xFF1F3A12),
    onSecondaryContainer = Color(0xFFCDEFB8),
    background = Color(0xFF101114),
    onBackground = Color(0xFFE6E6E9),
    surface = Color(0xFF16181C),
    onSurface = Color(0xFFE6E6E9),
    surfaceVariant = Color(0xFF22252B),
    onSurfaceVariant = Color(0xFFC3C6CC),
    surfaceContainer = Color(0xFF1B1D22),
    surfaceContainerHigh = Color(0xFF22252B),
    outline = Color(0xFF3A3E46),
    error = Danger
)

@Composable
fun PiTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme) {
        // Ab Android 15 zeichnen Apps immer hinter Statusleiste, Navigationsleiste und Tastatur.
        // Der Rand hier sorgt dafür, dass trotzdem nichts verdeckt wird.
        if (Build.VERSION.SDK_INT >= 35) Box(Modifier.fillMaxSize().background(scheme.background).safeDrawingPadding()) { content() }
        else content()
    }
}
