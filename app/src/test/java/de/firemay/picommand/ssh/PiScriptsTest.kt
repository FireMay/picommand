package de.firemay.picommand.ssh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class PiScriptsTest {
    private fun asset(name: String) = File("src/main/assets/$name").readText()

    /** Schlägt fehl, wenn ein Skript geändert wurde: dann Nummer im Skript erhöhen und hier Nummer und Prüfsumme anpassen. */
    @Test fun changedScriptsNeedANewNumber() {
        val expected = mapOf(
            "picommand_backup.sh" to (2 to "97fdfa996cfb68b0"),
            "ha_mqtt.sh" to (2 to "b329ddbc440b7a0d"),
            "picommand_mcp.py" to (2 to "f1923c9eb7441d34")
        )
        assertEquals(expected, expected.mapValues { (name, _) ->
            val sha = MessageDigest.getInstance("SHA-256").digest(asset(name).toByteArray()).joinToString("") { "%02x".format(it) }
            PiScripts.versionOf(asset(name)) to sha.take(16)
        })
    }

    @Test fun onlyOlderScriptsAreReported() {
        val out = "SCR=BACKUP||0\nSCR=MQTT|1|3\nSCR=MCP|2|0\nSCR=APPS|/opt/picommand-apps/x/docker-compose.yml\nquatsch"
        assertEquals(listOf(PiScripts.Outdated(PiScripts.Kind.BACKUP), PiScripts.Outdated(PiScripts.Kind.MQTT, true), PiScripts.Outdated(PiScripts.Kind.APPS)),
            PiScripts.parse(out) { 2 })
        // Neuere Skripte (von einem Handy mit neuerer App) werden nicht zurückgestuft
        assertTrue(PiScripts.parse("SCR=BACKUP|3|0") { 2 }.isEmpty())
    }

    @Test fun checkCommandReadsTheNumber() {
        val f = File.createTempFile("skript", ".sh").apply { writeText(asset("picommand_backup.sh")) }
        val cmd = PiScripts.checkCmd.replace(PiScripts.Kind.BACKUP.path, f.path)
        val p = ProcessBuilder("sh", "-c", cmd).start()
        assertEquals("SCR=BACKUP|2|0", p.inputStream.bufferedReader().readText().trim())
        f.delete()
    }
}
