package de.firemay.picommand.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.firemay.picommand.data.Device
import de.firemay.picommand.i18n.tr
import de.firemay.picommand.ssh.SshManager
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ui.Amber
import de.firemay.picommand.ui.ConfirmDialog
import de.firemay.picommand.ui.Danger
import de.firemay.picommand.ui.ErrorCard
import de.firemay.picommand.ui.Muted
import de.firemay.picommand.ui.OutputDialog
import de.firemay.picommand.ui.PiGreen
import de.firemay.picommand.ui.PiScaffold
import kotlinx.coroutines.launch

/** Ein Prüfpunkt: level 0 = ok, 1 = Hinweis, 2 = Problem */
private data class Check(val id: String, val level: Int, val value: String)

/**
 * Prüfskript. Gibt pro Zeile "id|level|wert" aus. Sprache auf C, damit Ausgaben einheitlich sind.
 * Bewusst nur lesend – Reparaturen laufen getrennt und nur nach Bestätigung.
 */
private val DOCTOR_SH = """
export LC_ALL=C
o(){ printf '%s|%s|%s\n' "§1" "§2" "§3"; }
# Stromversorgung / Drosselung
if command -v vcgencmd >/dev/null 2>&1; then
  t=§(vcgencmd get_throttled 2>/dev/null | cut -d= -f2); t=§{t:-0x0}; v=§((t))
  if [ §((v & 0x1)) -ne 0 ]; then o power 2 now
  elif [ §((v & 0x10000)) -ne 0 ]; then o power 1 past
  else o power 0 ok; fi
  if [ §((v & 0x4)) -ne 0 ] || [ §((v & 0x8)) -ne 0 ]; then o throttle 2 now
  elif [ §((v & 0x40000)) -ne 0 ] || [ §((v & 0x80000)) -ne 0 ]; then o throttle 1 past
  else o throttle 0 ok; fi
fi
# Temperatur
if [ -r /sys/class/thermal/thermal_zone0/temp ]; then
  c=§(( §(cat /sys/class/thermal/thermal_zone0/temp) / 1000 ))
  if [ §c -ge 80 ]; then o temp 2 §c; elif [ §c -ge 70 ]; then o temp 1 §c; else o temp 0 §c; fi
fi
# Speicherplatz Systemlaufwerk
p=§(df -P / | awk 'NR==2{gsub("%","",§5); print §5}')
if [ "§p" -ge 95 ]; then o disk 2 §p; elif [ "§p" -ge 85 ]; then o disk 1 §p; else o disk 0 §p; fi
# Arbeitsspeicher (verfügbar)
a=§(awk '/MemAvailable/{a=§2} /MemTotal/{t=§2} END{printf "%d", a*100/t}' /proc/meminfo)
if [ "§a" -le 5 ]; then o mem 2 §a; elif [ "§a" -le 15 ]; then o mem 1 §a; else o mem 0 §a; fi
# Abgestürzte Dienste
f=§(systemctl --failed --no-legend --plain 2>/dev/null | awk '{print §1}' | grep '\.service§' | tr '\n' ' ')
if [ -n "§f" ]; then o failed 2 "§f"; else o failed 0 -; fi
# SD-Karten-/Dateisystemfehler im Kernel-Log
e=§(dmesg 2>/dev/null | grep -ciE 'mmc[0-9].*(error|timeout)|EXT4-fs error|I/O error')
if [ "§{e:-0}" -gt 0 ]; then o sderr 2 §e; else o sderr 0 0; fi
# Neustart nötig
if [ -f /var/run/reboot-required ]; then o reboot 1 yes; else o reboot 0 no; fi
# Uhrzeit synchron
if command -v timedatectl >/dev/null 2>&1; then
  s=§(timedatectl show -p NTPSynchronized --value 2>/dev/null)
  if [ "§s" = "no" ]; then o ntp 1 no; else o ntp 0 yes; fi
fi
# Systemprotokoll-Größe (SD-Karte schonen)
if command -v journalctl >/dev/null 2>&1; then
  j=§(journalctl --disk-usage 2>/dev/null | grep -oE '[0-9.]+[KMGT]' | head -1)
  jm=§(journalctl --disk-usage 2>/dev/null | awk '{for(i=1;i<=NF;i++) if(§i ~ /[0-9.]+G§/) {print 1}}')
  if [ -n "§jm" ]; then o journal 1 "§j"; else o journal 0 "§{j:-?}"; fi
fi
# Ausstehende Updates (nur zählen, nicht aktualisieren)
if command -v apt-get >/dev/null 2>&1; then
  u=§(apt-get -s upgrade 2>/dev/null | grep -c '^Inst ')
  if [ "§u" -ge 30 ]; then o updates 1 §u; else o updates 0 §u; fi
  # Seit wann keine Paketliste mehr geholt?
  if [ -f /var/lib/apt/periodic/update-success-stamp ]; then ts=/var/lib/apt/periodic/update-success-stamp; else ts=/var/lib/apt/lists; fi
  d=§(( ( §(date +%s) - §(stat -c %Y §ts 2>/dev/null || date +%s) ) / 86400 ))
  if [ §d -ge 30 ]; then o aptage 1 §d; else o aptage 0 §d; fi
fi
# SSH: Root-Login mit Passwort
r=§(grep -hiE '^[[:space:]]*PermitRootLogin' /etc/ssh/sshd_config /etc/ssh/sshd_config.d/*.conf 2>/dev/null | head -1 | awk '{print tolower(§2)}')
if [ "§r" = "yes" ]; then o rootlogin 1 yes; else o rootlogin 0 "§{r:-default}"; fi
# Swap-Auslastung
sw=§(awk '/SwapTotal/{t=§2} /SwapFree/{f=§2} END{if(t>0) printf "%d", (t-f)*100/t; else print -1}' /proc/meminfo)
if [ "§sw" -ge 80 ]; then o swap 1 §sw; else o swap 0 §sw; fi
echo '@@DONE@@'
""".replace('§', '$')

