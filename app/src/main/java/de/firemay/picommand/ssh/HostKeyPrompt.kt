package de.firemay.picommand.ssh

import de.firemay.picommand.i18n.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Der Schlüssel eines neuen Pi wurde nicht bestätigt – es wurden keine Zugangsdaten gesendet. */
class HostKeyNotConfirmedException : Exception(tr("Der Host-Schlüssel dieses Pi ist noch nicht bestätigt. Öffne PiCommand, verbinde dich mit dem Pi und bestätige den angezeigten Fingerabdruck."))

/** Fragt bei der ersten Verbindung, ob der Host-Schlüssel stimmt – vor der Anmeldung. */
object HostKeyPrompt {
    data class Request(val name: String, val host: String, val type: String, val fingerprint: String)
    private class Pending(val latch: CountDownLatch) { @Volatile var ok = false }

    private val _request = MutableStateFlow<Request?>(null)
    val request: StateFlow<Request?> = _request

    /** Nur wenn die App sichtbar ist, kann jemand antworten */
    @Volatile var uiVisible = false
    @Volatile private var pending: Pending? = null
    private val approved = ConcurrentHashMap.newKeySet<String>()
    private val declined = ConcurrentHashMap<String, Long>()

    /** Blockiert bis zur Antwort – nur aus IO-Threads aufrufen. */
    fun ask(name: String, host: String, type: String, fingerprint: String): Boolean {
        val id = "$host $fingerprint"
        if (id in approved) return true
        synchronized(this) {
            if (id in approved) return true
            if (System.currentTimeMillis() - (declined[id] ?: 0L) < 60_000) return false
            if (!uiVisible) return false
            val p = Pending(CountDownLatch(1))
            pending = p
            _request.value = Request(name, host, type, fingerprint)
            try {
                // sshd trennt unbestätigte Verbindungen nach 120 Sekunden
                p.latch.await(100, TimeUnit.SECONDS)
            } finally {
                pending = null
                _request.value = null
            }
            if (p.ok) approved.add(id) else declined[id] = System.currentTimeMillis()
            return p.ok
        }
    }

    fun answer(ok: Boolean) {
        pending?.let { it.ok = ok; it.latch.countDown() }
    }
}
