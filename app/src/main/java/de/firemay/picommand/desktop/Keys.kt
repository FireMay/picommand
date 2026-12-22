package de.firemay.picommand.desktop

/** Tastencodes (X11-Keysyms), wie VNC sie erwartet */
object Keys {
    const val BACKSPACE = 0xff08
    const val TAB = 0xff09
    const val RETURN = 0xff0d
    const val ESC = 0xff1b
    const val HOME = 0xff50
    const val LEFT = 0xff51
    const val UP = 0xff52
    const val RIGHT = 0xff53
    const val DOWN = 0xff54
    const val PAGE_UP = 0xff55
    const val PAGE_DOWN = 0xff56
    const val END = 0xff57
    const val DELETE = 0xffff
    const val F1 = 0xffbe
    const val SHIFT = 0xffe1
    const val CTRL = 0xffe3
    const val ALT = 0xffe9
    const val SUPER = 0xffeb

    fun of(codePoint: Int): Int = when (codePoint) {
        '\n'.code, '\r'.code -> RETURN
        '\t'.code -> TAB
        '\b'.code, 0x7f -> BACKSPACE
        '€'.code -> 0x20ac
        // Typografische Zeichen der Handytastatur, die es auf der Pi-Tastatur nicht gibt
        '„'.code, '“'.code, '”'.code -> '"'.code
        '‚'.code, '‘'.code, '’'.code -> '\''.code
        '–'.code, '—'.code -> '-'.code
        0xa0, 0x202f -> ' '.code
        in 0x20..0xff -> codePoint
        else -> 0x01000000 or codePoint
    }

    fun ofText(text: String): List<Int> =
        text.replace("\r\n", "\n").replace("…", "...").codePoints().toArray().map { of(it) }
}
