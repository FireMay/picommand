package de.firemay.picommand.ssh

import de.firemay.picommand.i18n.tr

import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import de.firemay.picommand.data.Device
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class GeneratedKey(val privateKey: String, val publicKey: String, val type: String)

object KeyTools {

    /** Erzeugt ein Schlüsselpaar – bevorzugt ED25519, sonst RSA 3072. */
    suspend fun generate(comment: String): GeneratedKey = withContext(Dispatchers.Default) {
        val jsch = JSch()
        val attempts = listOf(Triple(KeyPair.ED25519, 256, "ED25519"), Triple(KeyPair.RSA, 3072, "RSA 3072"))
        var lastError: Throwable? = null
        for ((type, size, label) in attempts) {
            try {
                val kp = KeyPair.genKeyPair(jsch, type, size)
                val priv = ByteArrayOutputStream()
                val pub = ByteArrayOutputStream()
                kp.writePrivateKey(priv)
                kp.writePublicKey(pub, comment)
                kp.dispose()
                val privText = String(priv.toByteArray(), Charsets.UTF_8)
                // Kontrolle: lässt sich der Schlüssel wieder einlesen?
                JSch().addIdentity("check", privText.toByteArray(), null, null)
                return@withContext GeneratedKey(privText, String(pub.toByteArray(), Charsets.UTF_8).trim(), label)
            } catch (e: Throwable) {
                lastError = e
            }
        }
        throw IllegalStateException(tr("Schlüssel konnte nicht erzeugt werden: ${lastError?.message}"))
    }

    /**
     * Erzeugt einen Schlüssel, trägt ihn in ~/.ssh/authorized_keys auf dem Pi ein
     * und prüft, ob die Anmeldung damit funktioniert. Gibt das aktualisierte Gerät zurück.
     */
    suspend fun setupKeyLogin(device: Device): Pair<Device, String> {
        val key = generate("picommand@android")
        val client = SshClient(device)
        try {
            val cmd = "mkdir -p ~/.ssh && chmod 700 ~/.ssh && touch ~/.ssh/authorized_keys && " +
                    "chmod 600 ~/.ssh/authorized_keys && " +
                    "(grep -qxF " + shQuote(key.publicKey) + " ~/.ssh/authorized_keys || echo " +
                    shQuote(key.publicKey) + " >> ~/.ssh/authorized_keys) && echo OK"
            val r = client.exec(cmd, 20_000)
            if (!r.out.contains("OK")) throw IllegalStateException(tr("Eintragen fehlgeschlagen: ${r.text}"))
        } finally {
            client.disconnect()
        }
        // Gegenprobe nur mit Schlüssel (ohne Passwort)
        val keyOnly = device.copy(privateKey = key.privateKey, keyPassphrase = "", password = "",
            hostKey = client.pinnedKey)
        val test = SshClient(keyOnly, onHostKeyLearned = null)
        try {
            val r = test.exec("echo ok", 15_000)
            if (!r.out.contains("ok")) throw IllegalStateException(tr("Anmeldung mit Schlüssel fehlgeschlagen"))
        } finally {
            test.disconnect()
        }
        // Passwort bleibt gespeichert (wird für sudo gebraucht)
        return device.copy(privateKey = key.privateKey, keyPassphrase = "", hostKey = client.pinnedKey,
            hostKeyType = device.hostKeyType) to key.type
    }
}
