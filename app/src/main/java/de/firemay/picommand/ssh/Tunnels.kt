package de.firemay.picommand.ssh

import de.firemay.picommand.data.Device
import de.firemay.picommand.data.WebLink
import de.firemay.picommand.terminal.TerminalSessions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap

/**
 * Ein SSH-Tunnel (lokale Portweiterleitung): 127.0.0.1:localPort auf dem Handy
 * -> target:port aus Sicht des Pi. Eigene SSH-Verbindung, damit er unabhängig
 * von den anderen Funktionen bestehen bleibt. Reißt die Verbindung ab, wird sie
 * automatisch wiederhergestellt (gleicher lokaler Port, damit Browser-Tabs weiter gehen).
 */
class Tunnel(val device: Device, val link: WebLink, val localPort: Int) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var client: SshClient? = null
    val connected = MutableStateFlow(false)
    val startedAt = System.currentTimeMillis()

    val url: String get() = (if (link.https) "https" else "http") + "://127.0.0.1:$localPort" +
            (if (link.path.startsWith("/")) link.path else "/" + link.path)

    suspend fun open() {
        val c = SshClient(device)
        client = c
        val s = c.session()
        withContext(Dispatchers.IO) { s.setPortForwardingL("127.0.0.1", localPort, link.target, link.port) }
        connected.value = true
        scope.launch { watch() }
    }

    private suspend fun watch() {
        while (scope.isActive) {
            delay(10_000)
            val c = client ?: break
            // session() verbindet bei Abbruch neu – dann fehlt die Weiterleitung und wird neu angelegt
            connected.value = runCatching {
                val s = c.session()
                if (s.portForwardingL.isEmpty()) s.setPortForwardingL("127.0.0.1", localPort, link.target, link.port)
                true
            }.getOrDefault(false)
        }
    }

    fun close() {
        scope.cancel()
        runCatching { client?.disconnect() }
        connected.value = false
    }
}

object Tunnels {
    private val tunnels = ConcurrentHashMap<String, Tunnel>()
    val active = MutableStateFlow<List<Tunnel>>(emptyList())

    private fun key(device: Device, link: WebLink) = device.id + "/" + link.id

    fun get(device: Device, link: WebLink): Tunnel? = tunnels[key(device, link)]

    /** Öffnet (oder liefert) den Tunnel für eine Web-Oberfläche. */
    suspend fun open(device: Device, link: WebLink): Tunnel {
        val k = key(device, link)
        tunnels[k]?.let { t ->
            if (t.link == link) return t
            close(t)
        }
        val t = Tunnel(device, link, pickPort(link.port))
        try {
            t.open()
        } catch (e: Exception) {
            t.close()
            throw e
        }
        tunnels[k] = t
        changed(start = true)
        return t
    }

    fun close(t: Tunnel) {
        tunnels.entries.removeIf { it.value === t }
        t.close()
        changed()
    }

    fun closeAll() {
        tunnels.values.forEach { it.close() }
        tunnels.clear()
        changed()
    }

    private fun changed(start: Boolean = false) {
        active.value = tunnels.values.toList()
        TerminalSessions.changed(startService = start)
    }

    /** Möglichst gleichbleibender lokaler Port (Browser merkt sich Logins je Port). */
    private fun pickPort(remote: Int): Int {
        val used = tunnels.values.map { it.localPort }.toSet()
        val candidates = listOf(if (remote in 1024..65535) remote else 18000 + remote % 1000) +
                (18000..18100).toList()
        for (p in candidates) {
            if (p in used) continue
            val free = runCatching { ServerSocket(p).use { true } }.getOrDefault(false)
            if (free) return p
        }
        return ServerSocket(0).use { it.localPort }
    }
}
