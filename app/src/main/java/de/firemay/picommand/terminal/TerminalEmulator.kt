package de.firemay.picommand.terminal

/**
 * xterm-kompatibler Terminal-Emulator (Teilmenge, reicht für bash, nano, htop, mc, tmux, raspi-config).
 * Hält ein Zeichenraster mit Farben/Attributen, Alternativ-Bildschirm, Scrollbereiche und Verlauf.
 * Alle öffentlichen Methoden sind synchronisiert (Lesen im UI-Thread, Schreiben im IO-Thread).
 */
class TerminalEmulator(cols: Int, rows: Int, private val respond: (String) -> Unit) {

    companion object {
        const val DEFAULT = -1
        const val BOLD: Byte = 1
        const val UNDERLINE: Byte = 2
        const val INVERSE: Byte = 4
        const val MAX_SCROLLBACK = 3000
    }

    class Line(cols: Int) {
        var chars = CharArray(cols) { ' ' }
        var fg = IntArray(cols) { DEFAULT }
        var bg = IntArray(cols) { DEFAULT }
        var flags = ByteArray(cols)

        fun resize(cols: Int) {
            val n = minOf(cols, chars.size)
            chars = CharArray(cols) { if (it < n) chars[it] else ' ' }
            fg = IntArray(cols) { if (it < n) fg[it] else DEFAULT }
            bg = IntArray(cols) { if (it < n) bg[it] else DEFAULT }
            flags = ByteArray(cols) { if (it < n) flags[it] else 0 }
        }

        fun clear(from: Int, to: Int, bgColor: Int) {
            for (i in from until minOf(to, chars.size)) {
                chars[i] = ' '; fg[i] = DEFAULT; bg[i] = bgColor; flags[i] = 0
            }
        }

        fun text(): String = String(chars).trimEnd()
    }

    var cols = cols; private set
    var rows = rows; private set

    private var main = MutableList(rows) { Line(cols) }
    private var alt = MutableList(rows) { Line(cols) }
    private val scrollback = ArrayDeque<Line>()
    var useAlt = false; private set
    private val screen get() = if (useAlt) alt else main

    var cursorX = 0; private set
    var cursorY = 0; private set
    var cursorVisible = true; private set
    var appCursorKeys = false; private set
    var bracketedPaste = false; private set
    private var wrapPending = false
    private var autowrap = true
    private var insertMode = false
    private var originMode = false
    private var top = 0
    private var bottom = rows - 1

    private var curFg = DEFAULT
    private var curBg = DEFAULT
    private var curFlags: Byte = 0

    private var savedX = 0
    private var savedY = 0
    private var savedFg = DEFAULT
    private var savedBg = DEFAULT
    private var savedFlags: Byte = 0

    // Parser
    private var state = 0 // 0 normal, 1 ESC, 2 CSI, 3 OSC, 4 OSC-ESC, 5 Zeichensatz, 6 DCS, 7 DCS-ESC
    private val params = StringBuilder()
    private var highSurrogate: Char? = null

    var title: String = ""; private set

    // ------------------------------------------------------------------ öffentliche API

    @Synchronized
    fun feed(text: String) {
        for (c in text) process(c)
    }

    @Synchronized
    fun resize(newCols: Int, newRows: Int) {
        if (newCols == cols && newRows == rows) return
        if (newCols < 2 || newRows < 2) return
        for (l in main) l.resize(newCols)
        for (l in alt) l.resize(newCols)
        for (l in scrollback) l.resize(newCols)
        // Zeilen anpassen: zuerst Leerraum unter dem Cursor entfernen, sonst oben in den Verlauf schieben
        while (main.size > newRows) {
            if (cursorY < main.size - 1) main.removeAt(main.size - 1)
            else { pushScrollback(main.removeAt(0)); cursorY-- }
        }
        while (main.size < newRows) {
            if (scrollback.isNotEmpty() && !useAlt) {
                main.add(0, scrollback.removeLast()); cursorY++
            } else main.add(Line(newCols))
        }
        alt = MutableList(newRows) { i -> alt.getOrNull(i) ?: Line(newCols) }
        cols = newCols
        rows = newRows
        top = 0
        bottom = rows - 1
        cursorX = cursorX.coerceIn(0, cols - 1)
        cursorY = cursorY.coerceIn(0, rows - 1)
        wrapPending = false
    }

    /** Zeile zum Zeichnen: negative Indizes = Verlauf (scrollOffset) */
    @Synchronized
    fun <T> read(block: (lines: List<Line>, scrollback: List<Line>) -> T): T = block(screen, scrollback)

