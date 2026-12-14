package de.firemay.picommand.data

import de.firemay.picommand.i18n.tr

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Device(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val host: String = "",
    val port: Int = 22,
    val user: String = "pi",
    val password: String = "",
    val privateKey: String = "",
    val keyPassphrase: String = "",
    val mac: String = "",
    val python: String = "python3",
    val hostKey: String = "",
    val hostKeyType: String = "",
    val monitor: Boolean = true,
    val useTmux: Boolean = false,
    val commands: List<CustomCommand> = emptyList(),
    val sensors: List<SensorConfig> = emptyList(),
    val gpioLabels: Map<Int, String> = emptyMap(),
    val webLinks: List<WebLink> = emptyList(),
    /** ntfy-Thema für Meldungen vom Pi (leer = nicht eingerichtet) */
    val ntfyTopic: String = "",
    /** Reihenfolge der Kacheln im Gerätemenü (leer = Standard) */
    val tileOrder: List<String> = emptyList(),
    /** Ausgeblendete Kacheln */
    val hiddenTiles: List<String> = emptyList(),
    /** Dateien: versteckte Dateien dauerhaft anzeigen */
    val showHidden: Boolean = false,
    /** Dateien: Lesezeichen (Ordner oder Dateien) */
    val fileBookmarks: List<String> = emptyList(),
    /** Erkanntes System (ID aus /etc/os-release, z. B. "raspbian", "debian", "libreelec") */
    val os: String = "",
    /** Kodi-Datenordner, falls gefunden (z. B. /storage/.kodi) */
    val kodiDir: String = "",
    val kodiPort: Int = 8080,
    val kodiUser: String = "kodi",
    val kodiPassword: String = "",
    /** Zweite Adresse für unterwegs (z. B. Tailscale) – wird genutzt, wenn [host] nicht erreichbar ist */
    val altHost: String = ""
) {
    val isLibreElec: Boolean get() = os == "libreelec" || os == "coreelec"
    val hasKodi: Boolean get() = kodiDir.isNotBlank()

    val displayName: String get() = name.ifBlank { host }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("host", host); put("port", port)
        put("user", user); put("password", password); put("privateKey", privateKey)
        put("keyPassphrase", keyPassphrase); put("mac", mac); put("python", python)
        put("hostKey", hostKey); put("hostKeyType", hostKeyType); put("monitor", monitor); put("useTmux", useTmux)
        put("commands", JSONArray().apply { commands.forEach { put(it.toJson()) } })
        put("sensors", JSONArray().apply { sensors.forEach { put(it.toJson()) } })
        put("gpioLabels", JSONObject().apply { gpioLabels.forEach { (k, v) -> put(k.toString(), v) } })
        put("webLinks", JSONArray().apply { webLinks.forEach { put(it.toJson()) } })
        put("ntfyTopic", ntfyTopic)
        put("tileOrder", JSONArray(tileOrder))
        put("hiddenTiles", JSONArray(hiddenTiles))
        put("showHidden", showHidden)
        put("fileBookmarks", JSONArray(fileBookmarks))
        put("os", os); put("kodiDir", kodiDir)
        put("kodiPort", kodiPort); put("kodiUser", kodiUser); put("kodiPassword", kodiPassword)
        put("altHost", altHost)
    }

    companion object {
        fun fromJson(o: JSONObject): Device {
            val cmds = o.optJSONArray("commands") ?: JSONArray()
            val sens = o.optJSONArray("sensors") ?: JSONArray()
            val labels = o.optJSONObject("gpioLabels") ?: JSONObject()
            val labelMap = mutableMapOf<Int, String>()
            for (k in labels.keys()) { k.toIntOrNull()?.let { labelMap[it] = labels.optString(k) } }
            return Device(
                id = o.optString("id", UUID.randomUUID().toString()),
                name = o.optString("name"),
                host = o.optString("host"),
                port = o.optInt("port", 22),
                user = o.optString("user", "pi"),
                password = o.optString("password"),
                privateKey = o.optString("privateKey"),
                keyPassphrase = o.optString("keyPassphrase"),
                mac = o.optString("mac"),
                python = o.optString("python", "python3").ifBlank { "python3" },
                hostKey = o.optString("hostKey"),
                hostKeyType = o.optString("hostKeyType"),
                monitor = o.optBoolean("monitor", true),
                useTmux = o.optBoolean("useTmux", false),
                commands = (0 until cmds.length()).map { CustomCommand.fromJson(cmds.getJSONObject(it)) },
                sensors = (0 until sens.length()).map { SensorConfig.fromJson(sens.getJSONObject(it)) },
                gpioLabels = labelMap,
                webLinks = (o.optJSONArray("webLinks") ?: JSONArray()).let { a ->
                    (0 until a.length()).map { WebLink.fromJson(a.getJSONObject(it)) }
                },
                ntfyTopic = o.optString("ntfyTopic"),
                tileOrder = o.optJSONArray("tileOrder")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                hiddenTiles = o.optJSONArray("hiddenTiles")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                showHidden = o.optBoolean("showHidden", false),
                fileBookmarks = o.optJSONArray("fileBookmarks")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                os = o.optString("os"),
                kodiDir = o.optString("kodiDir"),
                kodiPort = o.optInt("kodiPort", 8080),
                kodiUser = o.optString("kodiUser", "kodi"),
                kodiPassword = o.optString("kodiPassword"),
                altHost = o.optString("altHost")
            )
        }
    }
}

