package de.firemay.picommand.desktop

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.jcraft.jsch.ChannelDirectStreamLocal
import com.jcraft.jsch.ChannelExec
import de.firemay.picommand.data.Device
import de.firemay.picommand.ssh.Scripts
import de.firemay.picommand.ssh.SshClient
import de.firemay.picommand.ssh.friendlyError
import de.firemay.picommand.ssh.shQuote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * Eine Desktop-Verbindung: startet WayVNC auf dem Pi (nur als Socket-Datei des Benutzers, kein Netzwerk-Port)
 * und holt Bild und Eingaben durch eine eigene SSH-Verbindung. Endet die Verbindung, endet auch WayVNC.
 */
class DesktopSession(val device: Device) : RfbClient.Listener {
    sealed interface State {
        data object Connecting : State
        data object Running : State
        /** [code]: Kürzel aus desktop_start.sh oder "" bei einem Verbindungsfehler */
        data class Failed(val code: String, val detail: String) : State
    }

    val state = MutableStateFlow<State>(State.Connecting)
    /** Zählt bei jedem neuen Bild hoch */
    val version = MutableStateFlow(0L)
    val cursor = MutableStateFlow<Pair<RfbCursor, Bitmap>?>(null)
    val size = MutableStateFlow(0 to 0)
    val piClipboard = MutableStateFlow<String?>(null)
    val memoryMb = MutableStateFlow(0)
    @Volatile var bitmap: Bitmap? = null; private set
    @Volatile private var closed = false
    @Volatile var rfb: RfbClient? = null; private set

    private val client = SshClient(device)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start() { scope.launch { runSession() } }

    private suspend fun runSession() {
        try {
            val s = client.session()
            val ex = s.openChannel("exec") as ChannelExec
            ex.setCommand("sh -c " + shQuote(Scripts.get("desktop_start.sh")) + " sh")
            // Bleibt offen, bis die Sitzung endet – daran erkennt das Skript, dass es aufräumen soll
            val alive = ex.outputStream
            val out = ex.inputStream.bufferedReader()
            ex.connect(10_000)
            val reader = scope.launch { firstLine = out.readLine() }
            withTimeoutOrNull(20_000) { reader.join() }
            val p = firstLine.orEmpty().split('|')
            if (p[0] != "OK") {
                fail(p.getOrElse(1) { "START" }, p.getOrElse(2) { "" }.trim())
                return
            }
            memoryMb.value = p.getOrNull(2)?.toIntOrNull() ?: 0
            val ch = s.openChannel("direct-streamlocal@openssh.com") as ChannelDirectStreamLocal
            ch.setSocketPath(p[1])
            val input = ch.inputStream
            val output = ch.outputStream
            ch.connect(10_000)
            val c = RfbClient(input, output, ::decodeJpeg, this)
            rfb = c
            c.handshake()
            if (closed) { shutdown(); return }
            state.value = State.Running
            scope.launch {
                while (!closed && state.value == State.Running) {
                    if (runCatching { alive.write('.'.code); alive.flush() }.isFailure) break
                    kotlinx.coroutines.delay(30_000)
                }
            }
            c.run()
        } catch (e: Throwable) {
            if (!closed) fail("", if (e is java.io.EOFException) "" else friendlyError(e))
        }
        if (closed) shutdown()
    }

    @Volatile private var firstLine: String? = null

    private fun fail(code: String, detail: String) {
        if (!closed) state.value = State.Failed(code, detail)
        shutdown()
    }

    private fun shutdown() {
        runCatching { rfb?.close() }
        runCatching { client.disconnect() }
    }

    fun close() {
        if (closed) return
        closed = true
        // Netzwerk nie im Oberflächen-Thread
        scope.launch { shutdown() }
    }

    /** Passt die Auflösung des Pi an (geht nur ohne Monitor). Die alte stellt desktop_start.sh am Ende wieder ein. */
    fun fitTo(w: Int, h: Int) { rfb?.requestSize(w, h) }

    // ---------- Bild ----------

    private fun decodeJpeg(data: ByteArray, w: Int, h: Int): IntArray {
        val b = BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IOException("JPEG")
        if (b.width < w || b.height < h) throw IOException("JPEG")
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        b.recycle()
        return px
    }

    override fun onSize(width: Int, height: Int) {
        bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        size.value = width to height
    }

    override fun onDamage(pixels: IntArray, stride: Int, x: Int, y: Int, w: Int, h: Int) {
        bitmap?.setPixels(pixels, y * stride + x, stride, x, y, w, h)
    }

    override fun onFrame() { version.value++ }

    override fun onCursor(cursor: RfbCursor?) {
        this.cursor.value = cursor?.let { it to Bitmap.createBitmap(it.pixels, it.width, it.height, Bitmap.Config.ARGB_8888) }
    }

    override fun onClipboard(text: String) { if (text.isNotEmpty()) piClipboard.value = text }

    // ---------- Eingaben ----------

    /** Tippt eine Taste, dabei gehaltene Zusatztasten (Strg, Alt …) eingeschlossen */
    fun tapKey(keysym: Int, modifiers: Collection<Int> = emptyList()) {
        val c = rfb ?: return
        modifiers.forEach { c.key(it, true) }
        c.key(keysym, true)
        c.key(keysym, false)
        modifiers.reversed().forEach { c.key(it, false) }
    }

    fun type(text: String, modifiers: Collection<Int> = emptyList()) = Keys.ofText(text).forEach { tapKey(it, modifiers) }
}
