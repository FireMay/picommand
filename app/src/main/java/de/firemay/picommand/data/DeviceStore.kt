package de.firemay.picommand.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/** Speichert Geräte (inkl. Passwörter/Schlüssel) verschlüsselt auf dem Handy. */
object DeviceStore {
    private const val KEY = "devices"
    private lateinit var prefs: SharedPreferences
    private val _devices = MutableStateFlow<List<Device>>(emptyList())
    val devices: StateFlow<List<Device>> = _devices

    fun init(context: Context) {
        de.firemay.picommand.demo.Demo.init(context)
        if (::prefs.isInitialized) return
        val app = context.applicationContext
        val plain = app.getSharedPreferences("devices_plain", Context.MODE_PRIVATE)
        // Der Schlüsselspeicher ist direkt nach dem Start manchmal kurz nicht bereit -> ein zweiter Versuch
        val enc = runCatching { openSecure(app) }.recoverCatching { Thread.sleep(300); openSecure(app) }.getOrNull()
        prefs = enc ?: plain
        _secure.value = enc != null
        if (enc != null) {
            _devices.value = load(enc)
            // Ältere Versionen haben im Notfall unverschlüsselt gespeichert: übernehmen und dort löschen
            val old = load(plain)
            if (old.isNotEmpty()) {
                val known = _devices.value.map { it.id }.toSet()
                persist(_devices.value + old.filterNot { it.id in known }, now = true)
            }
            if (plain.contains(KEY)) plain.edit().clear().commit()
        } else {
            _devices.value = load(plain)
            // Zugangsdaten bleiben nur im Arbeitsspeicher
            if (_devices.value.isNotEmpty()) persist(_devices.value, now = true)
        }
    }

    private val _secure = MutableStateFlow(true)
    /** false = verschlüsselter Speicher nicht verfügbar, Zugangsdaten werden dann nicht gespeichert */
    val secure: StateFlow<Boolean> = _secure

    private fun openSecure(app: Context): SharedPreferences = EncryptedSharedPreferences.create(
        "devices_secure",
        MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
        app,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    /** Verwirft den nicht mehr lesbaren Speicher und legt ihn neu an. Aktuell geladene Geräte bleiben erhalten. */
    fun recreateSecureStorage(context: Context): Boolean {
        val app = context.applicationContext
        val enc = runCatching {
            app.deleteSharedPreferences("devices_secure")
            openSecure(app)
        }.recoverCatching {
            app.deleteSharedPreferences("devices_secure")
            java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("_androidx_security_master_key_")
            openSecure(app)
        }.getOrNull() ?: return false
        prefs = enc
        _secure.value = true
        persist(_devices.value, now = true)
        app.getSharedPreferences("devices_plain", Context.MODE_PRIVATE).edit().clear().commit()
        return true
    }

    private fun withoutSecrets(d: Device) = d.copy(password = "", privateKey = "", keyPassphrase = "", kodiPassword = "", ntfyTopic = "")

    private fun load(from: SharedPreferences): List<Device> = try {
        val arr = JSONArray(from.getString(KEY, "[]") ?: "[]")
        (0 until arr.length()).map { Device.fromJson(arr.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    private fun persist(list: List<Device>, now: Boolean = false) {
        _devices.value = list
        val store = if (_secure.value) list else list.map { withoutSecrets(it) }
        val arr = JSONArray().apply { store.forEach { put(it.toJson()) } }
        val e = prefs.edit().putString(KEY, arr.toString())
        if (now) e.commit() else e.apply()
    }

    fun get(id: String): Device? = _devices.value.firstOrNull { it.id == id }

    fun save(device: Device) {
        val list = _devices.value.toMutableList()
        val idx = list.indexOfFirst { it.id == device.id }
        if (idx >= 0) list[idx] = device else list.add(device)
        persist(list)
    }

    fun update(id: String, change: (Device) -> Device) {
        get(id)?.let { save(change(it)) }
    }

    fun delete(id: String) = persist(_devices.value.filterNot { it.id == id })

    fun move(id: String, up: Boolean) {
        val list = _devices.value.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in list.indices) return
        val tmp = list[i]; list[i] = list[j]; list[j] = tmp
        persist(list)
    }
}
