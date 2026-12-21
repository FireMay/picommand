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
        prefs = try {
            val alias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
            EncryptedSharedPreferences.create(
                "devices_secure",
                alias,
                context.applicationContext,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            context.applicationContext.getSharedPreferences("devices_plain", Context.MODE_PRIVATE)
        }
        _devices.value = load()
    }

    private fun load(): List<Device> = try {
        val arr = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
        (0 until arr.length()).map { Device.fromJson(arr.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    private fun persist(list: List<Device>) {
        _devices.value = list
        val arr = JSONArray().apply { list.forEach { put(it.toJson()) } }
        prefs.edit().putString(KEY, arr.toString()).apply()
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
