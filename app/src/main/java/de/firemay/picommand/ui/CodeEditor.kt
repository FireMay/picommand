package de.firemay.picommand.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.i18n.tr
import kotlinx.coroutines.launch

/**
 * Texteditor mit Zeilennummern und Statuszeile (Zeile, Spalte, Auswahl) – ähnlich Notepad++.
 * Tippen auf die Positionsanzeige öffnet „Gehe zu Zeile“.
 */
@Composable
fun CodeEditor(text: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, fontSize: Int = 13) {
    var tfv by remember { mutableStateOf(TextFieldValue(text)) }
    // Text wurde von außen ersetzt (z. B. geladen oder Sicherung wiederhergestellt)
    if (tfv.text != text) {
        val sel = tfv.selection
        tfv = TextFieldValue(text, TextRange(sel.start.coerceAtMost(text.length), sel.end.coerceAtMost(text.length)))
    }
    val vScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var goto by remember { mutableStateOf(false) }
    val lineHeight = (fontSize * 1.45f)
    val style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSize.sp, lineHeight = lineHeight.sp, color = Color.White)
    val lineHeightPx = with(LocalDensity.current) { lineHeight.sp.toPx() }

    val lines = tfv.text.count { it == '\n' } + 1
    val cursor = tfv.selection.start.coerceIn(0, tfv.text.length)
    val line = tfv.text.substring(0, cursor).count { it == '\n' } + 1
    val col = cursor - (tfv.text.lastIndexOf('\n', cursor - 1) + 1) + 1
    val selLen = tfv.selection.length

    Column(modifier) {
        Row(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF0B0C0E)).verticalScroll(vScroll)) {
            // Zeilennummern
            Text(
                (1..lines).joinToString("\n"),
                style = style.copy(color = Color(0xFF6B7280), textAlign = TextAlign.End),
                modifier = Modifier.background(Color(0xFF15171B)).padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                    .widthIn(min = (lines.toString().length * (fontSize * 0.62f) + 4).dp)
            )
            Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                BasicTextField(
                    value = tfv,
                    onValueChange = { v ->
                        val changed = v.text != tfv.text
                        tfv = v
                        if (changed) onChange(v.text)
                    },
                    textStyle = style,
                    cursorBrush = SolidColor(PiGreen),
                    keyboardOptions = KeyboardOptions(autoCorrect = false, capitalization = KeyboardCapitalization.None),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp).widthIn(min = 600.dp).focusRequester(focus)
                )
            }
        }
        HorizontalDivider()
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).clickable { goto = true }
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                tr("Zeile $line, Spalte $col") + (if (selLen > 0) " · " + tr("$selLen markiert") else ""),
                style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f)
            )
            Text(tr("$lines Zeilen · ${tfv.text.length} Zeichen"), style = MaterialTheme.typography.labelMedium, color = Muted)
        }
    }

    if (goto) {
        var target by remember { mutableStateOf(line.toString()) }
        AlertDialog(
            onDismissRequest = { goto = false },
            title = { Text(tr("Gehe zu Zeile")) },
            text = {
                OutlinedTextField(
                    target, { target = it.filter(Char::isDigit).take(7) }, singleLine = true,
                    label = { Text(tr("Zeile (1–$lines)")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = (target.toIntOrNull() ?: 1).coerceIn(1, lines)
                    var pos = 0
                    repeat(n - 1) { pos = tfv.text.indexOf('\n', pos).let { if (it < 0) tfv.text.length else it + 1 } }
                    tfv = tfv.copy(selection = TextRange(pos))
                    goto = false
                    scope.launch {
                        vScroll.animateScrollTo(((n - 3).coerceAtLeast(0) * lineHeightPx).toInt())
                        runCatching { focus.requestFocus() }
                    }
                }) { Text(tr("Springen")) }
            },
            dismissButton = { TextButton(onClick = { goto = false }) { Text(tr("Abbrechen")) } }
        )
    }
}