    @Synchronized
    fun scrollbackSize(): Int = if (useAlt) 0 else scrollback.size

    @Synchronized
    fun allText(): String {
        val sb = StringBuilder()
        if (!useAlt) scrollback.forEach { sb.append(it.text()).append('\n') }
        screen.forEach { sb.append(it.text()).append('\n') }
        return sb.toString().trimEnd()
    }

    @Synchronized
    fun clearAll() {
        scrollback.clear()
        for (l in screen) l.clear(0, cols, DEFAULT)
        cursorX = 0; cursorY = 0; wrapPending = false
    }

    // ------------------------------------------------------------------ Verarbeitung

    private fun pushScrollback(l: Line) {
        if (useAlt) return
        scrollback.addLast(l)
        while (scrollback.size > MAX_SCROLLBACK) scrollback.removeFirst()
    }

    private fun process(c: Char) {
        when (state) {
            0 -> normal(c)
            1 -> escape(c)
            2 -> if (c in '@'..'~') {
                csi(c, params.toString()); state = 0
            } else if (c == '\u001b') {
                state = 1
            } else if (c < ' ') {
                control(c)
            } else params.append(c)
            3 -> when (c) {
                '\u0007' -> { osc(params.toString()); state = 0 }
                '\u001b' -> state = 4
                else -> if (params.length < 512) params.append(c)
            }
            4 -> { osc(params.toString()); state = 0 }
            5 -> state = 0
            6 -> if (c == '\u001b') state = 7
            7 -> state = if (c == '\\') 0 else 6
        }
    }

    private fun normal(c: Char) {
        if (c < ' ' || c == '\u007f') {
            control(c); return
        }
        if (Character.isHighSurrogate(c)) {
            highSurrogate = c; return
        }
        if (Character.isLowSurrogate(c)) {
            highSurrogate = null
            put('□') // Emoji etc. als Kästchen darstellen
            return
        }
        put(c)
    }

    private fun control(c: Char) {
        when (c) {
            '\u001b' -> { state = 1 }
            '\r' -> { cursorX = 0; wrapPending = false }
            '\n', '\u000b', '\u000c' -> lineFeed()
            '\b' -> { if (cursorX > 0) cursorX--; wrapPending = false }
            '\t' -> {
                cursorX = minOf(cols - 1, (cursorX / 8 + 1) * 8); wrapPending = false
            }
            else -> {} // BEL, SO, SI usw. ignorieren
        }
    }

    private fun put(c: Char) {
        if (wrapPending && autowrap) {
            cursorX = 0
            lineFeed()
        }
        wrapPending = false
        val line = screen[cursorY]
        if (insertMode) {
            for (i in cols - 1 downTo cursorX + 1) copyCell(line, i - 1, line, i)
        }
        line.chars[cursorX] = c
        line.fg[cursorX] = curFg
        line.bg[cursorX] = curBg
        line.flags[cursorX] = curFlags
        if (cursorX >= cols - 1) wrapPending = true else cursorX++
    }

    private fun copyCell(from: Line, fi: Int, to: Line, ti: Int) {
        to.chars[ti] = from.chars[fi]; to.fg[ti] = from.fg[fi]; to.bg[ti] = from.bg[fi]; to.flags[ti] = from.flags[fi]
    }

    private fun lineFeed() {
        if (cursorY == bottom) scrollUp(1)
        else if (cursorY < rows - 1) cursorY++
    }

    private fun blankLine(): Line = Line(cols).also { it.clear(0, cols, curBg) }

    private fun scrollUp(n: Int) {
        repeat(n.coerceAtMost(bottom - top + 1)) {
            val removed = screen.removeAt(top)
            if (top == 0 && !useAlt) pushScrollback(removed)
            screen.add(bottom, blankLine())
        }
    }

    private fun scrollDown(n: Int) {
        repeat(n.coerceAtMost(bottom - top + 1)) {
            screen.removeAt(bottom)
            screen.add(top, blankLine())
        }
    }

    private fun escape(c: Char) {
        state = 0
        when (c) {
            '[' -> { params.setLength(0); state = 2 }
            ']' -> { params.setLength(0); state = 3 }
            'P' -> state = 6
            '(', ')', '*', '+' -> state = 5
            '7' -> saveCursor()
            '8' -> restoreCursor()
            'D' -> lineFeed()
            'E' -> { cursorX = 0; lineFeed() }
            'M' -> { if (cursorY == top) scrollDown(1) else if (cursorY > 0) cursorY--; wrapPending = false }
            'c' -> reset()
            else -> {} // ESC =, ESC > usw.
        }
    }

