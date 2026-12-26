package de.firemay.picommand.demo

import de.firemay.picommand.data.CustomCommand
import de.firemay.picommand.data.Device
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.ExecResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sin

/**
 * Demomodus: ein erfundener Pi zum Ausprobieren. Es wird nie eine Verbindung aufgebaut –
 * [answer] liefert Beispielausgaben für die unterstützten Seiten, alles andere zeigt die passende Anleitung.
 */
object DemoPi {
    const val ID = "demo-pi"

    /** Seiten, die in der Demo mit Beispieldaten laufen */
    val SUPPORTED = setOf("dashboard", "info", "processes", "services", "docker", "logs", "commands", "terminal", "pinout")

    /** Übrige Seiten zeigen in der Demo ihre Anleitung */
    private val HELP = mapOf(
        "doctor" to "22-pi-doktor", "appstore" to "24-app-store", "desktop" to "43-desktop", "files" to "27-dateien",
        "network" to "33-netzwerk", "tailscale" to "25-tailscale", "drives" to "29-laufwerke", "samba" to "38-freigaben",
        "firewall" to "39-firewall", "ai" to "42-ki-zugang", "backup" to "23-backup", "web" to "12-web-tunnel",
        "cron" to "13-cron", "bootconfig" to "06-schnittstellen", "homeassistant" to "11-home-assistant",
        "notify" to "14-meldungen", "gpio" to "40-gpio-projekte", "camera" to "08-kamera", "sensors" to "07-sensoren", "kodi" to "21-kodi"
    )

    fun helpSlug(feature: String): String = HELP[feature] ?: "44-demo"

    fun isDemo(d: Device): Boolean = d.id == ID

    fun device() = Device(
        id = ID, name = tr("Demo-Pi"), host = "demo", user = "pi", monitor = false, os = "debian",
        commands = listOf(
            CustomCommand(name = tr("Temperatur"), command = "vcgencmd measure_temp"),
            CustomCommand(name = tr("Speicherplatz"), command = "df -h /"),
            CustomCommand(name = tr("Laufzeit"), command = "uptime")
        )
    )

    private val start = System.currentTimeMillis()
    private const val BOOT_SECONDS = 12 * 86_400L + 3 * 3600 + 14 * 60

    private fun seconds() = (System.currentTimeMillis() - start) / 1000
    private fun uptime() = BOOT_SECONDS + seconds()
    private fun temp() = 47.2 + 2.4 * sin(seconds() / 21.0)
    /** Auslastung schwankt leicht, damit die Kurven im Monitor leben */
    private fun load() = 14.0 + 9.0 * sin(seconds() / 9.0) + 4.0 * sin(seconds() / 2.3)

    private class Svc(val name: String, var active: Boolean, val text: String)
    private val services = listOf(
        Svc("ssh", true, "OpenBSD Secure Shell server"), Svc("cron", true, "Regular background program processing daemon"),
        Svc("docker", true, "Docker Application Container Engine"), Svc("NetworkManager", true, "Network Manager"),
        Svc("avahi-daemon", true, "Avahi mDNS/DNS-SD Stack"), Svc("bluetooth", true, "Bluetooth service"),
        Svc("systemd-timesyncd", true, "Network Time Synchronization"), Svc("nginx", false, "A high performance web server")
    )

    private class Box(val id: String, val name: String, val image: String, var up: Boolean, val ports: String)
    private val boxes = listOf(
        Box("3f1c9a7be201", "pihole", "pihole/pihole:latest", true, "0.0.0.0:53->53/udp, 0.0.0.0:8081->80/tcp"),
        Box("a92d04c77e15", "homeassistant", "ghcr.io/home-assistant/home-assistant:stable", true, ""),
        Box("c71e5bd0938a", "uptime-kuma", "louislam/uptime-kuma:1", true, "0.0.0.0:3001->3001/tcp"),
        Box("5e0b62fd144c", "jellyfin", "jellyfin/jellyfin:latest", false, "")
    )

