package de.firemay.picommand.i18n

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/**
 * Einfache Übersetzung: Deutsch ist die Quellsprache im Code, andere Sprachen liegen als
 * JSON in assets/lang/<code>.json ("deutscher Text" -> "Übersetzung").
 * Platzhalter {} stehen für eingesetzte Werte, {1} {2} … erlauben eine andere Reihenfolge.
 * Neue Sprache = neue JSON-Datei + Eintrag in [LANGUAGES].
 */
object I18n {
    /** code -> Anzeigename */
    val LANGUAGES = linkedMapOf("de" to "Deutsch", "en" to "English")

    @Volatile private var lang: String? = null
    @Volatile private var exact: Map<String, String> = emptyMap()
    @Volatile private var patterns: List<Pair<Regex, String>> = emptyList()
    private val cache = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 800
    }

    val current: String get() = lang ?: systemLanguage()

    fun systemLanguage(): String = if (Locale.getDefault().language == "de") "de" else "en"

    /** setting: "system", "de" oder "en" */
    fun init(context: Context, setting: String) {
        val l = if (setting == "system" || setting !in LANGUAGES) systemLanguage() else setting
        if (l == lang && (l == "de" || exact.isNotEmpty())) return
        synchronized(cache) { cache.clear() }
        if (l == "de") {
            exact = emptyMap(); patterns = emptyList(); lang = l
            return
        }
        val ex = HashMap<String, String>()
        val pt = ArrayList<Pair<Regex, String>>()
        runCatching {
            val json = context.assets.open("lang/$l.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val o = JSONObject(json)
            for (k in o.keys()) {
                val v = o.optString(k)
                if (v.isEmpty()) continue
                if (k.contains("{}")) {
                    val rx = k.split("{}").joinToString("(.*?)") { Regex.escape(it) }
                    pt += Regex("^$rx$", RegexOption.DOT_MATCHES_ALL) to v
                } else ex[k] = v
            }
        }
        // Genauere Muster (mehr fester Text) zuerst
        pt.sortByDescending { it.first.pattern.length }
        exact = ex; patterns = pt; lang = l
    }

    fun tr(s: String): String {
        if (lang == null) lang = systemLanguage()
        if (lang == "de" || s.isEmpty()) return s
        exact[s]?.let { return it }
        if (patterns.isEmpty()) return s
        synchronized(cache) { cache[s] }?.let { return it }
        var result = s
        for ((rx, v) in patterns) {
            val m = rx.matchEntire(s) ?: continue
            val groups = m.groupValues.drop(1)
            var out = v
            groups.forEachIndexed { i, g -> out = out.replace("{${i + 1}}", g) }
            val sb = StringBuilder()
            var gi = 0
            var idx = 0
            while (true) {
                val p = out.indexOf("{}", idx)
                if (p < 0) { sb.append(out, idx, out.length); break }
                sb.append(out, idx, p).append(groups.getOrElse(gi++) { "" })
                idx = p + 2
            }
            result = sb.toString()
            break
        }
        synchronized(cache) { cache[s] = result }
        return result
    }
}

/** Übersetzt einen deutschen Anzeigetext in die eingestellte Sprache. */
fun tr(s: String): String = I18n.tr(s)
