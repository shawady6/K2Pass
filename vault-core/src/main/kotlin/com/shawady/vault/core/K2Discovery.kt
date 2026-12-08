package com.shawady.vault.core

import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface

/**
 * Discovery by announcement (same wire format as windows/k2-lan/src/disc.rs): `k2pass1|<role>|<port>|<tag>`,
 * tag = first 16 hex of HMAC(secret, "disc|<role>|<port>"). Sent by multicast 224.0.0.167:53318 and by subnet broadcast.
 */
class K2Discovery(
    private val role: String,
    private val port: Int,
    private val secrets: () -> List<ByteArray>,
    private val ips: () -> List<String>,
    private val onPeer: (ip: String, port: Int, role: String) -> Unit,
) {
    @Volatile private var running = false
    @Volatile var heard = 0; private set
    @Volatile var lastFrom: String? = null; private set
    @Volatile var lastAt = 0L; private set
    private var sock: MulticastSocket? = null

    fun start() {
        if (running) return
        running = true
        Thread {
            try {
                val s = MulticastSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(DISC_PORT)); soTimeout = 700; broadcast = true }
                sock = s
                val group = InetAddress.getByName(GROUP)
                try { NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && it.supportsMulticast() && !it.isLoopback }.forEach { s.joinGroup(InetSocketAddress(group, DISC_PORT), it) } } catch (_: Exception) {}
                Thread { announceLoop(group) }.apply { isDaemon = true }.start()
                val buf = ByteArray(256)
                while (running) {
                    try {
                        val p = DatagramPacket(buf, buf.size); s.receive(p)
                        val d = decode(String(p.data, 0, p.length), secrets()) ?: continue
                        if (d.first == role) continue
                        heard++; lastFrom = p.address.hostAddress; lastAt = System.currentTimeMillis()
                        onPeer(p.address.hostAddress!!, d.second, d.first)
                    } catch (_: java.net.SocketTimeoutException) {}
                }
            } catch (_: Exception) {} finally { running = false; try { sock?.close() } catch (_: Exception) {} }
        }.apply { isDaemon = true }.start()
    }

    private fun announceLoop(group: InetAddress) {
        while (running) {
            try {
                val s = sock ?: break
                for (sec in secrets()) {
                    val msg = encode(sec, role, port).toByteArray()
                    val targets = mutableListOf(group)
                    for (ip in ips()) targets += InetAddress.getByName(ip.substringBeforeLast('.') + ".255")
                    targets += InetAddress.getByName("255.255.255.255")
                    for (t in targets) try { s.send(DatagramPacket(msg, msg.size, t, DISC_PORT)) } catch (_: Exception) {}
                }
            } catch (_: Exception) {}
            var i = 0; while (running && i < 8) { Thread.sleep(500); i++ }
        }
    }

    fun stop() { running = false; try { sock?.close() } catch (_: Exception) {} }

    companion object {
        const val DISC_PORT = 53318
        const val GROUP = "224.0.0.167"
        fun encode(secret: ByteArray, role: String, port: Int) =
            "k2pass1|$role|$port|" + LanSyncServer.macHex(secret, "disc|$role|$port").take(16)

        fun decode(text: String, secrets: List<ByteArray>): Pair<String, Int>? {
            val p = text.trim().split('|')
            if (p.size != 4 || p[0] != "k2pass1" || p[1].length > 8) return null
            val port = p[2].toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            val ok = secrets.any { java.security.MessageDigest.isEqual(LanSyncServer.macHex(it, "disc|${p[1]}|$port").take(16).toByteArray(), p[3].toByteArray()) }
            return if (ok) p[1] to port else null
        }
    }
}
