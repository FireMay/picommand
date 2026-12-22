package de.firemay.picommand.data

import de.firemay.picommand.i18n.tr

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Verschlüsselte Sicherung der Geräteliste (inkl. Passwörter und Schlüssel).
 * Format: "PICMD2" | Salt (16) | IV (12) | AES-256-GCM-Daten. Schlüssel per PBKDF2 (600.000 Runden).
 * Ältere Sicherungen "PICMD1" (150.000 Runden) lassen sich weiter einlesen.
 */
object Backup {
    private val MAGIC = "PICMD2".toByteArray(Charsets.US_ASCII)
    private val MAGIC_OLD = "PICMD1".toByteArray(Charsets.US_ASCII)
    private const val ITERATIONS = 600_000
    private const val ITERATIONS_OLD = 150_000
    const val MIN_PASSWORD = 10

    private fun key(password: String, salt: ByteArray, iterations: Int = ITERATIONS): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    fun export(devices: List<Device>, password: String): ByteArray {
        val json = JSONObject().apply {
            put("app", "PiCommand")
            put("version", 1)
            put("created", System.currentTimeMillis())
            put("devices", JSONArray().apply { devices.forEach { put(it.toJson()) } })
        }.toString().toByteArray(Charsets.UTF_8)
        val rnd = SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        val enc = cipher.doFinal(json)
        return MAGIC + salt + iv + enc
    }

    /** Entschlüsselt eine Sicherung. Wirft eine Exception bei falschem Passwort oder kaputter Datei. */
    fun import(data: ByteArray, password: String): List<Device> {
        val head = data.copyOfRange(0, minOf(MAGIC.size, data.size))
        val old = head.contentEquals(MAGIC_OLD)
        require(data.size > MAGIC.size + 28 && (old || head.contentEquals(MAGIC))) {
            tr("Keine PiCommand-Sicherung")
        }
        var pos = MAGIC.size
        val salt = data.copyOfRange(pos, pos + 16); pos += 16
        val iv = data.copyOfRange(pos, pos + 12); pos += 12
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt, if (old) ITERATIONS_OLD else ITERATIONS), GCMParameterSpec(128, iv))
        val plain = try {
            cipher.doFinal(data, pos, data.size - pos)
        } catch (e: Exception) {
            throw IllegalArgumentException(tr("Falsches Passwort oder beschädigte Datei"))
        }
        val o = JSONObject(String(plain, Charsets.UTF_8))
        val arr = o.optJSONArray("devices") ?: JSONArray()
        return (0 until arr.length()).map { Device.fromJson(arr.getJSONObject(it)) }
    }
}
