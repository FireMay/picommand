package de.firemay.picommand.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyStreamTest {
    private val out = StringBuilder()
    private fun KeyStream.feed(new: String) = update(new).let { e -> repeat(e.deletes) { out.append('<') }; out.append(e.insert) }

    @Test fun fastTypingKeepsEveryLetterOnce() {
        val s = KeyStream()
        var f = KeyStream.FILL
        for (c in "Hallo@Pi") { f += c; s.feed(f) }
        assertEquals("Hallo@Pi", out.toString())
    }

    @Test fun letterThatStillUsesTheOldContent() {
        val s = KeyStream()
        s.feed(KeyStream.FILL + "Ha")
        s.reset()
        // Die Tastatur kannte das Leeren noch nicht
        s.feed(KeyStream.FILL + "Hal")
        s.reset()
        s.feed(KeyStream.FILL + "l")
        assertEquals("Hall", out.toString())
    }

    @Test fun backspaceNeverRunsDry() {
        val s = KeyStream()
        var f = KeyStream.FILL
        repeat(200) { f = f.dropLast(1); s.feed(f); if (s.needsReset) { s.reset(); f = s.text } }
        assertEquals("<".repeat(200), out.toString())
        // Rücktaste, die das Auffüllen noch nicht mitbekommen hat
        out.clear()
        s.feed(KeyStream.FILL.dropLast(20)); out.clear(); s.reset(); s.feed(KeyStream.FILL.dropLast(21))
        assertEquals("<", out.toString())
    }

    @Test fun replacedWord() {
        val s = KeyStream()
        s.feed(KeyStream.FILL + "sl"); s.feed(KeyStream.FILL + "ls")
        assertEquals("sl<<ls", out.toString())
        assertTrue(!s.needsReset)
    }
}
