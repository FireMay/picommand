package de.firemay.picommand.screens

import android.content.Context
import de.firemay.picommand.BuildConfig
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.i18n.I18n
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.PiScaffold

/** Eingebaute Anleitungen (Markdown-Dateien in assets/help/<sprache>), funktionieren offline. */
object Help {
    private fun folder() = if (I18n.current == "de") "help/de" else "help/en"

    fun list(ctx: Context): List<Pair<String, String>> {
        val f = folder()
        return (ctx.assets.list(f) ?: emptyArray()).filter { it.endsWith(".md") }.sorted().map { name ->
            val slug = name.removeSuffix(".md")
            slug to (load(ctx, slug).lineSequence().firstOrNull { it.startsWith("# ") }?.removePrefix("# ") ?: slug)
        }
    }

    fun load(ctx: Context, slug: String): String =
        runCatching { ctx.assets.open("${folder()}/$slug.md").bufferedReader(Charsets.UTF_8).use { it.readText() } }
            .getOrDefault("# ?\n" + tr("Anleitung nicht gefunden."))
            .let { if (BuildConfig.PLAY) withoutAppUpdates(it) else it }

    /** Die eigene Update-Suche gibt es in der Play-Store-Fassung nicht, also auch nicht in der Anleitung */
    private fun withoutAppUpdates(text: String) = text.replace(Regex("(?ms)^## App[- ][Uu]pdates\\n.*?(?=^## )"), "")
}

@Composable
fun HelpListScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val items = remember { Help.list(ctx) }
    PiScaffold(title = tr("Hilfe & Anleitungen"), subtitle = tr("Funktioniert auch ohne Internet"), onBack = onBack) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            items(items, key = { it.first }) { (slug, title) ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(slug) }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.MenuBook, null, tint = MaterialTheme.colorScheme.primary)
                    Text(title, Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
                    Icon(Icons.Filled.ChevronRight, null, tint = Muted)
                }
                HorizontalDivider()
            }
        }
    }
}

/** Ein Block der vereinfachten Markdown-Darstellung */
private sealed class MdBlock {
    data class H2(val text: String) : MdBlock()
    data class Para(val text: String) : MdBlock()
    data class Bullet(val text: String, val marker: String) : MdBlock()
    data class Code(val text: String) : MdBlock()
}

private fun parse(md: String): Pair<String, List<MdBlock>> {
    var title = ""
    val blocks = mutableListOf<MdBlock>()
    val lines = md.lines()
    var i = 0
    val para = StringBuilder()
    fun flush() {
        if (para.isNotBlank()) blocks += MdBlock.Para(para.toString().trim())
        para.clear()
    }
    while (i < lines.size) {
        val l = lines[i]
        when {
            l.startsWith("```") -> {
                flush()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].startsWith("```")) { code.appendLine(lines[i]); i++ }
                blocks += MdBlock.Code(code.toString().trimEnd())
            }
            l.startsWith("# ") -> { flush(); title = l.removePrefix("# ") }
            l.startsWith("## ") -> { flush(); blocks += MdBlock.H2(l.removePrefix("## ")) }
            l.startsWith("- ") -> { flush(); blocks += MdBlock.Bullet(l.removePrefix("- "), "•") }
            Regex("^\\d+\\. ").containsMatchIn(l) -> {
                flush(); blocks += MdBlock.Bullet(l.substringAfter(". "), l.substringBefore(". ") + ".")
            }
            l.isBlank() -> flush()
            else -> para.append(l).append(' ')
        }
        i++
    }
    flush()
    return title to blocks
}

/** **fett**, `code` und [Text](ziel) */
private fun inline(text: String, link: Color, codeBg: Color): AnnotatedString = buildAnnotatedString {
    val rx = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`|\\[([^\\]]+)]\\(([^)]+)\\)")
    var pos = 0
    for (m in rx.findAll(text)) {
        append(text.substring(pos, m.range.first))
        when {
            m.groupValues[1].isNotEmpty() -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold)); append(m.groupValues[1]); pop()
            }
            m.groupValues[2].isNotEmpty() -> {
                pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)); append(m.groupValues[2]); pop()
            }
            else -> {
                pushStringAnnotation("link", m.groupValues[4])
                pushStyle(SpanStyle(color = link, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline))
                append(m.groupValues[3]); pop(); pop()
            }
        }
        pos = m.range.last + 1
    }
    append(text.substring(pos))
}

/**
 * Zeigt eine Anleitung. Links: action:<funktion> öffnet die Funktion (bei mehreren Geräten mit Auswahl),
 * help:<slug> eine andere Anleitung, http(s) den Browser.
 */
@Composable
fun HelpArticleScreen(
    slug: String,
    device: Device?,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onAction: (Device, String) -> Unit,
    /** Hinweis über dem Artikel (Demomodus) */
    note: String? = null
) {
    val ctx = LocalContext.current
    val (title, blocks) = remember(slug) { parse(Help.load(ctx, slug)) }
    var pick by remember { mutableStateOf<String?>(null) }
    val primary = MaterialTheme.colorScheme.primary
    val codeBg = Color(0xFF0B0C0E)
    val body = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onBackground, lineHeight = 24.sp)

    fun handle(target: String) {
        when {
            target.startsWith("help:") -> onOpenArticle(target.removePrefix("help:"))
            target.startsWith("action:") -> {
                val feature = target.removePrefix("action:")
                val all = DeviceStore.devices.value
                when {
                    device != null -> onAction(device, feature)
                    all.size == 1 -> onAction(all[0], feature)
                    all.isEmpty() -> android.widget.Toast.makeText(ctx, tr("Lege zuerst ein Gerät an."), android.widget.Toast.LENGTH_SHORT).show()
                    else -> pick = feature
                }
            }
            target.startsWith("http") -> runCatching {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    PiScaffold(title = title, subtitle = tr("Anleitung"), onBack = onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            note?.let { de.firemay.picommand.ui.DemoNote(it) }
            blocks.forEach { b ->
                when (b) {
                    is MdBlock.H2 -> Text(b.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp))
                    is MdBlock.Para -> LinkText(inline(b.text, primary, codeBg), body) { handle(it) }
                    is MdBlock.Bullet -> Row {
                        Text(b.marker, style = body, modifier = Modifier.width(26.dp), color = primary)
                        LinkText(inline(b.text, primary, codeBg), body, Modifier.weight(1f)) { handle(it) }
                    }
                    is MdBlock.Code -> SelectionContainer {
                        Text(
                            b.text, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color(0xFFD7FFD0),
                            modifier = Modifier.fillMaxWidth().background(codeBg, RoundedCornerShape(8.dp))
                                .horizontalScroll(rememberScrollState()).padding(12.dp)
                        )
                    }
                }
            }
            Text("", Modifier.padding(bottom = 24.dp))
        }
    }

    pick?.let { feature ->
        AlertDialog(
            onDismissRequest = { pick = null },
            title = { Text(tr("Gerät wählen")) },
            text = {
                Column {
                    DeviceStore.devices.value.forEach { d ->
                        Text(d.displayName, Modifier.fillMaxWidth().clickable { pick = null; onAction(d, feature) }.padding(vertical = 12.dp))
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pick = null }) { Text(tr("Abbrechen")) } }
        )
    }
}

@Composable
private fun LinkText(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier, onLink: (String) -> Unit) {
    if (text.getStringAnnotations("link", 0, text.length).isEmpty()) {
        Text(text, style = style, modifier = modifier)
    } else {
        ClickableText(text, style = style, modifier = modifier) { off ->
            text.getStringAnnotations("link", off, off).firstOrNull()?.let { onLink(it.item) }
        }
    }
}
