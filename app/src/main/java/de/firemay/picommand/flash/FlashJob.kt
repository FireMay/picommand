package de.firemay.picommand.flash

import android.content.Context
import android.net.Uri
import de.firemay.picommand.i18n.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

/** Ein Betriebssystem-Abbild aus der offiziellen Liste */
data class OsImage(
    val name: String, val description: String, val url: String,
    val downloadSize: Long, val extractSize: Long, val sha256: String, val releaseDate: String
)

/** Einstellungen für den ersten Start */
data class FirstBoot(
    val hostname: String, val user: String, val password: String,
    val ssid: String, val wifiPassword: String, val country: String,
    val timezone: String, val keymap: String, val sshKey: String = ""
)

object OsCatalog {
    private const val LIST = "https://downloads.raspberrypi.com/os_list_imagingutility_v4.json"

    val fallback = listOf(
        OsImage("Raspberry Pi OS Lite (64-bit)", "Ohne Desktop – ideal für Server, Home Assistant, Docker", "https://downloads.raspberrypi.com/raspios_lite_arm64_latest", 0, 0, "", ""),
        OsImage("Raspberry Pi OS (64-bit)", "Mit Desktop", "https://downloads.raspberrypi.com/raspios_arm64_latest", 0, 0, "", ""),
        OsImage("Raspberry Pi OS Lite (32-bit)", "Für ältere Modelle (Pi Zero, Pi 1/2)", "https://downloads.raspberrypi.com/raspios_lite_armhf_latest", 0, 0, "", "")
    )

    /** Raspberry-Pi-OS-Einträge aus der offiziellen Imager-Liste */
    fun load(): List<OsImage> {
        val c = URL(LIST).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "PiCommand")
        val json = c.inputStream.bufferedReader().use { it.readText() }
        val list = JSONObject(json).optJSONArray("os_list") ?: JSONArray()
        val out = mutableListOf<OsImage>()
        fun walk(a: JSONArray, depth: Int) {
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val url = o.optString("url")
                val name = o.optString("name")
                if (url.endsWith(".img.xz") && name.startsWith("Raspberry Pi OS")) {
                    out += OsImage(name, o.optString("description"), url, o.optLong("image_download_size"),
                        o.optLong("extract_size"), o.optString("image_download_sha256"), o.optString("release_date"))
                }
                if (depth < 2) o.optJSONArray("subitems")?.let { walk(it, depth + 1) }
            }
        }
        walk(list, 0)
        return out.distinctBy { it.url }.ifEmpty { fallback }
    }
}

/** Zähler + SHA-256 über die heruntergeladenen (komprimierten) Bytes */
private class CountingStream(inp: InputStream, private val digest: MessageDigest?) : FilterInputStream(inp) {
    @Volatile var count = 0L
    override fun read(): Int { val b = super.read(); if (b >= 0) { count++; digest?.update(b.toByte()) }; return b }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val n = super.read(b, off, len)
        if (n > 0) { count += n; digest?.update(b, off, n) }
        return n
    }
}

/**
 * Schreibt ein Abbild auf eine SD-Karte im USB-Kartenleser und richtet den ersten Start ein.
 * Läuft unabhängig vom Bildschirm weiter (solange die App lebt).
 */
