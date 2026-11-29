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
    private const val API = "https://api.github.com/repos/FireMay/picommand/releases/latest"

    fun currentBuild(context: Context): Long =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode }.getOrDefault(0L)

    fun currentVersionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    /** Liefert das neueste Release (unabhängig davon, ob es neuer ist). */
    suspend fun latest(): UpdateInfo = withContext(Dispatchers.IO) {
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
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = o.optString("tag_name")
            val build = tag.removePrefix("build-").toLongOrNull()
                ?: throw IllegalStateException(tr("Unbekanntes Release-Format: $tag"))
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
            UpdateInfo(
                build = build,
                title = o.optString("name", tag),
                notes = o.optString("body").trim(),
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
        val info = latest()
        return if (info.build > currentBuild(context)) info else null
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