    private fun reset() {
        curFg = DEFAULT; curBg = DEFAULT; curFlags = 0
        top = 0; bottom = rows - 1
        useAlt = false; autowrap = true; insertMode = false; originMode = false
        appCursorKeys = false; cursorVisible = true
        for (l in main) l.clear(0, cols, DEFAULT)
        cursorX = 0; cursorY = 0; wrapPending = false
    }

    private fun saveCursor() {
        savedX = cursorX; savedY = cursorY; savedFg = curFg; savedBg = curBg; savedFlags = curFlags
    }

    private fun restoreCursor() {
        cursorX = savedX.coerceIn(0, cols - 1); cursorY = savedY.coerceIn(0, rows - 1)
        curFg = savedFg; curBg = savedBg; curFlags = savedFlags; wrapPending = false
    }

    private fun osc(p: String) {
        val idx = p.indexOf(';')
        if (idx > 0) {
            val code = p.substring(0, idx)
            if (code == "0" || code == "2") title = p.substring(idx + 1)
        }
    }

    private fun csi(cmd: Char, raw: String) {
        val private = raw.startsWith("?")
        val gt = raw.startsWith(">")
        val clean = raw.trimStart('?', '>', '=', '<').trimEnd(' ', '!', '"', '$', '\'')
        val p = clean.split(';').map { it.toIntOrNull() }
        fun arg(i: Int, def: Int): Int = p.getOrNull(i)?.takeIf { it != 0 } ?: def
        fun arg0(i: Int): Int = p.getOrNull(i) ?: 0
        val line = screen[cursorY]
        when (cmd) {
            '@' -> {
                val n = arg(0, 1).coerceAtMost(cols - cursorX)
                for (i in cols - 1 downTo cursorX + n) copyCell(line, i - n, line, i)
                line.clear(cursorX, cursorX + n, curBg)
            }
            'A' -> { cursorY = maxOf(if (cursorY >= top) top else 0, cursorY - arg(0, 1)); wrapPending = false }
            'B', 'e' -> { cursorY = minOf(if (cursorY <= bottom) bottom else rows - 1, cursorY + arg(0, 1)); wrapPending = false }
            'C', 'a' -> { cursorX = minOf(cols - 1, cursorX + arg(0, 1)); wrapPending = false }
            'D' -> { cursorX = maxOf(0, cursorX - arg(0, 1)); wrapPending = false }
            'E' -> { cursorX = 0; cursorY = minOf(rows - 1, cursorY + arg(0, 1)); wrapPending = false }
            'F' -> { cursorX = 0; cursorY = maxOf(0, cursorY - arg(0, 1)); wrapPending = false }
            'G', '`' -> { cursorX = (arg(0, 1) - 1).coerceIn(0, cols - 1); wrapPending = false }
            'H', 'f' -> {
                val offset = if (originMode) top else 0
                cursorY = (arg(0, 1) - 1 + offset).coerceIn(0, rows - 1)
                cursorX = (arg(1, 1) - 1).coerceIn(0, cols - 1)
                wrapPending = false
            }
            'd' -> { cursorY = (arg(0, 1) - 1).coerceIn(0, rows - 1); wrapPending = false }
            'J' -> when (arg0(0)) {
                0 -> {
                    line.clear(cursorX, cols, curBg)
                    for (y in cursorY + 1 until rows) screen[y].clear(0, cols, curBg)
                }
                1 -> {
                    line.clear(0, cursorX + 1, curBg)
                    for (y in 0 until cursorY) screen[y].clear(0, cols, curBg)
                }
                2 -> for (y in 0 until rows) screen[y].clear(0, cols, curBg)
                3 -> { scrollback.clear() }
            }
            'K' -> when (arg0(0)) {
                0 -> line.clear(cursorX, cols, curBg)
                1 -> line.clear(0, cursorX + 1, curBg)
                2 -> line.clear(0, cols, curBg)
            }
            'L' -> if (cursorY in top..bottom) {
                repeat(arg(0, 1).coerceAtMost(bottom - cursorY + 1)) {
                    screen.removeAt(bottom); screen.add(cursorY, blankLine())
                }
                cursorX = 0
            }
            'M' -> if (cursorY in top..bottom) {
                repeat(arg(0, 1).coerceAtMost(bottom - cursorY + 1)) {
                    screen.removeAt(cursorY); screen.add(bottom, blankLine())
                }
                cursorX = 0
            }
            'P' -> {
                val n = arg(0, 1).coerceAtMost(cols - cursorX)
                for (i in cursorX until cols - n) copyCell(line, i + n, line, i)
                line.clear(cols - n, cols, curBg)
            }
            'X' -> line.clear(cursorX, cursorX + arg(0, 1), curBg)
            'S' -> if (!private) scrollUp(arg(0, 1))
            'T' -> if (!private && p.size <= 1) scrollDown(arg(0, 1))
            'm' -> if (!gt) sgr(p)
            'r' -> if (!private) {
                val t = arg(0, 1) - 1
                val b = arg(1, rows) - 1
                if (t < b && b < rows) {
                    top = t; bottom = b
                } else {
                    top = 0; bottom = rows - 1
                }
                cursorX = 0; cursorY = if (originMode) top else 0; wrapPending = false
            }
            's' -> if (!private) saveCursor()
            'u' -> if (!private) restoreCursor()
            'h', 'l' -> setModes(private, p, cmd == 'h')
            'n' -> when (arg0(0)) {
                5 -> respond("\u001b[0n")
                6 -> respond("\u001b[${cursorY + 1};${cursorX + 1}R")
            }
            'c' -> if (gt) respond("\u001b[>0;10;1c") else respond("\u001b[?62;22c")
            else -> {} // t, q, p usw. ignorieren
        }
    }

