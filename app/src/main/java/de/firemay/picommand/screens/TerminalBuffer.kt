package de.firemay.picommand.screens

/**
 * Minimaler Terminal-Emulator: versteht Zeilenumbrüche, Wagenrücklauf, Backspace
 * und die wichtigsten Escape-Sequenzen der Bash-Zeilenbearbeitung. Farben werden entfernt.
 */
class TerminalBuffer(private val maxLines: Int = 3000) {
    private val lines = ArrayList<StringBuilder>().apply { add(StringBuilder()) }
    private var col = 0
    private var state = 0 // 0 normal, 1 ESC, 2 CSI, 3 OSC, 4 OSC-ESC, 5 Zeichensatz
    private val params = StringBuilder()

    @Synchronized
    fun feed(text: String) {
        for (c in text) process(c)
    }

    @Synchronized
    fun text(): String = lines.joinToString("\n")

    @Synchronized
    fun clear() {
        lines.clear(); lines.add(StringBuilder()); col = 0
    }

    private fun cur(): StringBuilder = lines[lines.size - 1]

    private fun process(c: Char) {
        when (state) {
            0 -> when (c) {
                '\u001b' -> state = 1
                '\r' -> col = 0
                '\n' -> newLine()
                '\b' -> if (col > 0) col--
                '\u0007', '\u0000', '\u000e', '\u000f' -> {}
                '\t' -> {
                    val n = 8 - (col % 8)
                    repeat(n) { put(' ') }
                }
                else -> if (c >= ' ') put(c)
            }
            1 -> state = when (c) {
                '[' -> { params.setLength(0); 2 }
                ']' -> 3
                '(', ')', '*', '+' -> 5
                else -> 0
            }
            2 -> if (c in '@'..'~') {
                csi(c, params.toString())
                state = 0
            } else {
                params.append(c)
            }
            3 -> when (c) {
                '\u0007' -> state = 0
                '\u001b' -> state = 4
            }
            4 -> state = 0
            5 -> state = 0
        }
    }

    private fun newLine() {
        lines.add(StringBuilder())
        col = 0
        while (lines.size > maxLines) lines.removeAt(0)
    }

    private fun put(c: Char) {
        val l = cur()
        while (l.length < col) l.append(' ')
        if (col < l.length) l.setCharAt(col, c) else l.append(c)
        col++
    }

    private fun csi(cmd: Char, p: String) {
        val clean = p.trimStart('?', '>', '=')
        val first = clean.split(';').firstOrNull()?.toIntOrNull()
        val n = (first ?: 1).coerceAtLeast(1)
        val l = cur()
        when (cmd) {
            'K' -> when (first ?: 0) {
                0 -> if (col < l.length) l.setLength(col)
                1 -> for (i in 0 until minOf(col + 1, l.length)) l.setCharAt(i, ' ')
                2 -> l.setLength(0)
            }
            'D' -> col = maxOf(0, col - n)
            'C' -> col += n
            'G' -> col = maxOf(0, n - 1)
            'H', 'f' -> {
                // Cursor-Positionierung: nur Spalte grob übernehmen
                val parts = clean.split(';')
                col = maxOf(0, (parts.getOrNull(1)?.toIntOrNull() ?: 1) - 1)
            }
            'J' -> if (first == 2 || first == 3) clear()
            'P' -> if (col < l.length) l.delete(col, minOf(l.length, col + n))
            'X' -> for (i in col until minOf(l.length, col + n)) l.setCharAt(i, ' ')
            '@' -> {
                while (l.length < col) l.append(' ')
                l.insert(col, " ".repeat(n))
            }
            else -> {} // Farben (m), Modi (h/l), Scrollbereiche usw. ignorieren
        }
    }
}