/** Reparaturen (laufen mit sudo) – nur für Prüfpunkte, die sich sinnvoll automatisch beheben lassen */
private fun fixCommand(c: Check): String? = when (c.id) {
    "disk" -> "export LC_ALL=C; df -h / | tail -1; apt-get clean; apt-get -y autoremove --purge; journalctl --vacuum-size=100M; " +
        "rm -rf /var/tmp/* 2>/dev/null; find /home -maxdepth 3 -type d -name .picommand-trash -exec rm -rf {} + 2>/dev/null; " +
        "command -v docker >/dev/null && docker image prune -f; echo; df -h / | tail -1"
    "failed" -> c.value.trim().split(' ').filter { it.isNotBlank() }.joinToString("; ") { de.firemay.picommand.ssh.shQuote(it).let { u -> "systemctl reset-failed -- $u; systemctl restart -- $u" } } +
        "; sleep 2; systemctl --failed --no-pager"
    "reboot" -> "nohup sh -c 'sleep 2; reboot' >/dev/null 2>&1 & echo 'Neustart in 2 Sekunden'"
    "ntp" -> "timedatectl set-ntp true && systemctl restart systemd-timesyncd 2>/dev/null; sleep 3; timedatectl status"
    "journal" -> "mkdir -p /etc/systemd/journald.conf.d && printf '[Journal]\\nSystemMaxUse=100M\\n' > /etc/systemd/journald.conf.d/picommand.conf && " +
        "systemctl restart systemd-journald && journalctl --vacuum-size=100M && journalctl --disk-usage"
    "updates", "aptage" -> "export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get -y -o Dpkg::Options::=--force-confold upgrade"
    "rootlogin" -> "mkdir -p /etc/ssh/sshd_config.d && printf 'PermitRootLogin prohibit-password\\n' > /etc/ssh/sshd_config.d/09-picommand-root.conf && " +
        "sshd -t && (systemctl reload ssh 2>/dev/null || systemctl reload sshd) && echo OK"
    else -> null
}

private fun title(c: Check) = when (c.id) {
    "power" -> tr("Stromversorgung")
    "throttle" -> tr("Leistungsdrosselung")
    "temp" -> tr("Temperatur")
    "disk" -> tr("Speicherplatz")
    "mem" -> tr("Arbeitsspeicher")
    "failed" -> tr("Dienste")
    "sderr" -> tr("SD-Karte / Datenträger")
    "reboot" -> tr("Neustart")
    "ntp" -> tr("Uhrzeit")
    "journal" -> tr("Systemprotokoll")
    "updates" -> tr("Updates")
    "aptage" -> tr("Paketlisten")
    "rootlogin" -> tr("SSH-Sicherheit")
    "swap" -> tr("Auslagerung (Swap)")
    else -> c.id
}

