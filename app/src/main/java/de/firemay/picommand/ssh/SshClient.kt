package de.firemay.picommand.ssh

import de.firemay.picommand.i18n.tr

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import de.firemay.picommand.data.Device
import de.firemay.picommand.data.DeviceStore
import de.firemay.picommand.demo.DemoPi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

data class ExecResult(val out: String, val err: String, val code: Int) {
    val ok: Boolean get() = code == 0
    val text: String get() = (out + (if (err.isNotBlank()) "\n" + err else "")).trim()
}

/**
 * Beantwortet "keyboard-interactive" genau EINMAL mit dem gespeicherten Passwort.
 * Wiederholte Versuche mit einem falschen Passwort würden sonst zu
 * "Too many authentication failures" führen.
 */
private class PasswordUserInfo(private val pw: String, private val confirmHostKey: () -> Boolean) : UserInfo, UIKeyboardInteractive {
    private var kbdAnswered = false
    override fun getPassphrase(): String? = null
    override fun getPassword(): String? = pw.ifEmpty { null }
    // Passwort wird bereits per setPassword() einmal gesendet – keine Wiederholung
    override fun promptPassword(message: String?): Boolean = false
    override fun promptPassphrase(message: String?): Boolean = false
    /** JSch fragt hier nur bei einem unbekannten Host-Schlüssel – vor der Anmeldung */
    override fun promptYesNo(message: String?): Boolean = confirmHostKey()
    override fun showMessage(message: String?) {}
    override fun promptKeyboardInteractive(
        destination: String?, name: String?, instruction: String?,
        prompt: Array<String>?, echo: BooleanArray?
    ): Array<String>? {
        if (pw.isEmpty() || prompt == null || kbdAnswered) return null
        kbdAnswered = true
        return Array(prompt.size) { pw }
    }
}

/** Speichert einen neu gelernten Host-Schlüssel beim Gerät (falls es schon gespeichert ist). */
fun defaultHostKeySaver(device: Device): (String, String) -> Unit = { key, type ->
    DeviceStore.update(device.id) { d -> if (d.hostKey.isEmpty()) d.copy(hostKey = key, hostKeyType = type) else d }
}

class SshClient(val device: Device, private val onHostKeyLearned: ((String, String) -> Unit)? = defaultHostKeySaver(device)) {
    private var session: Session? = null
    private val lock = Mutex()

    /** Aktuell vertrauter Host-Schlüssel (Base64). Leer = beim nächsten Verbinden merken. */
    @Volatile var pinnedKey: String = device.hostKey
        private set

    private fun createSession(): Session {
        val jsch = JSch()
        val repo = PinnedHostKeyRepository(pinnedKey)
        jsch.setHostKeyRepository(repo)
        if (device.privateKey.isNotBlank()) {
            val pass = device.keyPassphrase.takeIf { it.isNotEmpty() }?.toByteArray()
            jsch.addIdentity("key-${device.id}", device.privateKey.trim().toByteArray(), null, pass)
        }
        val target = effectiveHostBlocking(device)
        val s = jsch.getSession(device.user, de.firemay.picommand.demo.Demo.remapHost(target), de.firemay.picommand.demo.Demo.remapPort(target, device.port))
        // Umlaute in die übliche (zusammengesetzte) Form bringen – manche Tastaturen liefern sie zerlegt
        if (device.password.isNotEmpty()) s.setPassword(java.text.Normalizer.normalize(device.password, java.text.Normalizer.Form.NFC))
        // Liefert das Passwort auch für "keyboard-interactive" (manche Pis/PAM-Setups verlangen das)
        var declined = false
        s.userInfo = PasswordUserInfo(device.password) {
            val ok = de.firemay.picommand.demo.Demo.isDemoHost(target) ||
                HostKeyPrompt.ask(device.displayName, target, repo.seenType, HostKeyUtil.fingerprint(repo.seenKey ?: ""))
            declined = !ok
            ok
        }
        val cfg = Properties()
        cfg.setProperty("StrictHostKeyChecking", if (pinnedKey.isEmpty()) "ask" else "yes")
        cfg.setProperty("PreferredAuthentications", "publickey,password,keyboard-interactive")
        s.setConfig(cfg)
        s.setServerAliveInterval(15000)
        s.setServerAliveCountMax(3)
        try {
            s.connect(10000)
        } catch (e: JSchException) {
            if (repo.lastResult == HostKeyRepository.CHANGED) {
                throw HostKeyChangedException(
                    device.host,
                    HostKeyUtil.fingerprint(pinnedKey),
                    HostKeyUtil.fingerprint(repo.seenKey ?: "")
                )
            }
            if (declined) throw HostKeyNotConfirmedException()
            throw e
        }
        val seen = repo.seenKey
        if (pinnedKey.isEmpty() && seen != null) {
            pinnedKey = seen
            onHostKeyLearned?.invoke(seen, repo.seenType)
        }
        return s
    }

