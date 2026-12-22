package de.firemay.picommand.data

import de.firemay.picommand.i18n.tr

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Überträgt ein Gerät (inkl. Zugangsdaten) per QR-Code.
 * Inhalt: komprimiert und mit einem 6-stelligen Code verschlüsselt (AES-GCM),
 * damit ein abfotografierter QR-Code allein nicht reicht.
 */
object QrShare {
    private const val PREFIX = "PICMDQR2:"
    /** Bis 3.2.1: 6-stelliger Code. Wird noch gelesen, aber nicht mehr erzeugt (zu leicht durchzuprobieren). */
    private const val PREFIX_OLD = "PICMDQR1:"
    const val CODE_LENGTH = 10
    private const val ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ" // ohne 0/O und 1/I
    private const val ITERATIONS = 60_000

    fun newCode(): String = SecureRandom().let { r -> String(CharArray(CODE_LENGTH) { ALPHABET[r.nextInt(ALPHABET.length)] }) }

    private fun key(code: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(code.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }

    private fun deflate(data: ByteArray): ByteArray {
        val d = Deflater(Deflater.BEST_COMPRESSION).apply { setInput(data); finish() }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray()
    }

    private fun inflate(data: ByteArray): ByteArray {
        val i = Inflater().apply { setInput(data) }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!i.finished()) {
            val n = i.inflate(buf)
            if (n == 0 && (i.needsInput() || i.needsDictionary())) break
            out.write(buf, 0, n)
        }
        i.end()
        return out.toByteArray()
    }

    /** Text für den QR-Code */
    fun encode(device: Device, code: String): String {
        val json = device.toJson().toString().toByteArray(Charsets.UTF_8)
        val rnd = SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(code, salt), GCMParameterSpec(128, iv))
        val enc = cipher.doFinal(deflate(json))
        return PREFIX + Base64.encodeToString(salt + iv + enc, Base64.NO_WRAP)
    }

    fun looksValid(text: String?): Boolean = text != null && (text.startsWith(PREFIX) || text.startsWith(PREFIX_OLD))

    fun decode(text: String, code: String): Device {
        require(looksValid(text)) { tr("Kein PiCommand-QR-Code") }
        val raw = Base64.decode(text.substringAfter(':'), Base64.NO_WRAP)
        val salt = raw.copyOfRange(0, 16)
        val iv = raw.copyOfRange(16, 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(code.trim(), salt), GCMParameterSpec(128, iv))
        val plain = try {
            cipher.doFinal(raw, 28, raw.size - 28)
        } catch (e: Exception) {
            throw IllegalArgumentException(tr("Falscher Code – bitte den Code vom anderen Gerät eingeben"))
        }
        return Device.fromJson(JSONObject(String(inflate(plain), Charsets.UTF_8)))
    }

    /** Erzeugt das QR-Bild (schwarz auf weiß). */
    fun bitmap(text: String, size: Int = 900): Bitmap {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val w = m.width
        val h = m.height
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) px[y * w + x] = if (m.get(x, y)) Color.BLACK else Color.WHITE
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}
