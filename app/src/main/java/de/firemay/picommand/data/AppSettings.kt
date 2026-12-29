package de.firemay.picommand.data

import de.firemay.picommand.BuildConfig
import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** Allgemeine App-Einstellungen (nicht geheim). */
object AppSettings {
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        }
        de.firemay.picommand.i18n.I18n.init(context.applicationContext, language)
    }

    /** "system", "de" oder "en" */
    var language: String
        get() = prefs.getString("language", "system") ?: "system"
        set(v) = prefs.edit().putString("language", v).commit().let { }

    var monitorEnabled: Boolean
        get() = prefs.getBoolean("monitorEnabled", false)
        set(v) = prefs.edit().putBoolean("monitorEnabled", v).apply()

    /** Prüfintervall in Minuten (mind. 15, Vorgabe von Android) */
    var intervalMin: Int
        get() = prefs.getInt("intervalMin", 15)
        set(v) = prefs.edit().putInt("intervalMin", v.coerceAtLeast(15)).apply()

    var tempLimit: Int
        get() = prefs.getInt("tempLimit", 75)
        set(v) = prefs.edit().putInt("tempLimit", v).apply()

    var diskLimit: Int
        get() = prefs.getInt("diskLimit", 90)
        set(v) = prefs.edit().putInt("diskLimit", v).apply()

    var notifyBackOnline: Boolean
        get() = prefs.getBoolean("notifyBackOnline", true)
        set(v) = prefs.edit().putBoolean("notifyBackOnline", v).apply()

    var autoUpdateCheck: Boolean
        get() = !BuildConfig.PLAY && prefs.getBoolean("autoUpdateCheck", false)
        set(v) = prefs.edit().putBoolean("autoUpdateCheck", v).apply()

    /** Desktop-Modus: Finger bewegt den Mauszeiger (true) oder tippt direkt auf die Stelle */
    var desktopTouchpad: Boolean
        get() = prefs.getBoolean("desktopTouchpad", true)
        set(v) = prefs.edit().putBoolean("desktopTouchpad", v).apply()

    var lastUpdateCheck: Long
        get() = prefs.getLong("lastUpdateCheck", 0L)
        set(v) = prefs.edit().putLong("lastUpdateCheck", v).apply()

    var lastStartUpdateCheck: Long
        get() = prefs.getLong("lastStartUpdateCheck", 0L)
        set(v) = prefs.edit().putLong("lastStartUpdateCheck", v).apply()

    var skippedBuild: Long
        get() = prefs.getLong("skippedBuild", 0L)
        set(v) = prefs.edit().putLong("skippedBuild", v).apply()

    var notifiedBuild: Long
        get() = prefs.getLong("notifiedBuild", 0L)
        set(v) = prefs.edit().putLong("notifiedBuild", v).apply()

    /** Anzahl App-Starts und erster Start – für den dezenten Spendenhinweis */
    var launchCount: Int
        get() = prefs.getInt("launchCount", 0)
        set(v) = prefs.edit().putInt("launchCount", v).apply()

    var firstLaunch: Long
        get() = prefs.getLong("firstLaunch", 0L)
        set(v) = prefs.edit().putLong("firstLaunch", v).apply()

    /** Ab welchem Start der Hinweis (wieder) erscheint; -1 = nie wieder */
    var donateHintAt: Int
        get() = prefs.getInt("donateHintAt", 15)
        set(v) = prefs.edit().putInt("donateHintAt", v).apply()

    fun registerLaunch() {
        // Update-Suche: bei Neuinstallation aus (Opt-in), bestehende Installationen behalten sie
        if (!prefs.contains("autoUpdateCheck")) {
            val existing = launchCount > 0
            prefs.edit().putBoolean("autoUpdateCheck", existing).putBoolean("updatePromptPending", !existing).apply()
        }
        if (firstLaunch == 0L) firstLaunch = System.currentTimeMillis()
        launchCount = launchCount + 1
    }

    /** „Nicht mehr zeigen“ – Karte und Zeile im Update-Fenster bleiben dann aus */
    private var donateOff: Boolean
        get() = prefs.getBoolean("donateOff", false)
        set(v) = prefs.edit().putBoolean("donateOff", v).apply()

    /** Wann zuletzt auf „Kaffee spendieren“ getippt wurde (0 = nie) */
    private var donatedAt: Long
        get() = prefs.getLong("donatedAt", 0L)
        set(v) = prefs.edit().putLong("donatedAt", v).apply()

    /** Nach einem Tipp auf „Kaffee spendieren“ ist ein halbes Jahr Ruhe, danach wird noch genau einmal gefragt */
    fun donateOpened() {
        if (donatedAt > 0) donateOff = true else donatedAt = System.currentTimeMillis()
        donateHintAt = -1
    }

    fun donateLater() {
        if (donatedAt > 0) donateOff = true else donateHintAt = launchCount + 40
    }

    fun donateNever() {
        donateOff = true
        donateHintAt = -1
    }

    /** Dezente Zeile unter „Was ist neu“ */
    val donateLine: Boolean get() = !donateOff && donateHintAt >= 0

    fun shouldShowDonateHint(): Boolean {
        if (donateOff) return false
        if (donatedAt > 0) return System.currentTimeMillis() - donatedAt > 182 * 86_400_000L
        val at = donateHintAt
        if (at < 0) return false
        val days = (System.currentTimeMillis() - firstLaunch) / 86_400_000L
        return launchCount >= at && days >= 5
    }

    /** Einmalige Frage, ob nach Updates gesucht werden soll */
    var updatePromptPending: Boolean
        get() = !BuildConfig.PLAY && prefs.getBoolean("updatePromptPending", false)
        set(v) = prefs.edit().putBoolean("updatePromptPending", v).apply()

    /** ntfy-Server für Meldungen vom Pi */
    var ntfyServer: String
        get() = prefs.getString("ntfyServer", "https://ntfy.sh") ?: "https://ntfy.sh"
        set(v) = prefs.edit().putString("ntfyServer", v.trim().trimEnd('/')).apply()

    fun ntfySince(deviceId: String): String? = prefs.getString("ntfySince_$deviceId", null)
    fun setNtfySince(deviceId: String, v: String) = prefs.edit().putString("ntfySince_$deviceId", v).apply()

    /** Externe Steuerung (Tasker & Co.) */
    var externalControl: Boolean
        get() = prefs.getBoolean("externalControl", false)
        set(v) = prefs.edit().putBoolean("externalControl", v).apply()

    /** Geheimer Schlüssel, der in jedem Tasker-Auftrag steckt */
    val externalSecret: String
        get() {
            prefs.getString("externalSecret", null)?.let { return it }
            val rnd = java.security.SecureRandom()
            val s = (1..32).map { "abcdefghijklmnopqrstuvwxyz0123456789"[rnd.nextInt(36)] }.joinToString("")
            prefs.edit().putString("externalSecret", s).apply()
            return s
        }

    fun resetExternalSecret() = prefs.edit().remove("externalSecret").apply()

    var shareFolder: String
        get() = prefs.getString("shareFolder", "~/Downloads") ?: "~/Downloads"
        set(v) = prefs.edit().putString("shareFolder", v).apply()

    var appLock: Boolean
        get() = prefs.getBoolean("appLock", false)
        set(v) = prefs.edit().putBoolean("appLock", v).apply()
}

