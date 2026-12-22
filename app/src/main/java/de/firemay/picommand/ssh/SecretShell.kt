package de.firemay.picommand.ssh

fun shQuote(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"

/**
 * Übergibt Passwörter und Befehle an den Pi, ohne dass sie dort in der Prozessliste (ps) oder
 * im sudo-Protokoll auftauchen. Kommandozeilen sind auf Linux für alle Benutzer lesbar,
 * die Standardeingabe eines Programms nicht. `read`, `printf` und `eval` sind in der Shell eingebaut,
 * starten also keinen eigenen Prozess mit sichtbaren Argumenten.
 */
object SecretShell {
    /** Trennzeile zwischen sudo-Passwort und Befehl. Fragt sudo nicht nach dem Passwort, wird es so übersprungen. */
    private const val MARK = "@@PCS@@"

    /** Fester Aufruf für sshd: 1. Zeile der Eingabe = Passwort, Rest = Befehl */
    const val REMOTE = "IFS= read -r PC_PW; eval \"\$(cat)\""

    private const val INNER = "while IFS= read -r pc_l; do [ \"\$pc_l\" = \"$MARK\" ] && break; done; eval \"\$(cat)\""

    fun sudo(command: String, user: String, hasPassword: Boolean): String {
        val run = when {
            user == "root" -> "sh -c " // root (z. B. LibreELEC) braucht kein sudo
            hasPassword -> "sudo -S -p '' sh -c "
            else -> "sudo -n sh -c "
        }
        return "printf '%s\\n%s\\n%s' \"\$PC_PW\" $MARK " + shQuote(command) + " | " + run + shQuote(INNER)
    }

    fun needsStdin(command: String): Boolean = command.contains(MARK)

    fun stdin(password: String, command: String): ByteArray = (password + "\n" + command).toByteArray(Charsets.UTF_8)

    /** Zeile für `curl -K -` (Konfiguration per Eingabe statt Kommandozeile) */
    fun curlOption(name: String, value: String): String =
        name + " = \"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\""
}
