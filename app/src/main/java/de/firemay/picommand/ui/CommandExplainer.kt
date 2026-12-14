package de.firemay.picommand.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.firemay.picommand.i18n.I18n
import de.firemay.picommand.i18n.tr
import org.json.JSONObject

/** Erklärt einen Befehl in einfachen Worten – offline, aus einer eingebauten Liste der häufigsten Linux-Befehle. */
object CommandExplainer {
    data class Part(val command: String, val text: String, val details: List<Pair<String, String>>, val sudo: Boolean)
    data class Result(val parts: List<Part>, val operators: List<String>, val warnings: List<Pair<Boolean, String>>) // (gefährlich?, Text)

    private var dict: JSONObject? = null

    private fun load(context: Context): JSONObject =
        dict ?: JSONObject(context.assets.open("commands.json").bufferedReader().use { it.readText() }).also { dict = it }

    /** Einfache Shell-Zerlegung: berücksichtigt Anführungszeichen */
    private fun tokenize(s: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var q: Char? = null
        for (c in s) {
            when {
                q != null -> if (c == q) q = null else cur.append(c)
                c == '\'' || c == '"' -> q = c
                c.isWhitespace() -> if (cur.isNotEmpty()) { out += cur.toString(); cur.clear() }
                else -> cur.append(c)
            }
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    /** Teilt an |, &&, ||, ; – außerhalb von Anführungszeichen */
    private fun segments(line: String): Pair<List<String>, List<String>> {
        val segs = mutableListOf<String>()
        val ops = mutableListOf<String>()
        val cur = StringBuilder()
        var q: Char? = null
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (q != null) { if (c == q) q = null; cur.append(c); i++; continue }
            if (c == '\'' || c == '"') { q = c; cur.append(c); i++; continue }
            val two = if (i + 1 < line.length) line.substring(i, i + 2) else ""
            when {
                two == "&&" || two == "||" -> { segs += cur.toString(); cur.clear(); ops += two; i += 2 }
                c == '|' || c == ';' -> { segs += cur.toString(); cur.clear(); ops += c.toString(); i++ }
                else -> { cur.append(c); i++ }
            }
        }
        segs += cur.toString()
        return segs.map { it.trim() }.filter { it.isNotEmpty() } to ops
    }

    fun explain(context: Context, line: String): Result {
        val d = load(context)
        val lang = if (I18n.current == "en") "en" else "de"
        val (segs, ops) = segments(line)
        val parts = segs.map { seg ->
            var toks = tokenize(seg.replace(Regex("""\s*>>?\s*\S+\s*$"""), "").replace(Regex("""\s*2>&1"""), "").removeSuffix("&").trim())
            toks = toks.dropWhile { Regex("^[A-Za-z_][A-Za-z0-9_]*=.*").matches(it) }
            var sudo = false
            if (toks.firstOrNull() == "sudo") {
                sudo = true
                toks = toks.drop(1)
                while (toks.firstOrNull()?.startsWith("-") == true) toks = toks.drop(if (toks.first() == "-u") 2 else 1)
            }
            val cmd = toks.firstOrNull()?.substringAfterLast('/') ?: ""
            val entry = d.optJSONObject(cmd)
            if (entry == null) {
                Part(cmd, if (cmd.startsWith("./") || toks.firstOrNull()?.startsWith("./") == true) tr("Startet ein Programm oder Skript aus dem aktuellen Ordner.")
                    else tr("Diesen Befehl kenne ich nicht. Mehr dazu: „man $cmd“ oder „$cmd --help“."), emptyList(), sudo)
            } else {
                val flags = entry.optJSONObject("flags") ?: JSONObject()
                val details = mutableListOf<Pair<String, String>>()
                toks.drop(1).forEach { t ->
                    val key = t.substringBefore('=')
                    val f = flags.optJSONObject(t) ?: flags.optJSONObject(key)
                    if (f != null) details += t to f.optString(lang)
                    else if (Regex("^-[A-Za-z]{2,}$").matches(t)) {
                        // zusammengefasste Kurzoptionen wie -la
                        t.drop(1).forEach { ch -> flags.optJSONObject("-$ch")?.let { details += "-$ch" to it.optString(lang) } }
                    }
                }
                Part(cmd, entry.optString(lang), details.distinctBy { it.first }, sudo)
            }
        }
        val opText = ops.map {
            when (it) {
                "|" -> tr("| gibt die Ausgabe an den nächsten Befehl weiter")
                "&&" -> tr("&& – der nächste Befehl läuft nur, wenn der vorige geklappt hat")
                "||" -> tr("|| – der nächste Befehl läuft nur, wenn der vorige fehlgeschlagen ist")
                else -> tr("; – die Befehle laufen nacheinander")
            }
        }.distinct().toMutableList()
        if (Regex("""(^|[^>])>\s*[^>&\s]""").containsMatchIn(line.replace(Regex("""2>&1"""), ""))) opText += tr("> schreibt die Ausgabe in eine Datei und ÜBERSCHREIBT sie")
        if (line.contains(">>")) opText += tr(">> hängt die Ausgabe an eine Datei an")
        if (line.trim().endsWith("&") && !line.trim().endsWith("&&")) opText += tr("& am Ende startet den Befehl im Hintergrund")

        val w = mutableListOf<Pair<Boolean, String>>()
        val l = line.replace(Regex("\\s+"), " ")
        if (Regex("""\brm\s+(-[a-zA-Z]*r[a-zA-Z]*f|-[a-zA-Z]*f[a-zA-Z]*r|-r\s+-f|-f\s+-r)[a-zA-Z]*\s+(/|/\*|~|~/|\*|/home|/etc|/usr|/boot)(\s|$)""").containsMatchIn(l))
            w += true to tr("GEFAHR: Dieser Befehl löscht sehr viel oder sogar das ganze System – ohne Rückfrage und ohne Papierkorb!")
        else if (Regex("""\brm\s+-[a-zA-Z]*r""").containsMatchIn(l)) w += false to tr("Löscht Ordner samt Inhalt endgültig. Pfad genau prüfen.")
        if (Regex("""\bdd\b.*\bof=/dev/""").containsMatchIn(l)) w += true to tr("GEFAHR: Überschreibt ein ganzes Laufwerk. Falsches Ziel = alle Daten weg.")
        if (Regex("""\bmkfs(\.\w+)?\b""").containsMatchIn(l)) w += true to tr("GEFAHR: Formatiert ein Laufwerk – alle Daten darauf gehen verloren.")
        if (Regex("""\bchmod\b.*\b777\b""").containsMatchIn(l)) w += false to tr("777 erlaubt jedem alles. Das ist fast nie nötig und unsicher.")
        if (Regex("""(curl|wget)\b[^|]*\|\s*(sudo\s+)?(ba)?sh\b""").containsMatchIn(l)) w += false to tr("Lädt ein Skript aus dem Internet und führt es sofort aus. Nur bei vertrauenswürdigen Quellen machen.")
        if (l.contains(":(){")) w += true to tr("GEFAHR: Das ist eine „Fork-Bombe“ – sie legt den Pi lahm.")
        if (Regex("""\bcrontab\s+-r\b""").containsMatchIn(l)) w += true to tr("Löscht ALLE zeitgesteuerten Aufgaben dieses Benutzers ohne Rückfrage.")
        if (Regex("""--break-system-packages""").containsMatchIn(l)) w += false to tr("Installiert an der Paketverwaltung vorbei – kann Systemprogramme stören. Besser eine virtuelle Umgebung (venv) nutzen.")
        if (Regex(""">\s*/etc/""").containsMatchIn(l) && !l.contains(">>")) w += false to tr("Überschreibt eine Systemdatei. Vorher besser eine Sicherung anlegen.")
        return Result(parts, opText, w)
    }
}

@Composable
fun CommandExplainDialog(line: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val res = remember(line) { CommandExplainer.explain(context, line) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Was macht dieser Befehl?")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(line, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                res.warnings.forEach { (danger, t) ->
                    Card(colors = CardDefaults.cardColors(containerColor = (if (danger) Danger else Amber).copy(alpha = 0.18f))) {
                        Text((if (danger) "⚠ " else "! ") + t, Modifier.padding(10.dp), color = if (danger) Danger else Amber, fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                res.parts.forEach { p ->
                    Column(Modifier.fillMaxWidth()) {
                        Text(p.command, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        if (p.sudo) Text(tr("Mit sudo: läuft mit Administratorrechten."), style = MaterialTheme.typography.bodySmall, color = Amber)
                        Text(p.text, style = MaterialTheme.typography.bodyMedium)
                        p.details.forEach { (k, v) ->
                            Text("  $k – $v", style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                    }
                }
                res.operators.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Muted) }
                Text(tr("Erklärung aus der eingebauten Befehlsliste – ohne Internet. Nicht jede Option ist erfasst."),
                    style = MaterialTheme.typography.labelSmall, color = Muted)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } }
    )
}