    private class Task(val pid: Int, val user: String, val cpu: Double, val mem: Double, val name: String, val args: String)
    private val tasks = mutableListOf(
        Task(1423, "root", 6.4, 11.8, "python3", "python3 -m homeassistant --config /config"),
        Task(1688, "pihole", 2.1, 2.9, "pihole-FTL", "/usr/bin/pihole-FTL -f"),
        Task(1902, "root", 1.7, 4.6, "node", "node server/server.js"),
        Task(911, "root", 0.9, 3.8, "dockerd", "/usr/bin/dockerd -H fd://"),
        Task(702, "root", 0.5, 2.0, "containerd", "/usr/bin/containerd"),
        Task(655, "avahi", 0.1, 0.2, "avahi-daemon", "avahi-daemon: running [raspberrypi.local]"),
        Task(733, "root", 0.0, 0.4, "sshd", "sshd: /usr/sbin/sshd -D [listener]"),
        Task(1, "root", 0.0, 0.6, "systemd", "/sbin/init")
    )

    private fun ok(s: String) = ExecResult(s.trimEnd('\n') + "\n", "", 0)

    /** Beispielantwort auf einen Befehl der App (auch wenn er in sudo verpackt ist) */
    @Synchronized
    fun answer(cmd: String): ExecResult = when {
        "scaling_cur_freq" in cmd -> ok(metrics())
        "STATUS|" in cmd -> ok("STATUS|${(temp() * 1000).toInt()}|38|0x0|${load().toInt()}|41|${uptime()}")
        "Modell|" in cmd -> ok(info())
        "ps -eo pid=" in cmd -> ok(tasks.sortedByDescending { if ("-pmem" in cmd) it.mem else it.cpu }
            .joinToString("\n") { "${it.pid} ${it.user} ${it.cpu} ${it.mem} ${it.name} ${it.args}" })
        Regex("kill -\\w+ (\\d+)").containsMatchIn(cmd) -> {
            val pid = Regex("kill -\\w+ (\\d+)").find(cmd)!!.groupValues[1].toInt()
            if (pid != 1) tasks.removeAll { it.pid == pid }
            ok("")
        }
        "list-units" in cmd -> ok(services.joinToString("\n") {
            "${it.name}.service loaded ${if (it.active) "active running" else "inactive dead"} ${it.text}"
        })
        "systemctl " in cmd -> systemctl(cmd)
        "command -v docker" in cmd -> ok("YES")
        "@@DONE@@" in cmd -> ok("@@DONE@@")
        "docker " in cmd -> docker(cmd)
        "journalctl" in cmd -> ok(journal(cmd))
        "OS=" in cmd -> ok("OS=debian")
        "SCR=" in cmd || "reboot" in cmd || "poweroff" in cmd -> ok("")
        else -> shell(cmd).let { if (it.second) ok(it.first) else ExecResult("", it.first, 127) }
    }

    private fun systemctl(cmd: String): ExecResult {
        val s = services.firstOrNull { it.name in cmd } ?: return ExecResult("", "Unit not found.", 4)
        when {
            " start " in cmd || " restart " in cmd -> { s.active = true; return ok("") }
            " stop " in cmd -> { s.active = false; return ok("") }
            " status " !in cmd -> return ok("")
        }
        return ok("${if (s.active) "●" else "○"} ${s.name}.service - ${s.text}\n" +
            "     Loaded: loaded (/usr/lib/systemd/system/${s.name}.service; enabled)\n" +
            "     Active: " + if (s.active) "active (running)" else "inactive (dead)")
    }

