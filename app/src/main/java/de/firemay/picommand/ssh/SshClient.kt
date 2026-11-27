package de.firemay.picommand.ssh

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import de.firemay.picommand.data.Device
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

fun shQuote(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"

class SshClient(val device: Device) {
    private var session: Session? = null
    private val lock = Mutex()

    private fun createSession(): Session {
        val jsch = JSch()
        if (device.privateKey.isNotBlank()) {
            val pass = device.keyPassphrase.takeIf { it.isNotEmpty() }?.toByteArray()
            jsch.addIdentity("key-${device.id}", device.privateKey.trim().toByteArray(), null, pass)
        }
        val s = jsch.getSession(device.user, device.host, device.port)
        if (device.password.isNotEmpty()) s.setPassword(device.password)
        val cfg = Properties()
        cfg.setProperty("StrictHostKeyChecking", "no")
        cfg.setProperty("PreferredAuthentications", "publickey,password,keyboard-interactive")
        s.setConfig(cfg)
        s.setServerAliveInterval(15000)
        s.connect(10000)
        return s
    }

    suspend fun session(): Session = lock.withLock {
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

    suspend fun execBytes(command: String, timeoutMs: Long = 30_000): Pair<ByteArray, ExecResult> =
        withContext(Dispatchers.IO) {
            withRetry { s ->
                val ch = s.openChannel("exec") as ChannelExec
                ch.setCommand(command)
                ch.setInputStream(null)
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
                        if (timedOut) "\n(Zeitüberschreitung)" else ""
                bytes to ExecResult(String(bytes, Charsets.UTF_8), errText, code)
            }
        }

    suspend fun exec(command: String, timeoutMs: Long = 30_000): ExecResult =
        execBytes(command, timeoutMs).second

    /** Führt ein Skript aus den App-Assets mit Argumenten aus. */
    suspend fun script(name: String, vararg args: String, timeoutMs: Long = 30_000): ExecResult =
        exec(scriptCommand(name, *args), timeoutMs)

    fun scriptCommand(name: String, vararg args: String): String =
        "sh -c " + shQuote(Scripts.get(name)) + " sh " + args.joinToString(" ") { shQuote(it) }

    fun pythonCommand(name: String, vararg args: String): String =
        device.python + " -c " + shQuote(Scripts.get(name)) + " " + args.joinToString(" ") { shQuote(it) }

    /** Baut einen sudo-Aufruf. Mit Passwort wird es per stdin übergeben, sonst passwortloses sudo. */
    fun sudo(command: String): String =
        if (device.password.isNotEmpty())
            "echo " + shQuote(device.password) + " | sudo -S -p '' sh -c " + shQuote(command)
        else
            "sudo -n sh -c " + shQuote(command)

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
            ch.setPtyType("xterm")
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
        if (existing != null && sameConnection(existing.device, device)) return existing
        existing?.disconnect()
        val c = SshClient(device)
        clients[device.id] = c
        return c
    }

    private fun sameConnection(a: Device, b: Device) =
        a.host == b.host && a.port == b.port && a.user == b.user && a.password == b.password &&
                a.privateKey == b.privateKey && a.keyPassphrase == b.keyPassphrase && a.python == b.python

    fun disconnect(id: String) {
        clients.remove(id)?.disconnect()
    }
}

suspend fun isReachable(host: String, port: Int, timeoutMs: Int = 1500): Boolean =
    withContext(Dispatchers.IO) {
        try {
            Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
            true
        } catch (e: Exception) {
            false
        }
    }

fun friendlyError(e: Throwable): String {
    val msg = e.message ?: e.javaClass.simpleName
    val cause = e.cause
    return when {
        msg.contains("Auth fail", true) || msg.contains("Auth cancel", true) ->
            "Anmeldung fehlgeschlagen – Benutzer, Passwort oder Schlüssel prüfen."
        cause is UnknownHostException || e is UnknownHostException ->
            "Host nicht gefunden – IP-Adresse oder Hostname prüfen."
        cause is SocketTimeoutException || msg.contains("timeout", true) ->
            "Zeitüberschreitung – ist der Pi eingeschaltet und im selben Netz?"
        msg.contains("Connection refused", true) ->
            "Verbindung abgelehnt – ist SSH auf dem Pi aktiviert (raspi-config)?"
        else -> msg
    }
}
