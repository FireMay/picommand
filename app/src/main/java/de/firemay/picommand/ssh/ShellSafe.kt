package de.firemay.picommand.ssh

/** Hilfen für Werte, die in Konfigurationsdateien auf dem Pi landen */
object ShellSafe {
    /** Zeichen, die in "…" in einer von der Shell gelesenen Datei eine Bedeutung haben */
    private val badTarget = Regex("[\"'`$\\\\\\p{Cntrl}]")
    /** Ordnerlisten werden zusätzlich an Leerzeichen getrennt und dürfen keine Platzhalter enthalten */
    private val badListed = Regex("[\"'`$\\\\\\p{Cntrl}\\s;&|<>()*?\\[\\]{}!#~]")
    private val uuid = Regex("[A-Za-z0-9-]+")

    fun isPath(p: String) = p.startsWith("/") && !badTarget.containsMatchIn(p)
    fun isListedPath(p: String) = p.isNotBlank() && !p.startsWith("-") && !badListed.containsMatchIn(p)
    fun isUuid(u: String) = uuid.matches(u)

    /**
     * Hängt eine Zeile an /etc/fstab an. Einhängepunkte können den Namen eines fremden USB-Sticks enthalten,
     * deshalb wird nichts davon von der Shell ausgewertet. [options] stammt aus der App und darf $(id -u …) enthalten.
     */
    fun fstabAppend(uuid: String, dir: String, fs: String, options: String, file: String = "/etc/fstab"): String {
        require(isUuid(uuid)) { "UUID" }
        val d = dir.replace("\\", "\\134").replace(" ", "\\040").replace("\t", "\\011").replace("\n", "\\012")
        return "printf '%s %s %s %s 0 0\\n' ${shQuote("UUID=$uuid")} ${shQuote(d)} ${shQuote(fs)} \"$options\" >> ${shQuote(file)}"
    }
}