    private fun docker(cmd: String): ExecResult {
        if ("ps -a" in cmd) return ok(boxes.joinToString("\n") {
            "{\"ID\":\"${it.id}\",\"Names\":\"${it.name}\",\"Image\":\"${it.image}\",\"State\":\"${if (it.up) "running" else "exited"}\"," +
                "\"Status\":\"${if (it.up) "Up 12 days" else "Exited (0) 3 days ago"}\",\"Ports\":\"${if (it.up) it.ports else ""}\"}"
        })
        val b = boxes.firstOrNull { it.name in cmd || it.id in cmd } ?: return ok("")
        when {
            "docker logs" in cmd -> return ok("[INFO] ${b.name}: started\n[INFO] ${b.name}: ready")
            "docker start" in cmd || "docker restart" in cmd -> b.up = true
            "docker stop" in cmd -> b.up = false
        }
        return ok(b.name)
    }

    private fun metrics(): String {
        val t = seconds() + 1
        val busy = 1_200_000L + (t * 400 * 0.16).toLong() + (150 * sin(t / 9.0)).toLong()
        val idle = 90_000_000L + t * 400 - (t * 400 * 0.16).toLong() - (150 * sin(t / 9.0)).toLong()
        val rx = 48_300_000_000L + t * 92_000 + (240_000 * sin(t / 5.0)).toLong()
        val tx = 9_700_000_000L + t * 31_000 + (70_000 * sin(t / 7.0)).toLong()
        return "cpu $busy 0 0 $idle 0 0 0 0 0 0\n---\n${(temp() * 1000).toInt()}\n---\n" +
            "4147441664 1412120576 2446917632\n536866816 12582912\n---\n62725623808 23622320128\n---\n$rx $tx\n---\n" +
            "${uptime()}.00\n---\n0.42 0.38 0.31\n---\n1500000000\n---\n4"
    }

    private fun info() = """
        Modell|Raspberry Pi 4 Model B Rev 1.5
        Hostname|raspberrypi
        Betriebssystem|Debian GNU/Linux 13 (trixie)
        Kernel|6.18.65+rpt-rpi-v8
        Architektur|aarch64
        IP-Adressen|192.0.2.10
        CPU-Kerne|4
        RAM gesamt|3.9Gi
        Speicher /|22G von 59G belegt (38%)
        Seriennummer|10000000demo0000
        Revision|c03115
        Throttling|0x0
        CPU-Takt|1500000000
        Kernspannung|0.8600V
        GPU-Speicher|76M
        Laufzeit|up 1 week, 5 days, 3 hours
        Benutzer|pi
        Python|Python 3.13.5
    """.trimIndent()

    private fun journal(cmd: String): String {
        val f = SimpleDateFormat("MMM dd HH:mm:ss", Locale.US)
        val rows = listOf(
            "systemd[1]" to "Started cron.service - Regular background program processing daemon.",
            "sshd[733]" to "Server listening on 0.0.0.0 port 22.",
            "dockerd[911]" to "API listen on /run/docker.sock",
            "avahi-daemon[655]" to "Server startup complete. Host name is raspberrypi.local.",
            "kernel" to "brcmfmac: power management disabled",
            "CRON[2411]" to "(root) CMD (/usr/local/bin/picommand-backup)",
            "nginx[2502]" to "error: bind() to 0.0.0.0:80 failed (98: Address already in use)",
            "systemd[1]" to "Finished apt-daily.service - Daily apt download activities."
        )
        val pick = Regex("-u \\W*([A-Za-z-]+)").find(cmd)?.groupValues?.get(1)
        val now = System.currentTimeMillis()
        return rows.mapIndexed { i, (who, text) -> "${f.format(Date(now - (rows.size - i) * 431_000L))} raspberrypi $who: $text" }
            .filter { pick == null || it.contains(pick, true) }
            .filter { " -p " !in cmd || "error" in it }
            .joinToString("\n")
    }

