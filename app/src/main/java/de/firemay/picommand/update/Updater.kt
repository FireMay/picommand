package de.firemay.picommand.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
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

/** Prüft GitHub-Releases auf neuere Builds, lädt die APK und startet die Installation. */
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
                    "Keine Releases gefunden. Ist das GitHub-Repository öffentlich?")
                403 -> throw IllegalStateException("GitHub-Limit erreicht – später erneut versuchen.")
                else -> throw IllegalStateException("GitHub antwortet mit Fehler ${conn.responseCode}")
            }
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = o.optString("tag_name")
            val build = tag.removePrefix("build-").toLongOrNull()
                ?: throw IllegalStateException("Unbekanntes Release-Format: $tag")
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
            if (url.isEmpty()) throw IllegalStateException("Im Release ist keine APK enthalten.")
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

    /** Lädt die APK in den App-Cache. onProgress liefert 0..1 (oder -1, wenn die Größe unbekannt ist). */
    suspend fun download(context: Context, info: UpdateInfo, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "PiCommand-build-${info.build}.apk")
            var url = URL(info.apkUrl)
            var conn: HttpURLConnection
            var redirects = 0
            // GitHub leitet auf einen anderen Host weiter -> Weiterleitungen selbst folgen
            while (true) {
                conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "PiCommand-Updater")
                }
                val code = conn.responseCode
                if (code in 300..399 && redirects < 5) {
                    val loc = conn.getHeaderField("Location") ?: break
                    conn.disconnect()
                    url = URL(url, loc)
                    redirects++
                    continue
                }
                if (code != 200) {
                    conn.disconnect()
                    throw IllegalStateException("Download fehlgeschlagen (HTTP $code)")
                }
                break
            }
            try {
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.size
                conn.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            onProgress(if (total > 0) done.toFloat() / total else -1f)
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            file
        }

    /** Darf die App Installationen anstoßen? (Einstellung „Unbekannte Apps installieren“) */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Öffnet den Android-Installationsdialog für die heruntergeladene APK. */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