/** Ergebnistext und Tipp in Alltagssprache */
private fun text(c: Check): String = when (c.id) {
    "power" -> when (c.level) {
        2 -> tr("Unterspannung JETZT! Das Netzteil ist zu schwach oder das Kabel zu dünn. Das kann Abstürze und kaputte SD-Karten verursachen. Tipp: offizielles Netzteil verwenden (Pi 5: 27 W, Pi 4: 15 W).")
        1 -> tr("Seit dem letzten Start gab es Unterspannung. Netzteil und Kabel prüfen, besonders wenn USB-Geräte angeschlossen sind.")
        else -> tr("Stromversorgung in Ordnung.")
    }
    "throttle" -> when (c.level) {
        2 -> tr("Der Pi bremst sich gerade selbst (Hitze oder zu wenig Strom). Kühlkörper oder Lüfter helfen.")
        1 -> tr("Seit dem Start wurde der Pi zeitweise gedrosselt. Bei Dauerlast an Kühlung denken.")
        else -> tr("Keine Drosselung.")
    }
    "temp" -> when (c.level) {
        2 -> tr("${c.value} °C – sehr heiß. Ab 85 °C drosselt der Pi stark. Kühlung verbessern!")
        1 -> tr("${c.value} °C – warm. Für Dauerbetrieb wäre ein Kühlkörper oder Lüfter gut.")
        else -> tr("${c.value} °C – alles im grünen Bereich.")
    }
    "disk" -> when (c.level) {
        2 -> tr("${c.value} % belegt – fast voll! Volle Speicher führen zu Abstürzen. „Aufräumen“ löscht Paket-Zwischenspeicher, alte Protokolle und ungenutzte Docker-Images.")
        1 -> tr("${c.value} % belegt. Ein Aufräumen schafft meist einiges an Platz.")
        else -> tr("${c.value} % belegt.")
    }
    "mem" -> when (c.level) {
        2 -> tr("Nur noch ${c.value} % frei. Programme könnten beendet werden. Prüfe unter „Prozesse“, was so viel braucht.")
        1 -> tr("${c.value} % frei – etwas knapp.")
        else -> tr("${c.value} % frei.")
    }
    "failed" -> if (c.level > 0) tr("Abgestürzt: ${c.value.trim()}. „Reparieren“ startet sie neu. Hilft das nicht, unter „Logs“ nachsehen.") else tr("Alle Dienste laufen.")
    "sderr" -> if (c.level > 0) tr("${c.value} Lese-/Schreibfehler im Kernel-Protokoll. Die SD-Karte oder das Laufwerk könnte kaputtgehen – bitte bald ein Backup machen und die Karte tauschen.") else tr("Keine Datenträgerfehler gefunden.")
    "reboot" -> if (c.level > 0) tr("Nach Updates ist ein Neustart nötig, damit alles wirksam wird.") else tr("Kein Neustart nötig.")
    "ntp" -> if (c.level > 0) tr("Die Uhrzeit ist nicht mit dem Internet abgeglichen. Falsche Zeit stört Updates und Zertifikate.") else tr("Uhrzeit wird automatisch gestellt.")
    "journal" -> if (c.level > 0) tr("Das Systemprotokoll belegt ${c.value}. „Reparieren“ begrenzt es dauerhaft auf 100 MB – schont die SD-Karte.") else tr("Protokollgröße: ${c.value}.")
    "updates" -> if (c.level > 0) tr("${c.value} Updates ausstehend. Regelmäßige Updates schließen Sicherheitslücken.") else if (c.value == "0") tr("System ist aktuell.") else tr("${c.value} Updates ausstehend.")
    "aptage" -> if (c.level > 0) tr("Seit ${c.value} Tagen nicht nach Updates gesucht.") else tr("Paketlisten sind aktuell.")
    "rootlogin" -> if (c.level > 0) tr("Root darf sich per SSH mit Passwort anmelden – ein beliebtes Angriffsziel. „Reparieren“ erlaubt Root nur noch mit Schlüssel.") else tr("Root-Anmeldung ist abgesichert.")
    "swap" -> if (c.level > 0) tr("Auslagerung zu ${c.value} % belegt – der Arbeitsspeicher reicht nicht, das macht den Pi langsam und belastet die SD-Karte.")
        else if (c.value == "-1") tr("Keine Auslagerung eingerichtet.") else tr("Auslagerung zu ${c.value} % belegt.")
    else -> c.value
}

