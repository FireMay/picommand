package de.firemay.picommand.ssh

import de.firemay.picommand.i18n.tr
import de.firemay.picommand.screens.haScript

/**
 * Skripte, die PiCommand auf dem Pi ablegt, veralten dort nach einem App-Update.
 * Jedes trägt in den ersten Zeilen "# PiCommand-Skript <Nummer>"; fehlt sie (bis 3.2.2) oder ist sie
 * kleiner als die der App, bietet das Gerätemenü die Aktualisierung an. Einstellungen bleiben unberührt.
 */
object PiScripts {
    enum class Kind(val path: String, val asset: String) {
        BACKUP("/usr/local/bin/picommand-backup", "picommand_backup.sh"),
        MQTT("/usr/local/bin/picommand-mqtt.sh", "ha_mqtt.sh"),
        MCP("/usr/local/lib/picommand/picommand_mcp.py", "picommand_mcp.py"),
        /** Kein Skript: Compose-Dateien aus dem App-Store, die alle Benutzer lesen können */
        APPS("/opt/picommand-apps", "")
    }

    data class Outdated(val kind: Kind, val english: Boolean = false)

    private val marker = Regex("^# PiCommand-Skript (\\d+)", RegexOption.MULTILINE)
    fun versionOf(content: String): Int = marker.find(content)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    fun title(k: Kind) = when (k) {
        Kind.BACKUP -> tr("Backup: Sicherungen können auf dem Pi von allen Benutzern gelesen werden")
        Kind.MQTT -> tr("Home Assistant: MQTT-Passwort ist auf dem Pi kurz sichtbar")
        Kind.MCP -> tr("KI-Zugang: Prüfung des Schlüssels verbessert")
        Kind.APPS -> tr("App-Store: Dateien mit Passwörtern können von allen Benutzern gelesen werden")
    }

    val checkCmd: String = Kind.entries.filter { it.asset.isNotEmpty() }.joinToString("") { k ->
        "f=${k.path}; [ -f \$f ] && echo \"SCR=${k.name}|\$(sed -n 's/^# PiCommand-Skript \\([0-9][0-9]*\\).*/\\1/p' \$f | head -n 1)|\$(grep -c '\"CPU temperature\"' \$f)\"; "
    } + "find ${Kind.APPS.path} -maxdepth 2 -name docker-compose.yml -perm -004 2>/dev/null | head -n 1 | sed 's/^/SCR=APPS|/'; true"

    fun parse(out: String, current: (Kind) -> Int): List<Outdated> = out.lines().filter { it.startsWith("SCR=") }.mapNotNull { l ->
        val p = l.removePrefix("SCR=").trim().split('|')
        val k = Kind.entries.firstOrNull { it.name == p[0] } ?: return@mapNotNull null
        if (k == Kind.APPS) return@mapNotNull Outdated(k)
        val installed = p.getOrNull(1)?.toIntOrNull() ?: 0
        if (installed < current(k)) Outdated(k, english = (p.getOrNull(2)?.toIntOrNull() ?: 0) > 0) else null
    }

    suspend fun check(client: SshClient): List<Outdated> =
        parse(client.exec(checkCmd, 15_000).out) { versionOf(Scripts.get(it.asset)) }

    fun updateCmd(o: Outdated, content: String, user: String): String {
        val f = o.kind.path
        // Erst vollständig schreiben, dann austauschen: laufende Aufträge arbeiten mit der alten Datei zu Ende
        val replace = b64Pipe(content) + " > $f.new && chmod 755 $f.new && mv -f $f.new $f"
        return when (o.kind) {
            Kind.BACKUP -> "$replace && { " +
                // vorhandene Sicherungen und liegen gebliebene Kopien gleich mit schützen
                "[ -r /etc/picommand-backup.conf ] && ( . /etc/picommand-backup.conf; [ -n \"\$TARGET\" ] && " +
                "chmod 600 \"\$TARGET\"/\$(hostname)-*.tar.gz \"\$TARGET\"/\$(hostname)-image-*.img.gz 2>/dev/null ); " +
                "H=\$(getent passwd ${shQuote(user)} | cut -d: -f6); [ -d \"\$H/.picommand-tmp\" ] && chmod 700 \"\$H/.picommand-tmp\" && find \"\$H/.picommand-tmp\" -xdev -type f -mmin +1440 -delete; true; }"
            Kind.MQTT -> "$replace && { systemctl is-active -q picommand-mqtt-cmd.service && systemctl restart picommand-mqtt-cmd.service; true; }"
            Kind.MCP -> "$replace && { systemctl is-active -q picommand-mcp && systemctl restart picommand-mcp; true; }"
            Kind.APPS -> "find $f -maxdepth 2 -name docker-compose.yml -exec sh -c 'chgrp docker \"\$1\" 2>/dev/null; chmod 640 \"\$1\"' _ {} \\;"
        }
    }

    /** Liefert die Ausgabe bei einem Fehler, sonst null */
    suspend fun update(client: SshClient, list: List<Outdated>): String? {
        list.forEach { o ->
            val content = when (o.kind) {
                Kind.MQTT -> haScript(o.english)
                Kind.APPS -> ""
                else -> Scripts.get(o.kind.asset)
            }
            val r = client.exec(client.sudo(updateCmd(o, content, client.device.user) + " && echo '@@OK@@'"), 60_000)
            if (!r.out.contains("@@OK@@")) return title(o.kind) + "\n" + r.text.ifBlank { "Exit ${r.code}" }
        }
        return null
    }
}