    suspend fun session(): Session = lock.withLock {
        if (DemoPi.isDemo(device)) throw java.io.IOException(tr("Das geht in der Demo nicht, sondern nur mit einem echten Pi."))
        val current = session
        if (current != null && current.isConnected) {
            current
        } else {
            val created = withContext(Dispatchers.IO) { createSession() }
            session = created
            created
        }
    }

    private suspend fun <T> withRetry(block: suspend (Session) -> T): T {
        val first = session()
        return try {
            block(first)
        } catch (e: JSchException) {
            // Verbindung evtl. abgerissen -> einmal neu verbinden
            lock.withLock {
                runCatching { session?.disconnect() }
                session = null
            }
            block(session())
        }
    }

    /** [secret]: Befehl enthält Vertrauliches und soll auf dem Pi nicht in der Prozessliste stehen (bei sudo immer so) */
    suspend fun execBytes(command: String, timeoutMs: Long = 30_000, secret: Boolean = false): Pair<ByteArray, ExecResult> =
        if (DemoPi.isDemo(device)) {
            kotlinx.coroutines.delay(150)
            DemoPi.answer(command).let { it.out.toByteArray() to it }
        } else withContext(Dispatchers.IO) {
            withRetry { s ->
                val ch = s.openChannel("exec") as ChannelExec
                if (secret || SecretShell.needsStdin(command)) {
                    ch.setCommand(SecretShell.REMOTE)
                    ch.setInputStream(java.io.ByteArrayInputStream(SecretShell.stdin(device.password, command)))
                } else {
                    ch.setCommand(command)
                    ch.setInputStream(null)
                }
                val out = ByteArrayOutputStream()
                val err = ByteArrayOutputStream()
                ch.setOutputStream(out)
                ch.setErrStream(err)
                ch.connect(10_000)
                val start = System.currentTimeMillis()
                var timedOut = false
                while (!ch.isClosed) {
                    if (System.currentTimeMillis() - start > timeoutMs) {
                        timedOut = true
                        break
                    }
                    Thread.sleep(15)
                }
                Thread.sleep(10)
                val code = if (timedOut) -2 else ch.exitStatus
                ch.disconnect()
                val bytes = out.toByteArray()
                val errText = String(err.toByteArray(), Charsets.UTF_8) +
                        if (timedOut) tr("\n(Zeitüberschreitung)") else ""
                bytes to ExecResult(String(bytes, Charsets.UTF_8), errText, code)
            }
        }

    suspend fun exec(command: String, timeoutMs: Long = 30_000, secret: Boolean = false): ExecResult =
        execBytes(command, timeoutMs, secret).second

    /** Führt ein Skript aus den App-Assets mit Argumenten aus. */
    suspend fun script(name: String, vararg args: String, timeoutMs: Long = 30_000): ExecResult =
        exec(scriptCommand(name, *args), timeoutMs)

    fun scriptCommand(name: String, vararg args: String): String =
        "sh -c " + shQuote(Scripts.get(name)) + " sh " + args.joinToString(" ") { shQuote(it) }

    fun pythonCommand(name: String, vararg args: String): String =
        device.python + " -c " + shQuote(Scripts.get(name)) + " " + args.joinToString(" ") { shQuote(it) }

    /** Baut einen sudo-Aufruf für [exec]. Passwort und Befehl stehen dabei nie in der Prozessliste (siehe [SecretShell]). */
    fun sudo(command: String): String = SecretShell.sudo(command, device.user, device.password.isNotEmpty())

    suspend fun <T> sftp(block: (ChannelSftp) -> T): T = withContext(Dispatchers.IO) {
        withRetry { s ->
            val ch = s.openChannel("sftp") as ChannelSftp
            ch.connect(10_000)
            try {
                block(ch)
            } finally {
                ch.disconnect()
            }
        }
    }

    suspend fun openShell(cols: Int, rows: Int): ChannelShell = withContext(Dispatchers.IO) {
        withRetry { s ->
            val ch = s.openChannel("shell") as ChannelShell
            ch.setPtyType("xterm-256color")
            ch.setPtySize(cols, rows, cols * 8, rows * 16)
            ch
        }
    }

    fun disconnect() {
        runCatching { session?.disconnect() }
        session = null
    }
}

object SshManager {
    private val clients = ConcurrentHashMap<String, SshClient>()