private fun fixLabel(id: String) = when (id) {
    "disk" -> tr("Aufräumen")
    "reboot" -> tr("Jetzt neu starten")
    "updates", "aptage" -> tr("Updates installieren")
    else -> tr("Reparieren")
}

@Composable
fun DoctorScreen(device: Device, onBack: () -> Unit) {
    val client = SshManager.get(device)
    val scope = rememberCoroutineScope()
    var checks by remember { mutableStateOf<List<Check>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var output by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var running by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Check?>(null) }

    LaunchedEffect(refresh) {
        loading = true
        try {
            val r = client.exec(DOCTOR_SH.trimIndent(), 90_000)
            checks = r.out.lines().filter { it.count { ch -> ch == '|' } >= 2 }.map {
                val p = it.split('|', limit = 3)
                Check(p[0], p[1].toIntOrNull() ?: 0, p[2])
            }.filter { !(device.isLibreElec && it.id in setOf("updates", "aptage", "rootlogin")) }
                .sortedWith(compareByDescending<Check> { it.level })
            error = if (checks.isEmpty()) r.text.ifBlank { tr("Keine Ergebnisse") } else null
        } catch (e: Exception) {
            error = friendlyError(e)
        }
        loading = false
    }

    fun fix(c: Check) {
        val cmd = fixCommand(c) ?: return
        output = fixLabel(c.id) + " – " + title(c) to null
        running = true
        scope.launch {
            val text = try {
                val r = client.exec(client.sudo(cmd), 30 * 60_000)
                r.text.ifBlank { tr("Erledigt.") }
            } catch (e: Exception) { tr("Fehler: ") + friendlyError(e) }
            output = output?.first.orEmpty() to text
            running = false
            if (c.id != "reboot") refresh++
        }
    }

    val worst = checks.maxOfOrNull { it.level } ?: 0
    val problems = checks.count { it.level == 2 }
    val hints = checks.count { it.level == 1 }

    PiScaffold(
        title = tr("Pi-Doktor"),
        subtitle = device.displayName,
        onBack = onBack,
        actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, tr("Erneut prüfen")) } }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { ErrorCard(it, Modifier.padding(12.dp)) }
            LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (checks.isNotEmpty()) item {
                    val color = when (worst) { 2 -> Danger; 1 -> Amber; else -> PiGreen }
                    Card(colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.15f))) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(22.dp).background(color, CircleShape))
                            Column(Modifier.padding(start = 14.dp)) {
                                Text(
                                    when (worst) { 2 -> tr("Handlungsbedarf"); 1 -> tr("Kleinigkeiten"); else -> tr("Alles gesund") },
                                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    if (worst == 0) tr("${checks.size} Prüfungen bestanden.")
                                    else tr("$problems Probleme, $hints Hinweise, ${checks.count { it.level == 0 }} in Ordnung"),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
                items(checks, key = { it.id }) { c ->
                    val color = when (c.level) { 2 -> Danger; 1 -> Amber; else -> PiGreen }
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp)) {
                            Box(Modifier.padding(top = 5.dp).size(12.dp).background(color, CircleShape))
                            Column(Modifier.padding(start = 12.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(title(c), fontWeight = FontWeight.SemiBold)
                                Text(text(c), style = MaterialTheme.typography.bodySmall, color = if (c.level == 0) Muted else Color.Unspecified)
                                if (c.level > 0 && fixCommand(c) != null) {
                                    OutlinedButton(enabled = !running, onClick = { confirm = c }) { Text(fixLabel(c.id)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    confirm?.let { c ->
        ConfirmDialog(
            fixLabel(c.id) + "?",
            when (c.id) {
                "disk" -> tr("Löscht den Paket-Zwischenspeicher, nicht mehr benötigte Pakete, Protokolle über 100 MB, temporäre Dateien, den PiCommand-Papierkorb und ungenutzte Docker-Images. Deine eigenen Dateien bleiben unangetastet.")
                "updates", "aptage" -> tr("Installiert alle ausstehenden Updates. Das kann einige Minuten dauern.")
                "reboot" -> tr("Der Pi startet neu und ist kurz nicht erreichbar.")
                else -> text(c)
            },
            fixLabel(c.id),
            onConfirm = { confirm = null; fix(c) }, onDismiss = { confirm = null }
        )
    }
    output?.let { (t, text) -> OutputDialog(t, text, running, onDismiss = { if (!running) output = null }) }
}
