package de.firemay.picommand.ssh

import de.firemay.picommand.i18n.tr

import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.UserInfo
import java.security.MessageDigest
import java.util.Base64

/** Wird geworfen, wenn sich der Host-Schlüssel eines bekannten Geräts geändert hat. */
class HostKeyChangedException(
    val host: String,
    val expectedFingerprint: String,
    val actualFingerprint: String
) : Exception(tr("Host-Schlüssel von $host hat sich geändert"))

object HostKeyUtil {
    /** SHA256-Fingerabdruck wie bei OpenSSH ("SHA256:...") aus dem Base64-Schlüssel */
    fun fingerprint(base64Key: String): String {
        if (base64Key.isBlank()) return ""
        return runCatching {
            val bytes = Base64.getDecoder().decode(base64Key)
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
        }.getOrDefault("")
    }

    /** Liest den Schlüsseltyp (z. B. ssh-ed25519) aus dem SSH-Schlüssel-Blob */
    fun typeOf(key: ByteArray): String = runCatching {
        val len = ((key[0].toInt() and 0xff) shl 24) or ((key[1].toInt() and 0xff) shl 16) or
                ((key[2].toInt() and 0xff) shl 8) or (key[3].toInt() and 0xff)
        String(key, 4, len, Charsets.US_ASCII)
    }.getOrDefault("")
}

/**
 * Prüft den Host-Schlüssel nach dem "Trust on first use"-Prinzip:
 * - noch kein Schlüssel gespeichert -> akzeptieren und merken
 * - gespeicherter Schlüssel stimmt -> OK
 * - abweichender Schlüssel -> CHANGED (JSch bricht VOR der Anmeldung ab)
 */
class PinnedHostKeyRepository(private val expected: String) : HostKeyRepository {
    @Volatile var seenKey: String? = null
        private set
    @Volatile var seenType: String = ""
        private set
    @Volatile var lastResult: Int = HostKeyRepository.NOT_INCLUDED
        private set

    override fun check(host: String?, key: ByteArray?): Int {
        if (key == null) return HostKeyRepository.NOT_INCLUDED
        val b64 = Base64.getEncoder().encodeToString(key)
        seenKey = b64
        seenType = HostKeyUtil.typeOf(key)
        lastResult = when {
            expected.isEmpty() -> HostKeyRepository.NOT_INCLUDED
            b64 == expected -> HostKeyRepository.OK
            else -> HostKeyRepository.CHANGED
        }
        return lastResult
    }

    override fun add(hostkey: HostKey?, ui: UserInfo?) {}
    override fun remove(host: String?, type: String?) {}
    override fun remove(host: String?, type: String?, key: ByteArray?) {}
    override fun getKnownHostsRepositoryID(): String = "picommand"
    override fun getHostKey(): Array<HostKey> = emptyArray()
    override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
}
