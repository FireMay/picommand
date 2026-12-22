package de.firemay.picommand.demo

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import de.firemay.picommand.data.AppSettings
import de.firemay.picommand.data.CustomCommand
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.i18n.I18n
import de.firemay.picommand.monitor.AlertEntry
import de.firemay.picommand.monitor.AlertLog

/**
 * Nur für automatische Screenshots im Emulator (GitHub Actions, Workflow "screenshots").
 * Wirkt ausschließlich in Debug-Builds – die veröffentlichte Release-APK ist nicht debuggable
 * und ignoriert das alles vollständig.
 */
object Demo {
    @Volatile var enabled = false
        private set

    /** Angezeigte Beispieladressen – im Emulator auf den nachgebildeten Pi umgeleitet */
    private const val PREFIX = "192.168.178.5"

    fun init(context: Context) {
        enabled = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    fun isDemoHost(host: String): Boolean = enabled && !askKey && host.startsWith(PREFIX)
    /** Test: Rückfrage zum Host-Schlüssel auch für Beispielgeräte zeigen */
    @Volatile private var askKey = false
    fun remapHost(host: String): String = if (enabled && host.startsWith(PREFIX)) "10.0.2.2" else host
    fun remapPort(host: String, port: Int): Int = if (enabled && host.startsWith(PREFIX)) 2222 else port

    /** Wertet die Start-Parameter aus und liefert die Zielseite (oder null). */
    fun handle(context: Context, intent: Intent?): String? {
        if (!enabled || intent == null) return null
        askKey = intent.getBooleanExtra("demo_ask", false)
        if (intent.getBooleanExtra("demo_setup", false)) setup(context, intent.getStringExtra("demo_lang") ?: "de")
        return intent.getStringExtra("demo_route")
    }

    private fun setup(context: Context, lang: String) {
        AppSettings.language = lang
        I18n.init(context.applicationContext, lang)
        AppSettings.updatePromptPending = false
        AppSettings.autoUpdateCheck = false
        AppSettings.donateHintAt = -1
        val de = lang == "de"
        fun cmd(n: String, c: String, sudo: Boolean = false) = CustomCommand(name = n, command = c, sudo = sudo)
        val cmds = listOf(
                cmd(if (de) "Temperatur" else "Temperature", "vcgencmd measure_temp || cat /sys/class/thermal/thermal_zone0/temp"),
                cmd(if (de) "Speicher" else "Disk usage", "df -h /"),
                cmd(if (de) "Aufräumen" else "Clean up", "apt-get -y autoremove && apt-get clean", sudo = true),
                cmd(if (de) "Neustart" else "Reboot", "reboot", sudo = true)
            )
        if (DeviceStore.get("demo1") != null) DeviceStore.update("demo1") { it.copy(name = if (de) "Wohnzimmer-Pi" else "Living room Pi", commands = cmds) }
        else DeviceStore.save(Device(
            id = "demo1", name = if (de) "Wohnzimmer-Pi" else "Living room Pi", host = "192.168.178.50",
            user = "pi", password = "raspberry", commands = cmds
        ))
        if (DeviceStore.get("demo2") == null) DeviceStore.save(Device(
            id = "demo2", name = "Pi-hole", host = "192.168.178.51", user = "pi", password = "raspberry"
        ))
        val now = System.currentTimeMillis()
        val name = if (de) "Wohnzimmer-Pi" else "Living room Pi"
        AlertLog.clear(context)
        listOf(
            AlertEntry(now - 26 * 3600_000L, "demo1", name, "temp", if (de) "$name ist zu heiß" else "$name is too hot", if (de) "CPU-Temperatur 71 °C (Grenze 70 °C)." else "CPU temperature 71 °C (limit 70 °C)."),
            AlertEntry(now - 20 * 3600_000L, "demo2", "Pi-hole", "offline", if (de) "Pi-hole ist offline" else "Pi-hole is offline", if (de) "Nicht mehr erreichbar." else "No longer reachable."),
            AlertEntry(now - 19 * 3600_000L, "demo2", "Pi-hole", "offline", if (de) "Pi-hole ist wieder online" else "Pi-hole is back online", if (de) "Wieder erreichbar." else "Reachable again."),
            AlertEntry(now - 2 * 3600_000L, "demo1", name, "message", if (de) "Backup fertig" else "Backup done", if (de) "Nächtliche Sicherung erfolgreich (1,2 GB)" else "Nightly backup successful (1.2 GB)"),
            AlertEntry(now - 25 * 60_000L, "demo1", name, "message", if (de) "Bewegung erkannt" else "Motion detected", "raspberrypi")
        ).forEach { AlertLog.add(context, it) }
    }
}
