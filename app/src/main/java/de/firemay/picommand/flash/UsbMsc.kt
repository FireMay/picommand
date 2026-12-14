package de.firemay.picommand.flash

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * USB-Massenspeicher (Bulk-Only Transport, SCSI) – z. B. ein USB-SD-Kartenleser am Handy.
 * Schreibt und liest direkt Sektoren, ohne Root und ohne Android-Dateisystem.
 */
class UsbMsc(private val usbManager: UsbManager, val device: UsbDevice) : Fat32.BlockIO, Closeable {

    private var conn: UsbDeviceConnection? = null
    private lateinit var intf: UsbInterface
    private lateinit var epIn: UsbEndpoint
    private lateinit var epOut: UsbEndpoint
    private var tag = 1

    var blockSize = 512; private set
    var blocks = 0L; private set
    val capacityBytes get() = blocks * blockSize
    var vendor = ""; private set

    companion object {
        private const val TIMEOUT = 20_000
        private const val CHUNK_BLOCKS = 256   // 128 KiB je SCSI-Befehl

        fun findInterface(d: UsbDevice): UsbInterface? =
            (0 until d.interfaceCount).map { d.getInterface(it) }.firstOrNull {
                it.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE && it.interfaceSubclass == 6 && it.interfaceProtocol == 0x50
            }

        fun isMassStorage(d: UsbDevice) = findInterface(d) != null
    }

    fun open() {
        intf = findInterface(device) ?: throw IOException("Kein USB-Speicher")
        for (i in 0 until intf.endpointCount) {
            val ep = intf.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep else epOut = ep
            }
        }
        val c = usbManager.openDevice(device) ?: throw IOException("USB-Gerät lässt sich nicht öffnen (Berechtigung?)")
        if (!c.claimInterface(intf, true)) { c.close(); throw IOException("USB-Schnittstelle belegt") }
        conn = c
        // Inquiry (Herstellername), dann warten bis Medium bereit
        runCatching {
            val buf = ByteArray(36)
            command(byteArrayOf(0x12, 0, 0, 0, 36, 0), 36, true, buf, 0)
            vendor = (String(buf, 8, 8) + " " + String(buf, 16, 16)).replace(Regex("\\s+"), " ").trim()
        }
        var ready = false
        for (i in 0 until 10) {
            if (command(ByteArray(6), 0, false, null, 0) == 0) { ready = true; break }
            requestSense()
            Thread.sleep(500)
        }
        if (!ready) throw IOException("Keine SD-Karte im Kartenleser?")
        val cap = ByteArray(8)
        if (command(byteArrayOf(0x25, 0, 0, 0, 0, 0, 0, 0, 0, 0), 8, true, cap, 0) != 0) throw IOException("Kapazität nicht lesbar")
        val bb = ByteBuffer.wrap(cap).order(ByteOrder.BIG_ENDIAN)
        val last = bb.int.toLong() and 0xFFFFFFFFL
        blockSize = bb.int
        if (last == 0xFFFFFFFFL) throw IOException("Karten über 2 TB werden nicht unterstützt")
        blocks = last + 1
        if (blockSize != 512) throw IOException("Sektorgröße $blockSize wird nicht unterstützt")
    }

    private fun requestSense() {
        runCatching { command(byteArrayOf(0x03, 0, 0, 0, 18, 0), 18, true, ByteArray(18), 0) }
    }

    /** Ein SCSI-Befehl über BOT. Rückgabe: Status (0 = ok). */
    @Synchronized
    private fun command(cdb: ByteArray, len: Int, dirIn: Boolean, buf: ByteArray?, off: Int): Int {
        val c = conn ?: throw IOException("Nicht verbunden")
        val t = tag++
        val cbw = ByteBuffer.allocate(31).order(ByteOrder.LITTLE_ENDIAN)
        cbw.putInt(0x43425355).putInt(t).putInt(len).put((if (dirIn) 0x80 else 0).toByte()).put(0.toByte()).put(cdb.size.toByte())
        cbw.put(cdb.copyOf(16))
        if (c.bulkTransfer(epOut, cbw.array(), 31, TIMEOUT) != 31) throw IOException("USB-Übertragung fehlgeschlagen (Befehl)")
        if (len > 0 && buf != null) {
            var done = 0
            while (done < len) {
                val n = if (dirIn) c.bulkTransfer(epIn, buf, off + done, len - done, TIMEOUT)
                else c.bulkTransfer(epOut, buf, off + done, len - done, TIMEOUT)
                if (n <= 0) { clearHalt(if (dirIn) epIn else epOut); break }
                done += n
            }
        }
        val csw = ByteArray(13)
        var n = c.bulkTransfer(epIn, csw, 13, TIMEOUT)
        if (n != 13) { clearHalt(epIn); n = c.bulkTransfer(epIn, csw, 13, TIMEOUT) }
        if (n != 13) throw IOException("USB-Übertragung fehlgeschlagen (Status)")
        val bb = ByteBuffer.wrap(csw).order(ByteOrder.LITTLE_ENDIAN)
        if (bb.getInt(0) != 0x53425355) throw IOException("Ungültige Antwort vom Kartenleser")
        return csw[12].toInt() and 0xff
    }

    private fun clearHalt(ep: UsbEndpoint) {
        conn?.controlTransfer(0x02, 0x01, 0, ep.address, null, 0, TIMEOUT)
    }

    private fun rw(write: Boolean, lba: Long, buf: ByteArray, off: Int, count: Int) {
        var done = 0
        while (done < count) {
            val n = minOf(CHUNK_BLOCKS, count - done)
            val l = lba + done
            val cdb = byteArrayOf(
                (if (write) 0x2A else 0x28).toByte(), 0,
                (l ushr 24).toByte(), (l ushr 16).toByte(), (l ushr 8).toByte(), l.toByte(),
                0, (n ushr 8).toByte(), n.toByte(), 0
            )
            var st = command(cdb, n * blockSize, !write, buf, off + done * blockSize)
            if (st != 0) { requestSense(); st = command(cdb, n * blockSize, !write, buf, off + done * blockSize) }
            if (st != 0) throw IOException((if (write) "Schreibfehler" else "Lesefehler") + " bei Sektor $l")
            done += n
        }
    }

    override fun read(lba: Long, buf: ByteArray, off: Int, count: Int) = rw(false, lba, buf, off, count)
    override fun write(lba: Long, buf: ByteArray, off: Int, count: Int) = rw(true, lba, buf, off, count)

    /** Schreibcache des Kartenlesers leeren */
    fun sync() {
        runCatching { command(byteArrayOf(0x35, 0, 0, 0, 0, 0, 0, 0, 0, 0), 0, false, null, 0) }
    }

    override fun close() {
        conn?.let { runCatching { it.releaseInterface(intf) }; it.close() }
        conn = null
    }
}