    /** Kleine Auswahl echter Befehle fürs Terminal und die eigenen Befehle. Zweiter Wert: Befehl war bekannt. */
    fun shell(line: String): Pair<String, Boolean> {
        val c = line.trim().removePrefix("sudo ").trim()
        val days = uptime() / 86_400
        val hm = "%d:%02d".format(uptime() / 3600 % 24, uptime() / 60 % 60)
        val text = when {
            c.isEmpty() -> ""
            c == "help" -> tr("Das kannst du in der Demo ausprobieren:") + "\n  ls  pwd  whoami  hostname  date  uptime  uname -a\n  df -h  free -h  vcgencmd measure_temp\n  docker ps  systemctl status ssh  cat hallo.txt  echo Hallo"
            c == "ls" || c.startsWith("ls ") -> "Backups  Bilder  hallo.txt  scripts"
            c == "pwd" -> "/home/pi"
            c == "whoami" -> if (line.trim().startsWith("sudo ")) "root" else "pi"
            c == "hostname" -> "raspberrypi"
            c == "date" -> SimpleDateFormat("EEE dd MMM HH:mm:ss yyyy", Locale.US).format(Date())
            c == "uptime" -> SimpleDateFormat(" HH:mm:ss", Locale.US).format(Date()) + " up $days days, $hm,  1 user,  load average: 0.42, 0.38, 0.31"
            c.startsWith("uname") -> "Linux raspberrypi 6.18.65+rpt-rpi-v8 #1 SMP PREEMPT Debian aarch64 GNU/Linux"
            c.startsWith("df") -> "Filesystem      Size  Used Avail Use% Mounted on\n/dev/mmcblk0p2   59G   22G   35G  38% /"
            c.startsWith("free") -> "        total   used   free  available\nMem:    3.9Gi  1.3Gi  1.1Gi      2.3Gi\nSwap:   511Mi   12Mi  499Mi"
            c == "vcgencmd measure_temp" -> "temp=%.1f'C".format(Locale.US, temp())
            c == "cat hallo.txt" -> tr("Moin! Schön, dass du PiCommand ausprobierst.")
            c == "echo" || c.startsWith("echo ") -> c.removePrefix("echo").trim().trim('"', '\'')
            c == "docker ps" -> "NAMES           STATUS\n" + boxes.filter { it.up }.joinToString("\n") { it.name.padEnd(16) + "Up 12 days" }
            c.startsWith("systemctl status ") -> systemctl("systemctl status " + c.substringAfterLast(' ')).text
            else -> return "bash: ${c.substringBefore(' ')}: " + tr("in der Demo nicht verfügbar. Tippe help für eine Liste.") to false
        }
        return text to true
    }
}

/** Zeileneingabe des Demo-Terminals: Echo, Rücktaste, Strg+C, Strg+L und Enter */
class DemoShell(private val print: (String) -> Unit) {
    private val prompt = "\u001b[32mpi@raspberrypi\u001b[0m:\u001b[34m~\u001b[0m$ "
    private val line = StringBuilder()

    fun start() = print(tr("Demo-Terminal: Hier läuft kein echter Pi.") + "\r\n" + tr("Tippe help, um zu sehen, was du ausprobieren kannst.") + "\r\n\r\n" + prompt)

    @Synchronized
    fun input(text: String) {
        // Pfeil- und Funktionstasten haben hier keine Wirkung
        val clean = text.replace(Regex("\u001b\\[20[01]~"), "").replace(Regex("\u001b(\\[[0-9;]*[A-Za-z~]|O[A-Za-z])"), "")
        for (ch in clean) when (ch) {
            '\r', '\n' -> {
                val cmd = line.toString()
                line.clear()
                print("\r\n")
                if (cmd.trim() == "clear") print("\u001b[2J\u001b[H")
                else DemoPi.shell(cmd).first.takeIf { it.isNotEmpty() }?.let { print(it.replace("\n", "\r\n") + "\r\n") }
                print(prompt)
            }
            '\u007f', '\b' -> if (line.isNotEmpty()) { line.deleteCharAt(line.length - 1); print("\b \b") }
            '\u0003' -> { line.clear(); print("^C\r\n$prompt") }
            '\u000c' -> print("\u001b[2J\u001b[H$prompt$line")
            else -> if (ch >= ' ') { line.append(ch); print(ch.toString()) }
        }
    }
}
