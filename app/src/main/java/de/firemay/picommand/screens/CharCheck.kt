package de.firemay.picommand.screens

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
        // Leerzeichen am Anfang/Ende ebenfalls melden
        if ((s.startsWith(" ") || s.endsWith(" ")) && ' ' !in out) out.add(' ')
        return out
    }

    fun canFix(s: String): Boolean = s.any { it in replacements || it in invisible || Character.isISOControl(it) }

    fun fix(s: String): String {
        val sb = StringBuilder()
        for (c in s) {
            when {
                c in invisible || Character.isISOControl(c) -> {}
                c in replacements -> sb.append(replacements.getValue(c))
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    fun describe(c: Char): String {
        val code = "U+" + Integer.toHexString(c.code).uppercase().padStart(4, '0')
        return when {
            c == ' ' -> "Leerzeichen am Anfang oder Ende"
            c in invisible -> "unsichtbares Zeichen ($code) – wird entfernt"
            Character.isISOControl(c) -> "Steuerzeichen ($code) – wird entfernt"
            c in replacements -> "„$c“ ($code) statt „${replacements.getValue(c)}“"
            else -> "„$c“ ($code)"
        }
    }
}