/** Zuletzt gemessener Zustand eines Geräts (für Widget, Liste und Benachrichtigungen). */
data class DeviceStatus(
    val online: Boolean,
    val temp: Double? = null,
    val cpu: Int? = null,
    val disk: Int? = null,
    val throttled: Long = 0,
    val mem: Int? = null,
    val uptime: Long? = null,
    val error: String? = null,
    val time: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("online", online)
        temp?.let { put("temp", it) }
        cpu?.let { put("cpu", it) }
        disk?.let { put("disk", it) }
        mem?.let { put("mem", it) }
        uptime?.let { put("uptime", it) }
        put("throttled", throttled)
        error?.let { put("error", it) }
        put("time", time)
    }

    companion object {
        fun fromJson(o: JSONObject) = DeviceStatus(
            online = o.optBoolean("online"),
            temp = if (o.has("temp")) o.optDouble("temp") else null,
            cpu = if (o.has("cpu")) o.optInt("cpu") else null,
            disk = if (o.has("disk")) o.optInt("disk") else null,
            mem = if (o.has("mem")) o.optInt("mem") else null,
            uptime = if (o.has("uptime")) o.optLong("uptime") else null,
            throttled = o.optLong("throttled"),
            error = if (o.has("error")) o.optString("error") else null,
            time = o.optLong("time")
        )
    }
}

object StatusStore {
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences("status", Context.MODE_PRIVATE)
        }
    }

    fun get(id: String): DeviceStatus? = prefs.getString(id, null)?.let {
        runCatching { DeviceStatus.fromJson(JSONObject(it)) }.getOrNull()
    }

    fun put(id: String, status: DeviceStatus) {
        prefs.edit().putString(id, status.toJson().toString()).apply()
    }
}
