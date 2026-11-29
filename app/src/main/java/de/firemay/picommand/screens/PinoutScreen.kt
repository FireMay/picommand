package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold

@Composable
fun PinoutScreen(onBack: () -> Unit) {
    PiScaffold(title = "Pinout", subtitle = tr("40-Pin-Header (Pi 2 bis Pi 5, Zero)"), onBack = onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                tr("Draufsicht, USB-Anschlüsse zeigen nach unten. Pin 1 ist der eckige Lötpunkt."),
                color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            Column(
                Modifier
                    .background(Color(0xFF0F3D22), RoundedCornerShape(10.dp))
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                headerPins.chunked(2).forEach { pair ->
                    val left = pair[0]
                    val right = pair[1]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PinLabel(left, alignEnd = true, modifier = Modifier.width(130.dp))
                        PinDot(left, square = left.physical == 1)
                        Spacer(Modifier.width(6.dp))
                        PinDot(right, square = false)
                        PinLabel(right, alignEnd = false, modifier = Modifier.width(130.dp))
                    }
                }
            }
            Spacer(Modifier.size(16.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PinKind.values().forEach { k ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(14.dp).background(k.color, CircleShape))
                        Text(k.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            Text(
                tr("GPIO-Pins vertragen nur 3,3 V – niemals 5 V direkt anlegen. Maximal ca. 16 mA pro Pin."),
                color = Color(0xFFFFB300), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
    }
}

@Composable
private fun PinDot(pin: HeaderPin, square: Boolean) {
    val shape = if (square) RoundedCornerShape(3.dp) else CircleShape
    Box(
        Modifier
            .size(28.dp)
            .background(pin.kind.color, shape)
            .border(1.dp, Color(0x55FFFFFF), shape),
        contentAlignment = Alignment.Center
    ) {
        Text(pin.physical.toString(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
private fun PinLabel(pin: HeaderPin, alignEnd: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(horizontal = 6.dp),
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start
    ) {
        Text(pin.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        if (pin.alt.isNotEmpty()) {
            Text(pin.alt, fontSize = 9.sp, color = Color(0xFFB0BEC5), maxLines = 1)
        }
    }
}
