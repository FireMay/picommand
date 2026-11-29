package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import java.text.Normalizer

/** Erkennt Zeichen, die wie normale ASCII-Zeichen aussehen, es aber nicht sind. */
object CharCheck {
    private val replacements = mapOf(
        '‘' to "'", '’' to "'", '‚' to "'", '′' to "'", '´' to "'", '`' to "`",
        '“' to "\"", '”' to "\"", '„' to "\"", '«' to "\"", '»' to "\"",
        '–' to "-", '—' to "-", '−' to "-", '‐' to "-", '‑' to "-",
        ' ' to " ", ' ' to " ", ' ' to " ",
        '…' to "...",
        '！' to "!", '＃' to "#", '＄' to "$", '％' to "%", '＆' to "&",
        '＊' to "*", '＠' to "@"
    )
    private val invisible = setOf('​', '‌', '‍', '⁠', '﻿', '­')

    /** Liste auffälliger Zeichen (ohne Doppelte). Umlaute/ß gelten als normal. */
    fun suspicious(s: String): List<Char> {
        val out = mutableListOf<Char>()
        for (c in s) {
            val odd = c in replacements || c in invisible || Character.isISOControl(c)
            if (odd && c !in out) out.add(c)
        }
        // Umlaute in zerlegter Form (z. B. "a" + Pünktchen statt "ä")
        if (!Normalizer.isNormalized(s, Normalizer.Form.NFC)) {
            s.firstOrNull { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }?.let { if (it !in out) out.add(it) }
        }
        // Leerzeichen am Anfang/Ende ebenfalls melden
        if ((s.startsWith(" ") || s.endsWith(" ")) && ' ' !in out) out.add(' ')
        return out
    }

    fun canFix(s: String): Boolean = !Normalizer.isNormalized(s, Normalizer.Form.NFC) ||
            s.any { it in replacements || it in invisible || Character.isISOControl(it) }

    fun fix(s: String): String {
        val sb = StringBuilder()
        for (c in s) {
            when {
                c in invisible || Character.isISOControl(c) -> {}
                c in replacements -> sb.append(replacements.getValue(c))
                else -> sb.append(c)
            }
        }
        return Normalizer.normalize(sb.toString(), Normalizer.Form.NFC)
    }

    /**
     * Kurze Prüfsumme (4 Zeichen) über das Passwort, so wie es gesendet wird.
     * Verrät das Passwort nicht, zeigt aber zuverlässig, ob es auf zwei Geräten identisch ist.
     */
    fun checksum(s: String): String {
        val bytes = Normalizer.normalize(s, Normalizer.Form.NFC).toByteArray(Charsets.UTF_8)
        val d = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        return "%02X%02X".format(d[0].toInt() and 0xff, d[1].toInt() and 0xff)
    }

    fun describe(c: Char): String {
        val code = "U+" + Integer.toHexString(c.code).uppercase().padStart(4, '0')
        return when {
            c == ' ' -> tr("Leerzeichen am Anfang oder Ende")
            Character.getType(c) == Character.NON_SPACING_MARK.toInt() ->
                tr("Umlaut/Akzent in zerlegter Form ($code) – sieht gleich aus, ist aber anders gespeichert")
            c in invisible -> tr("unsichtbares Zeichen ($code) – wird entfernt")
            Character.isISOControl(c) -> tr("Steuerzeichen ($code) – wird entfernt")
            c in replacements -> tr("„$c“ ($code) statt „${replacements.getValue(c)}“")
            else -> "„$c“ ($code)"
        }
    }
}
