package de.firemay.picommand.demo

import de.firemay.picommand.ssh.SecretShell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DemoPiTest {
    private fun asset(name: String) = listOf("src/main/assets/$name", "app/src/main/assets/$name").map(::File).first { it.exists() }.readText()

    /** Die Demo erkennt die echten Skripte der App – ändert sich eines, fällt es hier auf */
    @Test fun answersRealScripts() {
        assertEquals(9, DemoPi.answer(asset("metrics.sh")).out.split("---").size)
        assertTrue(DemoPi.answer(asset("status.sh")).out.startsWith("STATUS|"))
        assertTrue(DemoPi.answer(asset("info.sh")).out.lines().filter { it.isNotBlank() }.all { "|" in it })
    }

    @Test fun stateChanges() {
        val list = "systemctl list-units --type=service --all --no-legend --no-pager --plain"
        assertTrue("nginx.service loaded inactive" in DemoPi.answer(list).out)
        assertTrue(DemoPi.answer(SecretShell.sudo("systemctl start 'nginx.service'", "pi", false)).ok)
        assertTrue("nginx.service loaded active" in DemoPi.answer(list).out)
        val ps = "docker ps -a --format '{{json .}}'"
        DemoPi.answer("docker stop 3f1c9a7be201")
        assertTrue(DemoPi.answer(ps).out.lines().first { "pihole" in it }.contains("exited"))
        assertEquals("YES", DemoPi.answer("command -v docker >/dev/null 2>&1 && echo YES || echo NO").out.trim())
        val u = DemoPi.answer("journalctl --no-pager -o short -n 300 -u 'cron.service'").out.trim().lines()
        assertTrue(u.isNotEmpty() && u.all { "cron" in it.lowercase() })
    }

    @Test fun shellEchoesAndEdits() {
        val out = StringBuilder()
        val sh = DemoShell { out.append(it) }
        sh.start()
        out.clear()
        sh.input("hostnamex\u007f\r")
        assertTrue("\r\nraspberrypi\r\n" in out)
        out.clear()
        sh.input("\u001b[A\u001b[15~\u001bOP")
        assertEquals("", out.toString())
        assertFalse(DemoPi.shell("rm -rf /").second)
    }
}
