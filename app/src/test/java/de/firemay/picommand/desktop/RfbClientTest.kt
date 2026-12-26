package de.firemay.picommand.desktop

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.zip.Deflater

class RfbClientTest {
    private class Rec : RfbClient.Listener {
        var w = 0; var h = 0; var px = IntArray(0); var frames = 0; var clip = ""
        override fun onSize(width: Int, height: Int) { w = width; h = height }
        override fun onDamage(pixels: IntArray, stride: Int, x: Int, y: Int, w: Int, h: Int) { px = pixels.copyOf() }
        override fun onFrame() { frames++ }
        override fun onCursor(cursor: RfbCursor?) {}
        override fun onClipboard(text: String) { clip = text }
    }

    private fun server(w: Int, h: Int, body: DataOutputStream.() -> Unit): ByteArray {
        val b = ByteArrayOutputStream()
        DataOutputStream(b).apply {
            writeBytes("RFB 003.008\n"); writeByte(1); writeByte(1); writeInt(0)
            writeShort(w); writeShort(h); write(ByteArray(16)); writeInt(2); writeBytes("Pi")
            body()
        }
        return b.toByteArray()
    }

    private fun DataOutputStream.rect(x: Int, y: Int, w: Int, h: Int, enc: Int) {
        writeByte(0); writeByte(0); writeShort(1); writeShort(x); writeShort(y); writeShort(w); writeShort(h); writeInt(enc)
    }

    private fun play(data: ByteArray): Pair<Rec, Throwable?> {
        val rec = Rec()
        val c = RfbClient(ByteArrayInputStream(data), ByteArrayOutputStream(), { _, _, _ -> IntArray(0) }, rec)
        c.handshake()
        return rec to runCatching { c.run() }.exceptionOrNull().also { c.close() }
    }

    @Test fun rawAndTightFill() {
        val (r, _) = play(server(2, 1) {
            rect(0, 0, 2, 1, 0); write(byteArrayOf(1, 2, 3, 0, 4, 5, 6, 0))
            rect(1, 0, 1, 1, 7); writeByte(0x80); write(byteArrayOf(10, 20, 30))
        })
        assertEquals(2, r.frames)
        assertArrayEquals(intArrayOf(0xFF030201.toInt(), 0xFF0A141E.toInt()), r.px)
    }

    @Test fun tightPaletteCompressed() {
        val rows = ByteArray(16) { if (it % 2 == 0) 0b10101010.toByte() else 0 }
        val z = Deflater().run { setInput(rows); val o = ByteArray(200); val n = deflate(o, 0, 200, Deflater.SYNC_FLUSH); o.copyOf(n) }
        val (r, _) = play(server(8, 16) {
            rect(0, 0, 8, 16, 7); writeByte(0x40); writeByte(1); writeByte(1)
            write(byteArrayOf(0, 0, 0, 1, 1, 1)); writeByte(z.size); write(z)
        })
        assertEquals(0xFF010101.toInt(), r.px[0]); assertEquals(0xFF000000.toInt(), r.px[1]); assertEquals(0xFF000000.toInt(), r.px[8])
    }

    @Test fun rejectsRectanglesOutsideAndHugeData() {
        assertTrue(play(server(2, 2) { rect(1, 1, 2, 2, 0) }).second is IOException)
        assertTrue(play(server(2, 2) { writeByte(3); write(ByteArray(3)); writeInt(Int.MAX_VALUE) }).second is IOException)
        assertTrue(play(server(2, 2) { rect(0, 0, 60000, 60000, RfbClient.PSEUDO_SIZE) }).second is IOException)
    }

    @Test fun clipboardFromPi() {
        val (r, _) = play(server(1, 1) { writeByte(3); write(ByteArray(3)); writeInt(5); write("Grüße".toByteArray(Charsets.ISO_8859_1)) })
        assertEquals("Grüße", r.clip)
    }

    @Test fun keysForText() {
        assertEquals(listOf(0xe4, 0x20ac, Keys.RETURN, '"'.code, 0x01000000 or 0x1F600), Keys.ofText("ä€\r\n„\uD83D\uDE00"))
    }

    @Test fun viewportMapsAndStaysInside() {
        val v = Viewport().withSizes(1000f, 2000f, 1000, 500)
        assertEquals(750f, v.y, 0.1f)
        assertEquals(250f, v.toDesktopY(1000f), 0.1f)
        val z = v.zoomBy(4f, 500f, 1000f)
        assertEquals(500f, z.toDesktopX(500f), 0.5f)
        val far = z.panBy(99999f, 0f)
        assertEquals(0f, far.x, 0.1f)
        val f = far.follow(999f, 499f)
        assertTrue(f.x + 999f * f.scale <= 1000f)
        // Vergrößert: jede Mausbewegung schiebt das Bild mit, nicht erst am Rand, und am Ende steht der Zeiger in der Mitte
        val mid = z.panBy(-(z.x + 500f * z.scale - 500f), 0f)
        var g = mid.follow(560f, 250f)
        assertTrue(g.x < mid.x)
        repeat(40) { g = g.follow(560f, 250f) }
        assertEquals(500f, g.x + 560f * g.scale, 1f)
        assertEquals(1f, z.zoomBy(0.001f, 0f, 0f).zoom, 0.001f)
    }
}
