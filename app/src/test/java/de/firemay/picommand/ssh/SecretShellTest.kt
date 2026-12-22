package de.firemay.picommand.ssh

import de.firemay.picommand.flash.Sha512Crypt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

/** Führt die erzeugten Befehle in echten Shells aus – so, wie es sshd auf dem Pi tut. */
class SecretShellTest {
    @get:Rule val tmp = TemporaryFolder()

    private data class R(val out: String, val code: Int)

    /** Nachgebautes sudo: liest wie `sudo -S` eine Zeile Passwort und protokolliert seine Argumente */
    private fun fakeSudo(password: String?): File {
        val dir = tmp.newFolder()
        File(dir, "sudo").apply {
            writeText(buildString {
                append("#!/bin/sh\necho \"\$*\" >> '${dir.path}/sudo.log'\n")
                append("[ \"\$1\" = -S ] && shift 3 || shift 1\n")
                if (password != null) append("IFS= read -r p; [ \"\$p\" = ${shQuote(password)} ] || { echo falsch; exit 1; }\n")
                append("exec \"\$@\"\n")
            })
            setExecutable(true)
        }
        return dir
    }

    private fun run(shell: String, password: String, command: String, sudoDir: File): R {
        val pb = ProcessBuilder(shell, "-c", SecretShell.REMOTE).redirectErrorStream(true)
        pb.environment()["PATH"] = sudoDir.path + ":" + System.getenv("PATH")
        val p = pb.start()
        p.outputStream.use { it.write(SecretShell.stdin(password, command)) }
        val out = p.inputStream.bufferedReader().readText()
        assertTrue(p.waitFor(20, TimeUnit.SECONDS))
        return R(out.trim(), p.exitValue())
    }

    private val pw = "ge'heim \"x\\y \$HOME ä"

    @Test fun passwordReachesSudoAndExitCodeIsKept() = listOf("sh", "bash").forEach { sh ->
        val r = run(sh, pw, SecretShell.sudo("echo \"hallo 'du' ä\"; exit 7", "pi", true), fakeSudo(pw))
        assertEquals(R("hallo 'du' ä", 7), r)
    }

    @Test fun passwordIsSkippedWhenSudoDoesNotAsk() {
        val r = run("bash", pw, SecretShell.sudo("cat; echo fertig", "pi", true), fakeSudo(null))
        assertEquals(R("fertig", 0), r)
    }

    @Test fun worksForRootAndPasswordlessSudo() {
        assertEquals(R("ok", 0), run("sh", "", SecretShell.sudo("echo ok", "root", false), fakeSudo(null)))
        assertEquals(R("ok", 0), run("sh", "", SecretShell.sudo("echo ok", "pi", false), fakeSudo(null)))
    }

    @Test fun severalSudoCallsInOneCommand() {
        val s = SecretShell.sudo("echo x", "pi", true)
        assertEquals(R("a\nx\nb\nx", 0), run("bash", pw, "echo a; $s; echo b; $s 2>&1", fakeSudo(pw)))
    }

    @Test fun secretsAreNotInProcessListOrSudoLog() {
        val dir = fakeSudo(pw)
        val r = run("bash", pw, SecretShell.sudo("ps axww -o args; : STRENG-GEHEIM", "pi", true), dir)
        assertTrue(r.out.contains("PC_PW")) // die Prozessliste ist wirklich angekommen
        assertFalse(r.out.contains("STRENG-GEHEIM"))
        assertFalse(r.out.contains("heim \"x"))
        val log = File(dir, "sudo.log").readText()
        assertFalse(log.contains("STRENG-GEHEIM") || log.contains("heim \"x"))
    }

    @Test fun plainCommandsAreRecognized() {
        assertFalse(SecretShell.needsStdin("ls -la"))
        assertTrue(SecretShell.needsStdin("x; " + SecretShell.sudo("ls", "pi", true)))
    }

    @Test fun curlOptionEscapes() =
        assertEquals("user = \"a:b\\\"c\\\\d\\n\"", SecretShell.curlOption("user", "a:b\"c\\d\n"))

    @Test fun fingerprintAndChangedHostKey() {
        val key = java.util.Base64.getEncoder().encodeToString("abc".toByteArray())
        assertEquals("SHA256:ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0", HostKeyUtil.fingerprint(key))
        assertEquals(com.jcraft.jsch.HostKeyRepository.OK, PinnedHostKeyRepository(key).check("h", "abc".toByteArray()))
        assertEquals(com.jcraft.jsch.HostKeyRepository.CHANGED, PinnedHostKeyRepository(key).check("h", "abd".toByteArray()))
        assertEquals(com.jcraft.jsch.HostKeyRepository.NOT_INCLUDED, PinnedHostKeyRepository("").check("h", "abc".toByteArray()))
    }

    @Test fun unconfirmedHostKeyIsRefusedInBackground() {
        HostKeyPrompt.uiVisible = false
        assertFalse(HostKeyPrompt.ask("Pi", "10.0.0.1", "ssh-ed25519", "SHA256:x"))
    }

    /** Prüfwert von `openssl passwd -6 -salt saltstring` */
    @Test fun sha512Crypt() = assertEquals(
        "\$6\$saltstring\$svn8UoSVapNtMuq1ukKS4tPQd8iKwSMHWjl/O817G3uBnIFNjnQJuesI68u4OTLiBFdcbYEdFCoEOfaS35inz1",
        Sha512Crypt.hash("Hello world!", "saltstring"))
}
