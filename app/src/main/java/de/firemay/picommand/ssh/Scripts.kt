package de.firemay.picommand.ssh

import de.firemay.picommand.i18n.tr

import android.content.Context
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/** Lädt die Pi-Skripte aus app/src/main/assets. */
object Scripts {
    private val cache = mutableMapOf<String, String>()
    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun get(name: String): String = synchronized(cache) {
        cache.getOrPut(name) {
            appContext.assets.open(name).bufferedReader().use { it.readText() }
        }
    }
}

object WakeOnLan {
    fun parseMac(mac: String): ByteArray? {
        val parts = mac.trim().split(':', '-', '.').filter { it.isNotEmpty() }
        val hex = if (parts.size == 1) parts[0].chunked(2) else parts
        if (hex.size != 6) return null
        return try {
            ByteArray(6) { hex[it].toInt(16).toByte() }
        } catch (e: NumberFormatException) {
            null
        }
    }

    /** Sendet das Magic Packet als Broadcast (Port 9 und 7). Blockierend – im IO-Thread aufrufen. */
    fun send(mac: String, broadcast: String = "255.255.255.255") {
        val macBytes = parseMac(mac) ?: throw IllegalArgumentException(tr("Ungültige MAC-Adresse"))
        val packet = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) packet[i] = 0xFF.toByte()
        for (i in 0 until 16) System.arraycopy(macBytes, 0, packet, 6 + i * 6, 6)
        val addr = InetAddress.getByName(broadcast)
        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.send(DatagramPacket(packet, packet.size, addr, 9))
            socket.send(DatagramPacket(packet, packet.size, addr, 7))
        }
    }
}
