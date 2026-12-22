package de.firemay.picommand.ssh

import android.util.Base64

/** Kodiert Text für die sichere Übergabe in einer Kommandozeile. */
fun b64(text: String): String = Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

/**
 * Shell-Schnipsel, das [text] base64-kodiert ausgibt und dekodiert (z. B. "… | crontab -").
 * In 76-Zeichen-Zeilen, weil manche base64-Varianten (BusyBox, z. B. LibreELEC) lange Zeilen nicht dekodieren.
 */
fun b64Pipe(text: String): String =
    "printf '%s\\n' " + b64(text).chunked(76).joinToString(" ") + " | base64 -d"

/** Shell-Schnipsel: schreibt [content] nach [path] (optional mit Rechten). */
fun writeFileCmd(path: String, content: String, mode: String? = null): String =
    b64Pipe(content) + " > ${shQuote(path)}" + (mode?.let { " && chmod $it ${shQuote(path)}" } ?: "")

/** Datei auf dem Pi schreiben, bei Bedarf mit sudo. */
suspend fun SshClient.writeFile(path: String, content: String, sudo: Boolean = false, mode: String? = null): ExecResult {
    val cmd = writeFileCmd(path, content, mode)
    return exec(if (sudo) sudo(cmd) else cmd, 30_000, secret = true)
}
