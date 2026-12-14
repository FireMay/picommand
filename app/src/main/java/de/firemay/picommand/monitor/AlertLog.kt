package de.firemay.picommand.monitor

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Ein Eintrag im Meldungs-Verlauf */
data class AlertEntry(val time: Long, val deviceId: String, val deviceName: String, val kind: String, val title: String, val text: String)

/** Speichert alle Warnungen und Pi-Meldungen (max. 500), damit man auch nachträglich sieht, was passiert ist. */
object AlertLog {
    private const val PREFS = "alert_log"
    private const val KEY = "entries"
    private const val MAX = 500
    private val _entries = MutableStateFlow<List<AlertEntry>>(emptyList())
    val entries: StateFlow<List<AlertEntry>> = _entries
    private var loaded = false

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return
        _entries.value = runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                AlertEntry(o.optLong("t"), o.optString("id"), o.optString("n"), o.optString("k"), o.optString("ti"), o.optString("tx"))
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun add(context: Context, e: AlertEntry) {
        load(context)
        val list = (listOf(e) + _entries.value).take(MAX)
        _entries.value = list
        save(context, list)
    }

    @Synchronized
    fun clear(context: Context, deviceId: String? = null) {
        load(context)
        val list = if (deviceId == null) emptyList() else _entries.value.filterNot { it.deviceId == deviceId }
        _entries.value = list
        save(context, list)
    }

    private fun save(context: Context, list: List<AlertEntry>) {
        val a = JSONArray()
        list.forEach { e ->
            a.put(JSONObject().put("t", e.time).put("id", e.deviceId).put("n", e.deviceName).put("k", e.kind).put("ti", e.title).put("tx", e.text))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, a.toString()).apply()
    }
}
