package com.shawady.vault.core

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Tiny one-purpose HTTP server used for "pull my vault from the phone" sync with the browser extension, on the local network.
 * It only ever serves the vault file as stored on disk — still encrypted by the master password — so an eavesdropper on the Wi-Fi
 * learns nothing usable; the pairing secret (shown as a QR on the phone) only decides WHO may download it.
 *
 * Several computers can be paired (each has its own secret). Protocol (all GET):
 *   /n            -> 32-hex single-use nonce (valid 30 s)
 *   /v?a=<nonce>.<hex(HMAC-SHA256(secret, "v|"+nonce))>  -> the vault file (200) or 403
 * Everything else -> 404. CORS is open (the response is useless without the secret) so extension pages can read it.
 */
class LanSyncServer(
    private val secrets: () -> List<ByteArray>,
    private val vaultProvider: () -> String?,
    private val onEvent: (String) -> Unit = {},
    /** Accepts a vault pushed by a paired device (merges it). True = taken; false = cannot right now (e.g. vault locked). */
    private val vaultSink: ((String) -> Boolean)? = null,
) {
    private val rng = SecureRandom()
    private val nonces = ConcurrentHashMap<String, Long>()
    private val pool = Executors.newFixedThreadPool(4)
    @Volatile private var server: ServerSocket? = null

    /** Starts listening; returns the bound port (pass 0 for any free port). */
    @Synchronized
    fun start(port: Int = 8765): Int {
        stop()
        val s = try { ServerSocket(port, 20, null as InetAddress?) } catch (e: Exception) { ServerSocket(0, 20, null as InetAddress?) }
        server = s
        Thread({
            while (!s.isClosed) {
                val c = try { s.accept() } catch (_: Exception) { break }
                pool.execute { handle(c) }
            }
        }, "k2-lan-sync").apply { isDaemon = true }.start()
        return s.localPort
    }

    @Synchronized
    fun stop() {
        try { server?.close() } catch (_: Exception) {}
        server = null
        nonces.clear()
    }

    private fun handle(c: Socket) {
        c.use {
            try {
                c.soTimeout = 5000
                val ins = c.getInputStream()
                val head = StringBuilder()
                while (head.length < 8192) {
                    val b = ins.read(); if (b < 0) break
                    head.append(b.toChar())
                    if (head.endsWith("\r\n\r\n")) break
                }
                val first = head.lineSequence().firstOrNull() ?: return
                val parts = first.split(' ')
                if (parts.size < 2) return respond(c, 400, "bad request")
                val method = parts[0]; val target = parts[1]
                if (method == "OPTIONS") return respond(c, 204, "")
                if (method == "POST" && target.substringBefore('?') == "/push") {
                    return acceptPush(c, head.toString(), target.substringAfter('?', ""))
                }
                if (method != "GET") return respond(c, 405, "method not allowed")
                val path = target.substringBefore('?'); val query = target.substringAfter('?', "")
                when (path) {
                    "/n" -> respond(c, 200, newNonce(), "text/plain")
                    "/v" -> {
                        val a = query.split('&').firstOrNull { it.startsWith("a=") }?.removePrefix("a=") ?: ""
                        if (!authorized(a, "v")) { Thread.sleep(400); onEvent("denied"); return respond(c, 403, "forbidden") }
                        val v = vaultProvider() ?: return respond(c, 404, "no vault")
                        onEvent("served")
                        // Sign the answer: only a holder of the pairing secret can, so nobody else on the Wi-Fi can feed us a fake vault.
                        val nonce = a.substringBefore('.', "")
                        val mac = secrets().joinToString(",") { responseMac(it, nonce, v.toByteArray(Charsets.UTF_8)) }
                        respond(c, 200, v, "application/json", "X-K2-Mac: $mac\r\n")
                    }
                    else -> respond(c, 404, "not found")
                }
            } catch (_: Exception) { /* client went away */ }
        }
    }

    /** POST /push?a=<nonce>.<hmac "p|nonce"> with the vault file as body; the sink merges it. 409 when it cannot (vault locked). */
    private fun acceptPush(c: Socket, head: String, query: String) {
        val sink = vaultSink ?: return respond(c, 405, "push not supported")
        val a = query.split('&').firstOrNull { it.startsWith("a=") }?.removePrefix("a=") ?: ""
        if (!authorized(a, "p")) { Thread.sleep(400); onEvent("denied"); return respond(c, 403, "forbidden") }
        val len = head.lineSequence().firstOrNull { it.startsWith("Content-Length:", true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
        if (len <= 0 || len > 20 * 1024 * 1024) return respond(c, 400, "bad length")
        val body = ByteArray(len)
        var off = 0
        val ins = c.getInputStream()
        while (off < len) { val n = ins.read(body, off, len - off); if (n < 0) break; off += n }
        val text = String(body, 0, off, Charsets.UTF_8)
        if (!(text.contains("\"wk\"") && text.contains("\"data\""))) return respond(c, 400, "not a vault")
        if (sink(text)) { onEvent("received"); respond(c, 200, "ok") } else respond(c, 409, "locked")
    }

    private fun newNonce(): String {
        val now = System.currentTimeMillis()
        nonces.entries.removeIf { it.value < now }
        if (nonces.size > 50) nonces.clear()
        val n = hex(ByteArray(16).also { rng.nextBytes(it) })
        nonces[n] = now + 30_000
        return n
    }

    private fun authorized(a: String, tag: String): Boolean {
        val nonce = a.substringBefore('.', ""); val mac = a.substringAfter('.', "")
        if (nonce.isEmpty() || mac.isEmpty()) return false
        val exp = nonces.remove(nonce) ?: return false          // single use
        if (exp < System.currentTimeMillis()) return false
        val given = mac.lowercase().toByteArray()
        var ok = false
        for (sec in secrets()) if (MessageDigest.isEqual(given, macHex(sec, "$tag|$nonce").toByteArray())) ok = true   // no early exit
        return ok
    }

    private fun respond(c: Socket, code: Int, body: String, type: String = "text/plain", extra: String = "") {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val status = when (code) { 200 -> "OK"; 204 -> "No Content"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 409 -> "Conflict"; 405 -> "Method Not Allowed"; else -> "Error" }
        val h = "HTTP/1.1 $code $status\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\n$extra" + "Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Private-Network: true\r\n" +
            "Access-Control-Allow-Methods: GET\r\nConnection: close\r\n\r\n"
        c.getOutputStream().apply { write(h.toByteArray(Charsets.US_ASCII)); write(bytes); flush() }
    }

    companion object {
        fun macHex(secret: ByteArray, msg: String): String {
            val m = Mac.getInstance("HmacSHA256"); m.init(SecretKeySpec(secret, "HmacSHA256"))
            return hex(m.doFinal(msg.toByteArray(Charsets.UTF_8)))
        }
        /** Signature over a /v answer: HMAC(secret, "r|<nonce>|<sha256hex(body)>"). The PC app does the same in Rust. */
        fun responseMac(secret: ByteArray, nonce: String, body: ByteArray): String =
            macHex(secret, "r|$nonce|" + hex(MessageDigest.getInstance("SHA-256").digest(body)))

        /** True when one of the comma-separated MACs in [header] is valid for this answer. */
        fun verifyResponse(secret: ByteArray, nonce: String, body: ByteArray, header: String?): Boolean {
            if (header.isNullOrEmpty()) return false
            val want = responseMac(secret, nonce, body).toByteArray()
            var ok = false
            for (g in header.split(',')) if (MessageDigest.isEqual(want, g.trim().lowercase().toByteArray())) ok = true
            return ok
        }
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    }
}