    fun get(device: Device): SshClient {
        val existing = clients[device.id]
        if (existing != null && sameConnection(existing.device, device) && existing.pinnedKey == device.hostKey) return existing
        existing?.disconnect()
        val c = SshClient(device)
        clients[device.id] = c
        return c
    }

    private fun sameConnection(a: Device, b: Device) =
        a.host == b.host && a.altHost == b.altHost && a.port == b.port && a.user == b.user && a.password == b.password &&
                a.privateKey == b.privateKey && a.keyPassphrase == b.keyPassphrase && a.python == b.python

    fun disconnect(id: String) {
        clients.remove(id)?.disconnect()
    }
}

/** Merkt sich pro Gerät, über welche Adresse es zuletzt erreichbar war (für die Anzeige) */
val activeHosts = java.util.concurrent.ConcurrentHashMap<String, String>()

private fun reachableBlocking(host: String, port: Int, timeoutMs: Int): Boolean =
    try { Socket().use { it.connect(InetSocketAddress(de.firemay.picommand.demo.Demo.remapHost(host), de.firemay.picommand.demo.Demo.remapPort(host, port)), timeoutMs) }; true } catch (e: Exception) { false }

/**
 * Wählt die Adresse: normale Adresse, wenn erreichbar, sonst die Adresse für unterwegs (z. B. Tailscale).
 * Ohne Zweitadresse wird immer [Device.host] genommen. Blockiert kurz – nur aus IO-Threads aufrufen.
 */
fun effectiveHostBlocking(device: Device): String {
    val alt = device.altHost.trim()
    if (alt.isEmpty() || alt == device.host) return device.host
    val host = when {
        reachableBlocking(device.host, device.port, 1500) -> device.host
        reachableBlocking(alt, device.port, 4000) -> alt
        else -> device.host
    }
    activeHosts[device.id] = host
    return host
}

/** Erreichbarkeit eines Geräts – prüft auch die Adresse für unterwegs */
suspend fun isReachable(device: Device, timeoutMs: Int = 1500): Boolean = withContext(Dispatchers.IO) {
    if (DemoPi.isDemo(device)) true
    else if (reachableBlocking(device.host, device.port, timeoutMs)) { activeHosts[device.id] = device.host; true }
    else if (device.altHost.isNotBlank() && reachableBlocking(device.altHost.trim(), device.port, timeoutMs + 2500)) {
        activeHosts[device.id] = device.altHost.trim(); true
    } else false
}

suspend fun isReachable(host: String, port: Int, timeoutMs: Int = 1500): Boolean =
    withContext(Dispatchers.IO) {
        try {
            Socket().use { it.connect(InetSocketAddress(de.firemay.picommand.demo.Demo.remapHost(host), de.firemay.picommand.demo.Demo.remapPort(host, port)), timeoutMs) }
            true
        } catch (e: Exception) {
            false
        }
    }

fun friendlyError(e: Throwable): String {
    val msg = e.message ?: e.javaClass.simpleName
    val cause = e.cause
    if (e is HostKeyChangedException) {
        return tr("ACHTUNG: Der Host-Schlüssel von ${e.host} hat sich geändert!\n") +
                tr("Gespeichert: ${e.expectedFingerprint}\nJetzt: ${e.actualFingerprint}\n\n") +
                tr("Wenn du den Pi neu aufgesetzt hast, setze den Schlüssel unter „Verbindung bearbeiten“ zurück. ") +
                tr("Andernfalls könnte sich ein anderes Gerät als dein Pi ausgeben – nicht verbinden!")
    }
    return when {
        msg.contains("Auth fail", true) || msg.contains("Auth cancel", true) ||
                msg.contains("Too many authentication failures", true) ->
            tr("Anmeldung fehlgeschlagen – Benutzer, Passwort oder Schlüssel prüfen (Groß-/Kleinschreibung beachten, z. B. „pi“ statt „Pi“).\n\nTechnische Details: $msg")
        msg.contains("EHOSTUNREACH", true) || msg.contains("No route to host", true) ||
                msg.contains("ENETUNREACH", true) || msg.contains("Network is unreachable", true) ->
            tr("Pi nicht erreichbar – ist er eingeschaltet und ist dein Handy im selben WLAN?")
        cause is UnknownHostException || e is UnknownHostException ->
            tr("Host nicht gefunden – IP-Adresse oder Hostname prüfen.")
        cause is SocketTimeoutException || msg.contains("timeout", true) ->
            tr("Zeitüberschreitung – ist der Pi eingeschaltet und im selben Netz?")
        msg.contains("Connection refused", true) ->
            tr("Verbindung abgelehnt – ist SSH auf dem Pi aktiviert (raspi-config)?")
        else -> msg
    }
}
