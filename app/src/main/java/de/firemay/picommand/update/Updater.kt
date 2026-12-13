package de.firemay.picommand.update

import de.firemay.picommand.i18n.tr

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val build: Long,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val size: Long,
    val pageUrl: String
)

/** Prüft GitHub-Releases auf neuere Builds und öffnet den Download. */
object Updater {
    private const val API = "https://api.github.com/repos/FireMay/picommand/releases?per_page=20"

    fun currentBuild(context: Context): Long =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode }.getOrDefault(0L)

    fun currentVersionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    /**
     * Holt den Abschnitt in der App-Sprache aus den Release-Notizen ("## Deutsch" / "## English").
     * Ältere Releases ohne Abschnitte werden unverändert (ohne die Build-Zeile) übernommen.
     */
    fun localizedNotes(body: String): String {
        val lines = body.lines().filterNot { it.startsWith("Build ") && it.contains(" · ") }
        val wanted = if (de.firemay.picommand.i18n.I18n.current == "en") "## English" else "## Deutsch"
        val start = lines.indexOfFirst { it.trim() == wanted }
        if (start < 0) return lines.joinToString("\n").trim()
        val end = (start + 1 until lines.size).firstOrNull { lines[it].startsWith("## ") } ?: lines.size
        return lines.subList(start + 1, end).joinToString("\n").trim()
    }

    /** Liefert das neueste Release. Die Notizen enthalten alle Änderungen seit [sinceBuild] (falls angegeben). */
    suspend fun latest(sinceBuild: Long = 0): UpdateInfo = withContext(Dispatchers.IO) {
        val conn = (URL(API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "PiCommand-Updater")
        }
        try {
            when (conn.responseCode) {
                200 -> {}
                404 -> throw IllegalStateException(
                    tr("Keine Releases gefunden. Ist das GitHub-Repository öffentlich?"))
                403 -> throw IllegalStateException(tr("GitHub-Limit erreicht – später erneut versuchen."))
                else -> throw IllegalStateException(tr("GitHub antwortet mit Fehler ${conn.responseCode}"))
            }
            val arr = org.json.JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            val releases = (0 until arr.length()).map { arr.getJSONObject(it) }
                .filter { !it.optBoolean("draft") && !it.optBoolean("prerelease") }
                .mapNotNull { o -> o.optString("tag_name").removePrefix("build-").toLongOrNull()?.let { it to o } }
                .sortedByDescending { it.first }
            val (build, o) = releases.firstOrNull() ?: throw IllegalStateException(tr("Keine Releases gefunden."))
            val tag = o.optString("tag_name")
            val assets = o.optJSONArray("assets")
            var url = ""
            var size = 0L
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) {
                        url = a.optString("browser_download_url")
                        size = a.optLong("size")
                        break
                    }
                }
            }
            if (url.isEmpty()) throw IllegalStateException(tr("Im Release ist keine APK enthalten."))
            // Alle übersprungenen Versionen zusammenfassen, neueste zuerst
            val newer = releases.filter { it.first > sinceBuild }.take(10)
            val notes = if (sinceBuild > 0 && newer.size > 1)
                newer.joinToString("\n\n") { (_, r) ->
                    r.optString("name").removePrefix("PiCommand ").ifBlank { r.optString("tag_name") } + ":\n" + localizedNotes(r.optString("body"))
                }
            else localizedNotes(o.optString("body"))
            UpdateInfo(
                build = build,
                title = o.optString("name", tag),
                notes = notes.trim(),
                apkUrl = url,
                size = size,
                pageUrl = o.optString("html_url")
            )
        } finally {
            conn.disconnect()
        }
    }

    /** Neueres Release oder null, wenn die App aktuell ist. */
    suspend fun checkForUpdate(context: Context): UpdateInfo? {
        val cur = currentBuild(context)
        val info = latest(cur)
        return if (info.build > cur) info else null
    }

    /**
     * Öffnet den APK-Download im Browser. Der Browser lädt die Datei und startet die Installation.
     * So braucht PiCommand selbst keine Installations-Berechtigung – das vermeidet
     * Fehlalarme von Google Play Protect.
     */
    fun openDownload(context: Context, info: UpdateInfo) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.apkUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.pageUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
