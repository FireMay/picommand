package de.firemay.picommand.ui

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Macht aus dem Inhalt eines unsichtbaren Eingabefelds einzelne Tastendrücke: verglichen wird immer mit dem zuletzt
 * gemeldeten Stand. Das Feld wird bewusst nicht nach jedem Zeichen geleert – beim schnellen Tippen meldet die Tastatur
 * das nächste Zeichen sonst noch mit dem alten Inhalt, und Buchstaben kämen doppelt an.
 */
class KeyStream {
    class Edit(val deletes: Int, val insert: String)

    var text = FILL
        private set
    /** Inhalt vor dem letzten Leeren: Ein Zeichen kann noch darauf aufbauen */
    private var before: String? = null

    val needsReset get() = text.length < MIN || text.length > MAX

    fun reset() {
        if (text == FILL) return
        before = text
        text = FILL
    }

    fun update(new: String): Edit {
        val edit = listOfNotNull(diff(text, new), before?.let { diff(it, new) }).minBy { it.deletes + it.insert.length }
        before = null
        text = new
        return edit
    }

    private fun diff(old: String, new: String): Edit {
        val same = old.commonPrefixWith(new).length
        return Edit(old.length - same, new.substring(same))
    }

    companion object {
        /** Füllung, damit die Rücktaste immer etwas zu löschen hat. Kurze „Wörter“, falls die Tastatur wortweise löscht. */
        val FILL = "x ".repeat(20)
        private const val MIN = 12
        private const val MAX = 400
    }
}

/** Unsichtbares Eingabefeld: jede Taste geht sofort weiter */
@Composable
fun KeyStreamField(modifier: Modifier, onDelete: () -> Unit, onText: (String) -> Unit, onEnter: () -> Unit) {
    val stream = remember { KeyStream() }
    fun filled() = TextFieldValue(stream.text, TextRange(stream.text.length))
    var field by remember { mutableStateOf(filled()) }
    // In einer Tipp-Pause aufräumen, damit das Feld klein bleibt
    LaunchedEffect(field.text) {
        if (stream.text != KeyStream.FILL) { delay(1500); stream.reset(); field = filled() }
    }
    BasicTextField(
        value = field,
        onValueChange = { v ->
            val e = stream.update(v.text)
            repeat(e.deletes) { onDelete() }
            if (e.insert.isNotEmpty()) onText(e.insert)
            if (stream.needsReset) { stream.reset(); field = filled() }
            else field = v.copy(selection = TextRange(v.text.length))
        },
        singleLine = true,
        textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
        cursorBrush = SolidColor(Color.Transparent),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password, autoCorrect = false,
            capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Send
        ),
        keyboardActions = KeyboardActions(onSend = { onEnter() }, onDone = { onEnter() }),
        modifier = modifier
    )
}