object FlashJob {
    data class State(
        val phase: String = "idle",          // idle, write, verify, configure, done, error
        val written: Long = 0, val total: Long = 0,
        val downloaded: Long = 0, val downloadTotal: Long = 0,
        val speed: Double = 0.0,               // MB/s
        val message: String = "",
        val error: String? = null
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val running get() = job?.isActive == true

    /** Einstellungen + privater Schlüssel des laufenden Vorgangs – überleben das Verlassen des Bildschirms */
    @Volatile var pendingConfig: FirstBoot? = null
    @Volatile var pendingKey: String = ""

    fun reset() { if (!running) _state.value = State() }

    fun cancel() { job?.cancel(); _state.value = _state.value.copy(phase = "error", error = tr("Abgebrochen – die Karte ist unvollständig und muss neu beschrieben werden.")) }

    /**
     * @param image Abbild aus dem Netz (oder null für [localUri])
     * @param localUri eigene Datei (.img, .img.xz, .img.gz, .zip)
     * @param config Einstellungen für den ersten Start (null = nicht einrichten)
     * @param onlyConfigure nur einrichten, nichts schreiben (Karte schon bespielt)
     */
    fun start(context: Context, msc: UsbMsc, image: OsImage?, localUri: Uri?, config: FirstBoot?, verify: Boolean, onlyConfigure: Boolean) {
        if (running) return
        _state.value = State(phase = if (onlyConfigure) "configure" else "write")
        job = scope.launch {
            try {
                if (!onlyConfigure) {
                    val hash = write(context, msc, image, localUri)
                    if (verify && coroutineContext.isActive) verifyCard(msc, hash.first, hash.second)
                }
                msc.sync()
                if (config != null) {
                    _state.value = _state.value.copy(phase = "configure", message = tr("Richte den ersten Start ein …"))
                    configure(msc, config)
                    msc.sync()
                }
                _state.value = _state.value.copy(phase = "done", message = "")
            } catch (e: Throwable) {
                if (_state.value.phase != "error") _state.value = _state.value.copy(phase = "error", error = e.message ?: e.toString())
            } finally {
                runCatching { msc.close() }
            }
        }
    }

    /** Schreibt das Abbild. Rückgabe: (Länge, SHA-256) der geschriebenen Daten für die Prüfung. */
    private suspend fun write(context: Context, msc: UsbMsc, image: OsImage?, localUri: Uri?): Pair<Long, ByteArray> {
        val sha = if (image != null && image.sha256.length == 64) MessageDigest.getInstance("SHA-256") else null
        var dlTotal = 0L
        val raw: InputStream = if (localUri != null) {
            context.contentResolver.openInputStream(localUri) ?: throw IOException(tr("Datei nicht lesbar"))
        } else {
            val c = URL(image!!.url).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000; c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", "PiCommand")
            c.instanceFollowRedirects = true
            if (c.responseCode !in 200..299) throw IOException(tr("Download fehlgeschlagen (HTTP ${c.responseCode})"))
            dlTotal = c.contentLengthLong.takeIf { it > 0 } ?: image.downloadSize
            c.inputStream
        }
        val counting = CountingStream(BufferedInputStream(raw, 1 shl 20), sha)
        val stream = openDecompressed(counting)
        val total = image?.extractSize ?: 0L
        if (total > 0 && total > msc.capacityBytes) throw IOException(tr("Die Karte ist zu klein (${msc.capacityBytes / 1_000_000_000} GB) für dieses System."))
        val outSha = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(4 shl 20)
        var lba = 0L
        var written = 0L
        val t0 = System.currentTimeMillis()
        stream.use { s ->
            while (true) {
                if (!coroutineContext.isActive) throw IOException(tr("Abgebrochen"))
                var fill = 0
                while (fill < buf.size) {
                    val n = s.read(buf, fill, buf.size - fill)
                    if (n < 0) break
                    fill += n
                }
                if (fill == 0) break
                outSha.update(buf, 0, fill)
                val blocks = (fill + 511) / 512
                if (fill % 512 != 0) java.util.Arrays.fill(buf, fill, blocks * 512, 0)
                if ((lba + blocks) > msc.blocks) throw IOException(tr("Die Karte ist zu klein für dieses System."))
                msc.write(lba, buf, 0, blocks)
                lba += blocks
                written += fill
                val secs = (System.currentTimeMillis() - t0) / 1000.0
                _state.value = _state.value.copy(
                    written = written, total = total, downloaded = counting.count, downloadTotal = dlTotal,
                    speed = if (secs > 0) written / 1_000_000.0 / secs else 0.0,
                    message = tr("Schreibe …")
                )
                if (fill < buf.size) break
            }
        }
        if (written == 0L) throw IOException(tr("Leeres Abbild"))
        if (sha != null && image != null) {
            val got = sha.digest().joinToString("") { "%02x".format(it) }
            if (!got.equals(image.sha256, true)) throw IOException(tr("Prüfsumme des Downloads stimmt nicht – bitte erneut versuchen."))
        }
        return written to outSha.digest()
    }

    /** Erkennt xz / gzip / zip anhand der ersten Bytes */
    private fun openDecompressed(inp: InputStream): InputStream {
        val b = BufferedInputStream(inp, 1 shl 16)
        b.mark(8)
        val h = ByteArray(6)
        val n = b.read(h)
        b.reset()
        return when {
            n >= 6 && h[0] == 0xFD.toByte() && h[1] == '7'.code.toByte() && h[2] == 'z'.code.toByte() && h[3] == 'X'.code.toByte() ->
                org.tukaani.xz.XZInputStream(b, -1)
            n >= 2 && h[0] == 0x1F.toByte() && h[1] == 0x8B.toByte() -> GZIPInputStream(b, 1 shl 16)
            n >= 4 && h[0] == 'P'.code.toByte() && h[1] == 'K'.code.toByte() -> {
                val z = ZipInputStream(b)
                while (true) {
                    val e = z.nextEntry ?: throw IOException(tr("Kein .img in der ZIP-Datei"))
                    if (!e.isDirectory && e.name.endsWith(".img", true)) break
                }
                z
            }
            else -> b
        }
    }

    private suspend fun verifyCard(msc: UsbMsc, length: Long, expected: ByteArray) {
        val sha = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(4 shl 20)
        var pos = 0L
        val t0 = System.currentTimeMillis()
        while (pos < length) {
            if (!coroutineContext.isActive) throw IOException(tr("Abgebrochen"))
            val n = minOf(buf.size.toLong(), length - pos).toInt()
            val blocks = (n + 511) / 512
            msc.read(pos / 512, buf, 0, blocks)
            sha.update(buf, 0, n)
            pos += n
            val secs = (System.currentTimeMillis() - t0) / 1000.0
            _state.value = _state.value.copy(phase = "verify", written = pos, total = length,
                speed = if (secs > 0) pos / 1_000_000.0 / secs else 0.0, message = tr("Prüfe …"))
        }
        if (!sha.digest().contentEquals(expected)) throw IOException(tr("Prüfung fehlgeschlagen: Die Karte hat nicht alles korrekt gespeichert. Bitte eine andere Karte oder einen anderen Kartenleser versuchen."))
    }

    // ---------------- Erster Start ----------------

    private fun yq(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    private fun tq(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun configure(msc: UsbMsc, c: FirstBoot) {
        val fs = Fat32.openFirstFatPartition(msc)
        val hash = Sha512Crypt.hash(c.password)
        if (fs.exists("user-data")) {
            // Raspberry Pi OS ab Trixie: cloud-init
            val ud = buildString {
                appendLine("#cloud-config")
                appendLine("# Erstellt von PiCommand")
                appendLine("hostname: ${c.hostname}")
                appendLine("manage_etc_hosts: true")
                if (c.timezone.isNotBlank()) appendLine("timezone: ${c.timezone}")
                if (c.keymap.isNotBlank()) { appendLine("keyboard:"); appendLine("  model: pc105"); appendLine("  layout: ${yq(c.keymap)}") }
                appendLine("users:")
                appendLine("  - name: ${c.user}")
                appendLine("    groups: users,adm,dialout,audio,netdev,video,plugdev,cdrom,games,input,gpio,spi,i2c,render,sudo")
                appendLine("    shell: /bin/bash")
                appendLine("    lock_passwd: false")
                appendLine("    passwd: ${yq(hash)}")
                appendLine("    sudo: ALL=(ALL) NOPASSWD:ALL")
                if (c.sshKey.isNotBlank()) { appendLine("    ssh_authorized_keys:"); appendLine("      - ${yq(c.sshKey.trim())}") }
                appendLine("ssh_pwauth: true")
                appendLine("enable_ssh: true")
                appendLine("runcmd:")
                appendLine("  - [ systemctl, enable, --now, ssh ]")
            }
            fs.writeText("user-data", ud)
            if (c.ssid.isNotBlank()) {
                fs.writeText("network-config", buildString {
                    appendLine("network:")
                    appendLine("  version: 2")
                    appendLine("  wifis:")
                    appendLine("    renderer: NetworkManager")
                    appendLine("    wlan0:")
                    appendLine("      dhcp4: true")
                    appendLine("      regulatory-domain: ${yq(c.country)}")
                    appendLine("      access-points:")
                    appendLine("        ${yq(c.ssid)}:")
                    appendLine("          password: ${yq(c.wifiPassword)}")
                    appendLine("      optional: true")
                })
            }
        } else {
            // Bookworm und älter: custom.toml (raspberrypi-sys-mods) + userconf.txt/ssh als Rückfall
            fs.writeText("custom.toml", buildString {
                appendLine("# Erstellt von PiCommand")
                appendLine("config_version = 1")
                appendLine()
                appendLine("[system]")
                appendLine("hostname = ${tq(c.hostname)}")
                appendLine()
                appendLine("[user]")
                appendLine("name = ${tq(c.user)}")
                appendLine("password = ${tq(hash)}")
                appendLine("password_encrypted = true")
                appendLine()
                appendLine("[ssh]")
                appendLine("enabled = true")
                appendLine("password_authentication = true")
                if (c.sshKey.isNotBlank()) appendLine("authorized_keys = [ ${tq(c.sshKey.trim())} ]")
                if (c.ssid.isNotBlank()) {
                    appendLine()
                    appendLine("[wlan]")
                    appendLine("ssid = ${tq(c.ssid)}")
                    appendLine("password = ${tq(c.wifiPassword)}")
                    appendLine("password_encrypted = false")
                    appendLine("hidden = false")
                    appendLine("country = ${tq(c.country)}")
                }
                appendLine()
                appendLine("[locale]")
                if (c.keymap.isNotBlank()) appendLine("keymap = ${tq(c.keymap)}")
                if (c.timezone.isNotBlank()) appendLine("timezone = ${tq(c.timezone)}")
            })
            fs.writeText("userconf.txt", "${c.user}:$hash\n")
            fs.writeText("ssh", "")
            if (c.ssid.isNotBlank()) {
                fs.writeText("wpa_supplicant.conf", buildString {
                    appendLine("country=${c.country}")
                    appendLine("ctrl_interface=DIR=/var/run/wpa_supplicant GROUP=netdev")
                    appendLine("update_config=1")
                    appendLine("network={")
                    appendLine("    ssid=${tq(c.ssid)}")
                    appendLine("    psk=${tq(c.wifiPassword)}")
                    appendLine("}")
                })
            }
        }
    }

    /** Prüft, ob die Karte schon ein Raspberry-Pi-System hat (für „nur einrichten“) */
    fun looksLikePiCard(msc: UsbMsc): Boolean = runCatching {
        val fs = Fat32.openFirstFatPartition(msc)
        fs.exists("cmdline.txt") && fs.exists("config.txt")
    }.getOrDefault(false)
}