/** Web-Oberfläche auf dem Pi (oder in dessen Netz), erreichbar über einen SSH-Tunnel */
data class WebLink(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val port: Int = 80,
    val target: String = "localhost",
    val path: String = "/",
    val https: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("port", port); put("target", target); put("path", path); put("https", https)
    }

    companion object {
        fun fromJson(o: JSONObject) = WebLink(
            id = o.optString("id", UUID.randomUUID().toString()),
            name = o.optString("name"),
            port = o.optInt("port", 80),
            target = o.optString("target", "localhost").ifBlank { "localhost" },
            path = o.optString("path", "/").ifBlank { "/" },
            https = o.optBoolean("https")
        )
    }
}

data class CustomCommand(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val command: String = "",
    val sudo: Boolean = false,
    val confirm: Boolean = false,
    val widget: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("command", command)
        put("sudo", sudo); put("confirm", confirm); put("widget", widget)
    }

    companion object {
        fun fromJson(o: JSONObject) = CustomCommand(
            id = o.optString("id", UUID.randomUUID().toString()),
            name = o.optString("name"),
            command = o.optString("command"),
            sudo = o.optBoolean("sudo"),
            confirm = o.optBoolean("confirm"),
            widget = o.optBoolean("widget")
        )
    }
}

enum class SensorType(val label: String, val usesPin: Boolean, val usesAddress: Boolean, val installHint: String) {
    DS18B20(tr("DS18B20 (1-Wire Temperatur)"), false, false,
        tr("In /boot/firmware/config.txt eintragen: dtoverlay=w1-gpio (Standard GPIO4), danach neu starten.")),
    DHT11(tr("DHT11 (Temperatur/Feuchte)"), true, false,
        tr("pip3 install adafruit-circuitpython-dht  und  sudo apt install libgpiod2")),
    DHT22(tr("DHT22 / AM2302 (Temperatur/Feuchte)"), true, false,
        tr("pip3 install adafruit-circuitpython-dht  und  sudo apt install libgpiod2")),
    BMP180(tr("BMP180 / BMP085 (Druck)"), false, false,
        tr("pip3 install Adafruit-BMP  und I2C in raspi-config aktivieren")),
    BMP280(tr("BMP280 (Druck/Temperatur)"), false, true,
        tr("pip3 install adafruit-circuitpython-bmp280  und I2C in raspi-config aktivieren")),
    BME280(tr("BME280 (Druck/Temp./Feuchte)"), false, true,
        tr("pip3 install adafruit-circuitpython-bme280  und I2C in raspi-config aktivieren")),
    SENSE_HAT("Sense HAT", false, false,
        "sudo apt install sense-hat")
}

data class SensorConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val type: SensorType = SensorType.DHT22,
    val pin: Int = 4,
    val address: String = "0x76"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("type", type.name); put("pin", pin); put("address", address)
    }

    companion object {
        fun fromJson(o: JSONObject) = SensorConfig(
            id = o.optString("id", UUID.randomUUID().toString()),
            name = o.optString("name"),
            type = runCatching { SensorType.valueOf(o.optString("type")) }.getOrDefault(SensorType.DHT22),
            pin = o.optInt("pin", 4),
            address = o.optString("address", "0x76")
        )
    }
}