    private fun setModes(private: Boolean, p: List<Int?>, on: Boolean) {
        for (m in p) {
            if (m == null) continue
            if (private) when (m) {
                1 -> appCursorKeys = on
                6 -> { originMode = on; cursorX = 0; cursorY = if (on) top else 0 }
                7 -> autowrap = on
                25 -> cursorVisible = on
                47, 1047 -> switchAlt(on, clear = m == 1047)
                1049 -> {
                    if (on) { saveCursor(); switchAlt(true, clear = true) }
                    else { switchAlt(false, clear = false); restoreCursor() }
                }
                2004 -> bracketedPaste = on
            } else when (m) {
                4 -> insertMode = on
            }
        }
    }

    private fun switchAlt(on: Boolean, clear: Boolean) {
        if (on == useAlt) return
        useAlt = on
        if (on && clear) for (l in alt) l.clear(0, cols, DEFAULT)
        top = 0; bottom = rows - 1
        wrapPending = false
    }

    private fun sgr(p: List<Int?>) {
        if (p.isEmpty()) { curFg = DEFAULT; curBg = DEFAULT; curFlags = 0; return }
        var i = 0
        while (i < p.size) {
            when (val v = p[i] ?: 0) {
                0 -> { curFg = DEFAULT; curBg = DEFAULT; curFlags = 0 }
                1 -> curFlags = (curFlags.toInt() or BOLD.toInt()).toByte()
                4 -> curFlags = (curFlags.toInt() or UNDERLINE.toInt()).toByte()
                7 -> curFlags = (curFlags.toInt() or INVERSE.toInt()).toByte()
                21, 22 -> curFlags = (curFlags.toInt() and BOLD.toInt().inv()).toByte()
                24 -> curFlags = (curFlags.toInt() and UNDERLINE.toInt().inv()).toByte()
                27 -> curFlags = (curFlags.toInt() and INVERSE.toInt().inv()).toByte()
                in 30..37 -> curFg = v - 30
                39 -> curFg = DEFAULT
                in 40..47 -> curBg = v - 40
                49 -> curBg = DEFAULT
                in 90..97 -> curFg = v - 90 + 8
                in 100..107 -> curBg = v - 100 + 8
                38, 48 -> {
                    val mode = p.getOrNull(i + 1)
                    var color = DEFAULT
                    if (mode == 5) {
                        color = (p.getOrNull(i + 2) ?: 0).coerceIn(0, 255); i += 2
                    } else if (mode == 2) {
                        val r = p.getOrNull(i + 2) ?: 0
                        val g = p.getOrNull(i + 3) ?: 0
                        val b = p.getOrNull(i + 4) ?: 0
                        color = 0x1000000 or ((r and 255) shl 16) or ((g and 255) shl 8) or (b and 255); i += 4
                    }
                    if (v == 38) curFg = color else curBg = color
                }
                else -> {}
            }
            i++
        }
    }
}
