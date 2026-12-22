package de.firemay.picommand.desktop

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.Inflater

/** Zeigerform vom Pi (ARGB), [hotX]/[hotY] = Spitze */
class RfbCursor(val width: Int, val height: Int, val hotX: Int, val hotY: Int, val pixels: IntArray)

/**
 * Kleiner VNC-Client (RFB 3.8) ohne Android-Abhängigkeiten, damit er sich gegen ein echtes WayVNC testen lässt.
 * Läuft immer durch einen SSH-Tunnel; die Anmeldung und Verschlüsselung macht SSH, VNC selbst läuft ohne Passwort.
 */
class RfbClient(
    input: InputStream,
    private val output: OutputStream,
    /** Dekodiert ein JPEG der Größe w×h zu ARGB */
    private val jpeg: (data: ByteArray, w: Int, h: Int) -> IntArray,
    private val listener: Listener,
    /** Ohne Qualitätsstufe überträgt der Pi verlustfrei: scharfe Schrift und bei normalen Oberflächen kleiner als JPEG */
    private val encodings: IntArray = intArrayOf(ENC_TIGHT, ENC_ZRLE, ENC_COPYRECT, ENC_RAW, PSEUDO_CURSOR, PSEUDO_EXT_SIZE, PSEUDO_SIZE)
) {
    interface Listener {
        fun onSize(width: Int, height: Int)
        /** Geänderter Bereich in [pixels] (Zeilenlänge = Breite); läuft im Lese-Thread */
        fun onDamage(pixels: IntArray, stride: Int, x: Int, y: Int, w: Int, h: Int)
        fun onFrame()
        fun onCursor(cursor: RfbCursor?)
        fun onClipboard(text: String)
    }

    private val inp = DataInputStream(BufferedInputStream(input, 64 * 1024))
    private val sender = Executors.newSingleThreadExecutor { r -> Thread(r, "rfb-send").apply { isDaemon = true } }
    @Volatile private var closed = false
    @Volatile private var sendError: IOException? = null

    var width = 0; private set
    var height = 0; private set
    var name = ""; private set
    private var fb = IntArray(0)

    /** Der Pi erlaubt eine andere Auflösung anzufragen (nur ohne Monitor sinnvoll) */
    @Volatile var canResize = false; private set
    private var screenId = 0
    private var screenFlags = 0

    private val zlib = arrayOfNulls<Inflater>(4)
    private var zrle: Inflater? = null

    // ---------- Verbindungsaufbau ----------

    fun handshake() {
        val v = ByteArray(12).also { inp.readFully(it) }
        val version = String(v, Charsets.ISO_8859_1)
        if (!version.startsWith("RFB 003.")) throw IOException("Kein VNC-Server: ${version.trim()}")
        write("RFB 003.008\n".toByteArray(Charsets.ISO_8859_1))
        val n = inp.readUnsignedByte()
        if (n == 0) throw IOException(readReason())
        val types = ByteArray(n).also { inp.readFully(it) }
        if (types.none { it.toInt() == 1 }) throw IOException("Unerwartete Anmeldung: ${types.joinToString()}")
        write(byteArrayOf(1))
        if (inp.readInt() != 0) throw IOException(readReason())
        write(byteArrayOf(1)) // andere Verbindungen bestehen lassen
        val w = inp.readUnsignedShort()
        val h = inp.readUnsignedShort()
        inp.skipFully(16)
        name = String(readBlock(inp.readInt(), 64 * 1024), Charsets.UTF_8)
        // 32 Bit, Reihenfolge B G R X
        write(ByteBuffer.allocate(20).put(0).put(ByteArray(3)).put(32).put(24).put(0).put(1)
            .putShort(255).putShort(255).putShort(255).put(16).put(8).put(0).put(ByteArray(3)).array())
        val enc = encodings
        val b = ByteBuffer.allocate(4 + 4 * enc.size).put(2).put(0).putShort(enc.size.toShort())
        enc.forEach { b.putInt(it) }
        write(b.array())
        setSize(w, h)
    }

    private fun readReason() = String(readBlock(inp.readInt(), 64 * 1024), Charsets.UTF_8)

    private fun setSize(w: Int, h: Int) {
        if (w <= 0 || h <= 0 || w > MAX_SIDE || h > MAX_SIDE) throw IOException("Ungültige Bildgröße ${w}x$h")
        width = w
        height = h
        fb = IntArray(w * h) { BLACK }
        listener.onSize(w, h)
    }

    // ---------- Empfangen ----------

    /** Liest bis zum Ende der Verbindung. Blockiert – in einem eigenen Thread aufrufen. */
    fun run() {
        requestUpdate(false)
        while (!closed) {
            when (val type = inp.readUnsignedByte()) {
                0 -> { readUpdate(); requestUpdate(true) }
                1 -> { inp.skipFully(3); val n = inp.readUnsignedShort(); inp.skipFully(n * 6) } // Farbtabelle, unbenutzt
                2 -> {} // Klingel
                3 -> {
                    inp.skipFully(3)
                    val text = readBlock(inp.readInt(), MAX_CLIPBOARD)
                    listener.onClipboard(String(text, Charsets.ISO_8859_1).replace("\r\n", "\n"))
                }
                else -> throw IOException("Unbekannte VNC-Nachricht $type")
            }
            sendError?.let { throw it }
        }
    }

    private fun readUpdate() {
        inp.readUnsignedByte()
        var n = inp.readUnsignedShort()
        while (n-- > 0) {
            val x = inp.readUnsignedShort()
            val y = inp.readUnsignedShort()
            val w = inp.readUnsignedShort()
            val h = inp.readUnsignedShort()
            when (val enc = inp.readInt()) {
                PSEUDO_SIZE -> setSize(w, h)
                PSEUDO_EXT_SIZE -> readExtendedSize(x, y, w, h)
                PSEUDO_CURSOR -> readCursor(x, y, w, h)
                else -> {
                    if (x + w > width || y + h > height) throw IOException("Bildbereich außerhalb des Bildschirms")
                    if (w > 0 && h > 0) {
                        when (enc) {
                            ENC_RAW -> readRaw(x, y, w, h)
                            ENC_COPYRECT -> readCopy(x, y, w, h)
                            ENC_TIGHT -> readTight(x, y, w, h)
                            ENC_ZRLE -> readZrle(x, y, w, h)
                            else -> throw IOException("Unbekannte Kodierung $enc")
                        }
                        listener.onDamage(fb, width, x, y, w, h)
                    }
                }
            }
        }
        listener.onFrame()
    }

    private fun readExtendedSize(reason: Int, status: Int, w: Int, h: Int) {
        val screens = inp.readUnsignedByte()
        inp.skipFully(3)
        for (i in 0 until screens) {
            val id = inp.readInt()
            inp.skipFully(8)
            val flags = inp.readInt()
            if (i == 0) { screenId = id; screenFlags = flags }
        }
        canResize = screens == 1
        // Abgelehnte Anfrage dieser App: Größe bleibt
        if (reason == 1 && status != 0) return
        if (w != width || h != height) setSize(w, h)
    }

    private fun readCursor(hotX: Int, hotY: Int, w: Int, h: Int) {
        if (w == 0 || h == 0) { listener.onCursor(null); return }
        if (w > 512 || h > 512) throw IOException("Mauszeiger zu groß")
        val px = ByteArray(w * h * 4).also { inp.readFully(it) }
        val row = (w + 7) / 8
        val mask = ByteArray(row * h).also { inp.readFully(it) }
        val out = IntArray(w * h) { i ->
            val on = mask[(i / w) * row + (i % w) / 8].toInt() shr (7 - (i % w) % 8) and 1
            if (on == 1) bgrx(px, i * 4) else 0
        }
        listener.onCursor(RfbCursor(w, h, hotX, hotY, out))
    }

    private fun readRaw(x: Int, y: Int, w: Int, h: Int) {
        val row = ByteArray(w * 4)
        for (j in 0 until h) {
            inp.readFully(row)
            var o = (y + j) * width + x
            for (i in 0 until w) fb[o++] = bgrx(row, i * 4)
        }
    }

    private fun readCopy(x: Int, y: Int, w: Int, h: Int) {
        val sx = inp.readUnsignedShort()
        val sy = inp.readUnsignedShort()
        if (sx + w > width || sy + h > height) throw IOException("Bildbereich außerhalb des Bildschirms")
        val rows = if (sy < y) h - 1 downTo 0 else 0 until h
        for (j in rows) System.arraycopy(fb, (sy + j) * width + sx, fb, (y + j) * width + x, w)
    }

    // ---------- Tight ----------

    private fun readTight(x: Int, y: Int, w: Int, h: Int) {
        val ctl = inp.readUnsignedByte()
        for (i in 0..3) if (ctl shr i and 1 == 1) { zlib[i]?.end(); zlib[i] = null }
        when (val type = ctl shr 4) {
            8 -> {
                val c = rgb(ByteArray(3).also { inp.readFully(it) }, 0)
                for (j in 0 until h) { val o = (y + j) * width + x; fb.fill(c, o, o + w) }
            }
            9 -> {
                val data = readBlock(readCompact(), MAX_BLOCK)
                val px = jpeg(data, w, h)
                if (px.size < w * h) throw IOException("JPEG passt nicht")
                for (j in 0 until h) System.arraycopy(px, j * w, fb, (y + j) * width + x, w)
            }
            in 0..7 -> {
                val stream = type and 3
                val filter = if (type and 4 != 0) inp.readUnsignedByte() else 0
                when (filter) {
                    0 -> {
                        val d = readTightData(stream, w * h * 3)
                        var s = 0
                        for (j in 0 until h) { var o = (y + j) * width + x; repeat(w) { fb[o++] = rgb(d, s); s += 3 } }
                    }
                    1 -> {
                        val n = inp.readUnsignedByte() + 1
                        val raw = ByteArray(n * 3).also { inp.readFully(it) }
                        val pal = IntArray(256) { if (it < n) rgb(raw, it * 3) else BLACK }
                        val row = if (n == 2) (w + 7) / 8 else w
                        val d = readTightData(stream, row * h)
                        for (j in 0 until h) {
                            val o = (y + j) * width + x
                            for (i in 0 until w) fb[o + i] =
                                if (n == 2) pal[d[j * row + i / 8].toInt() shr (7 - i % 8) and 1] else pal[d[j * row + i].toInt() and 255]
                        }
                    }
                    2 -> gradient(readTightData(stream, w * h * 3), x, y, w, h)
                    else -> throw IOException("Unbekannter Tight-Filter $filter")
                }
            }
            else -> throw IOException("Unbekannter Tight-Typ $type")
        }
    }

    private fun gradient(d: ByteArray, x: Int, y: Int, w: Int, h: Int) {
        var above = IntArray(w * 3)
        var cur = IntArray(w * 3)
        for (j in 0 until h) {
            for (i in 0 until w * 3) {
                val left = if (i >= 3) cur[i - 3] else 0
                val corner = if (i >= 3) above[i - 3] else 0
                cur[i] = (d[j * w * 3 + i].toInt() + (left + above[i] - corner).coerceIn(0, 255)) and 255
            }
            val o = (y + j) * width + x
            for (i in 0 until w) fb[o + i] = BLACK or (cur[i * 3] shl 16) or (cur[i * 3 + 1] shl 8) or cur[i * 3 + 2]
            val t = above; above = cur; cur = t
        }
    }

    private fun readTightData(stream: Int, size: Int): ByteArray {
        if (size < 12) return ByteArray(size).also { inp.readFully(it) }
        val data = readBlock(readCompact(), MAX_BLOCK)
        val inf = zlib[stream] ?: Inflater().also { zlib[stream] = it }
        inf.setInput(data)
        val out = ByteArray(size)
        inflate(inf, out, size)
        return out
    }

    private fun readCompact(): Int {
        var b = inp.readUnsignedByte()
        var n = b and 0x7f
        if (b and 0x80 != 0) {
            b = inp.readUnsignedByte()
            n = n or (b and 0x7f shl 7)
            if (b and 0x80 != 0) n = n or (inp.readUnsignedByte() shl 14)
        }
        return n
    }

    private fun inflate(inf: Inflater, out: ByteArray, size: Int) {
        var n = 0
        while (n < size) {
            val r = try { inf.inflate(out, n, size - n) } catch (e: java.util.zip.DataFormatException) { throw IOException("Bilddaten beschädigt", e) }
            if (r == 0 && (inf.needsInput() || inf.finished() || inf.needsDictionary())) throw IOException("Bilddaten unvollständig")
            n += r
        }
    }

    // ---------- ZRLE ----------

    private inner class ZrleReader(private val inf: Inflater) {
        private val buf = ByteArray(16 * 1024)
        private var pos = 0
        private var len = 0
        fun u8(): Int {
            if (pos == len) {
                len = try { inf.inflate(buf) } catch (e: java.util.zip.DataFormatException) { throw IOException("Bilddaten beschädigt", e) }
                pos = 0
                if (len == 0) throw IOException("Bilddaten unvollständig")
            }
            return buf[pos++].toInt() and 255
        }
        /** Reihenfolge B G R */
        fun pixel(): Int { val b = u8(); val g = u8(); val r = u8(); return BLACK or (r shl 16) or (g shl 8) or b }
        fun runLength(): Int { var n = 1; while (true) { val b = u8(); n += b; if (b != 255) return n } }
    }

    private fun readZrle(x: Int, y: Int, w: Int, h: Int) {
        val data = readBlock(inp.readInt(), MAX_BLOCK)
        val inf = zrle ?: Inflater().also { zrle = it }
        inf.setInput(data)
        val r = ZrleReader(inf)
        val tile = IntArray(64 * 64)
        for (ty in 0 until h step 64) for (tx in 0 until w step 64) {
            val tw = minOf(64, w - tx)
            val th = minOf(64, h - ty)
            val total = tw * th
            val sub = r.u8()
            val palSize = sub and 127
            val pal = IntArray(128)
            if (sub and 128 == 0) {
                when {
                    palSize == 0 -> for (i in 0 until total) tile[i] = r.pixel()
                    palSize == 1 -> tile.fill(r.pixel(), 0, total)
                    palSize <= 16 -> {
                        for (i in 0 until palSize) pal[i] = r.pixel()
                        val bits = if (palSize == 2) 1 else if (palSize <= 4) 2 else 4
                        for (j in 0 until th) {
                            var left = 0
                            var b = 0
                            for (i in 0 until tw) {
                                if (left == 0) { b = r.u8(); left = 8 }
                                left -= bits
                                tile[j * tw + i] = pal[b shr left and ((1 shl bits) - 1)]
                            }
                        }
                    }
                    else -> throw IOException("Unbekannte ZRLE-Kachel $sub")
                }
            } else {
                for (i in 0 until palSize) pal[i] = r.pixel()
                var i = 0
                while (i < total) {
                    val c: Int
                    val run: Int
                    if (palSize == 0) { c = r.pixel(); run = r.runLength() }
                    else { val k = r.u8(); c = pal[k and 127]; run = if (k and 128 != 0) r.runLength() else 1 }
                    if (i + run > total) throw IOException("Bilddaten beschädigt")
                    tile.fill(c, i, i + run)
                    i += run
                }
            }
            for (j in 0 until th) System.arraycopy(tile, j * tw, fb, (y + ty + j) * width + x + tx, tw)
        }
    }

    // ---------- Senden ----------

    private val updatesWanted = Object()
    @Volatile private var paused = false
    private var pendingRequest = false

    /** Pausiert die Übertragung, solange die App im Hintergrund ist */
    fun setPaused(p: Boolean) = synchronized(updatesWanted) {
        paused = p
        if (!p && pendingRequest) { pendingRequest = false; requestUpdate(true) }
    }

    private fun requestUpdate(incremental: Boolean) = synchronized(updatesWanted) {
        if (paused) { pendingRequest = true; return@synchronized }
        send(ByteBuffer.allocate(10).put(3).put(if (incremental) 1 else 0).putShort(0).putShort(0)
            .putShort(width.toShort()).putShort(height.toShort()).array())
    }

    @Volatile private var move = 0L
    private val moveQueued = AtomicBoolean(false)

    /** Reine Bewegung: Zwischenschritte dürfen entfallen, wenn die Leitung langsam ist */
    fun move(x: Int, y: Int, buttons: Int) {
        move = pack(x, y, buttons)
        if (moveQueued.compareAndSet(false, true)) enqueue { moveQueued.set(false); writePointer(move) }
    }

    /** Tastenwechsel und Mausrad: jedes Ereignis zählt */
    fun pointer(x: Int, y: Int, buttons: Int) {
        val p = pack(x, y, buttons)
        move = p
        enqueue { writePointer(p) }
    }

    private fun pack(x: Int, y: Int, b: Int) =
        (b.toLong() shl 32) or (x.coerceIn(0, width - 1).toLong() shl 16) or y.coerceIn(0, height - 1).toLong()

    private fun writePointer(p: Long) = write(ByteBuffer.allocate(6).put(5).put((p shr 32).toByte())
        .putShort((p shr 16).toShort()).putShort(p.toShort()).array())

    fun key(keysym: Int, down: Boolean) =
        send(ByteBuffer.allocate(8).put(4).put(if (down) 1 else 0).putShort(0).putInt(keysym).array())

    /** Zwischenablage auf dem Pi setzen (das Protokoll kennt hier nur westeuropäische Zeichen) */
    fun clipboard(text: String) {
        val b = text.toByteArray(Charsets.ISO_8859_1)
        send(ByteBuffer.allocate(8 + b.size).put(6).put(ByteArray(3)).putInt(b.size).put(b).array())
    }

    fun requestSize(w: Int, h: Int) {
        if (!canResize) return
        send(ByteBuffer.allocate(24).put(-5).put(0).putShort(w.toShort()).putShort(h.toShort()).put(1).put(0)
            .putInt(screenId).putShort(0).putShort(0).putShort(w.toShort()).putShort(h.toShort()).putInt(screenFlags).array())
    }

    private fun send(data: ByteArray) = enqueue { write(data) }

    private fun enqueue(block: () -> Unit) {
        if (closed) return
        runCatching { sender.execute { try { if (!closed) block() } catch (e: IOException) { sendError = e } } }
    }

    private fun write(data: ByteArray) {
        output.write(data)
        output.flush()
    }

    /** Wartet kurz, bis alles Gesendete draußen ist, und beendet den Client */
    fun close() {
        sender.shutdown()
        runCatching { sender.awaitTermination(500, java.util.concurrent.TimeUnit.MILLISECONDS) }
        closed = true
        sender.shutdownNow()
    }

    // ---------- Hilfen ----------

    private fun readBlock(n: Int, max: Int): ByteArray {
        if (n < 0 || n > max) throw IOException("Ungültige Datenlänge $n")
        return ByteArray(n).also { inp.readFully(it) }
    }

    private fun DataInputStream.skipFully(n: Int) { readFully(ByteArray(n)) }
    private fun bgrx(b: ByteArray, o: Int) =
        BLACK or (b[o + 2].toInt() and 255 shl 16) or (b[o + 1].toInt() and 255 shl 8) or (b[o].toInt() and 255)
    private fun rgb(b: ByteArray, o: Int) =
        BLACK or (b[o].toInt() and 255 shl 16) or (b[o + 1].toInt() and 255 shl 8) or (b[o + 2].toInt() and 255)

    companion object {
        private const val BLACK = 0xFF000000.toInt()
        private const val MAX_SIDE = 8192
        private const val MAX_BLOCK = 64 * 1024 * 1024
        private const val MAX_CLIPBOARD = 4 * 1024 * 1024
        const val ENC_RAW = 0
        const val ENC_COPYRECT = 1
        const val ENC_TIGHT = 7
        const val ENC_ZRLE = 16
        const val PSEUDO_CURSOR = -239
        const val PSEUDO_SIZE = -223
        const val PSEUDO_EXT_SIZE = -308
    }
}
