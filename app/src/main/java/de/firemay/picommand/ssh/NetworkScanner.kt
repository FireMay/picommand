package de.firemay.picommand.ssh

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

data class ScanHost(
    val ip: String,
    val hostname: String?,
    val banner: String?,
    val likelyPi: Boolean
) {
    /** Vorschlag für den Gerätenamen (Hostname ohne Domain) */
    val suggestedName: String
        get() = hostname?.substringBefore('.')?.takeIf { it.isNotBlank() } ?: ip
}

object NetworkScanner {

    /** Liefert die eigene IPv4-Adresse im WLAN/LAN, z. B. 192.168.178.34 */
    fun ownIpv4(context: Context): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val lp = cm.getLinkProperties(cm.activeNetwork) ?: return null
        return lp.linkAddresses
            .map { it.address }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }

    /** "192.168.178.34" -> "192.168.178" */
    fun subnetOf(ip: String?): String = ip?.substringBeforeLast('.') ?: "192.168.178"

    fun isValidSubnet(s: String): Boolean {
        val p = s.trim().split('.')
        return p.size == 3 && p.all { it.toIntOrNull() in 0..255 }
    }

    private fun looksLikePi(hostname: String?, banner: String?): Boolean {
        val h = hostname?.lowercase() ?: ""
        val b = banner?.lowercase() ?: ""
        return h.contains("raspberry") || Regex("""(^|[^a-z])pi([^a-z]|\d|$)""").containsMatchIn(h.substringBefore('.')) ||
                b.contains("raspbian") || b.contains("+rpt") || b.contains("rpi")
    }

    /** Prüft einen Host: Port offen? SSH-Kennung lesen, Hostname per DNS auflösen. Blockierend. */
    private fun probe(ip: String, port: Int, timeoutMs: Int): ScanHost? {
        var banner: String? = null
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, port), timeoutMs)
                s.soTimeout = 1200
                banner = runCatching {
                    val buf = ByteArray(256)
                    val n = s.getInputStream().read(buf)
                    if (n > 0) String(buf, 0, n, Charsets.US_ASCII).lineSequence().firstOrNull()?.trim() else null
                }.getOrNull()
            }
        } catch (e: Exception) {
            return null
        }
        val hostname = runCatching {
            val name = InetAddress.getByName(ip).canonicalHostName
            if (name == ip) null else name
        }.getOrNull()
        return ScanHost(ip, hostname, banner, looksLikePi(hostname, banner))
    }

    /**
     * Scannt subnet.1 bis subnet.254 parallel nach offenem SSH-Port.
     * onProgress(geprüft, gesamt), onFound(host) werden aus IO-Threads aufgerufen.
     */
    suspend fun scan(
        subnet: String,
        port: Int = 22,
        timeoutMs: Int = 600,
        onProgress: (Int, Int) -> Unit,
        onFound: (ScanHost) -> Unit
    ): List<ScanHost> = withContext(Dispatchers.IO) {
        val base = subnet.trim()
        val ips = (1..254).map { "$base.$it" }
        val limit = Semaphore(48)
        var done = 0
        val lock = Any()
        coroutineScope {
            ips.map { ip ->
                async {
                    limit.withPermit {
                        val r = probe(ip, port, timeoutMs)
                        synchronized(lock) {
                            done++
                            onProgress(done, ips.size)
                        }
                        r?.also(onFound)
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }
}
