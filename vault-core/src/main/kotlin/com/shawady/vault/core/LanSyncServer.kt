package com.shawady.vault.core

import org.json.JSONObject
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Small one-purpose server that hands this device's vault to a paired device on the local network.
 *
 * What it serves is the vault file exactly as stored on disk: still encrypted with the master
 * password. So a passive eavesdropper learns nothing usable. Two things guard the rest:
 *  - the request must prove knowledge of a pairing secret (single-use 30 s nonce + HMAC), and
 *  - the RESPONSE carries `X-K2-Mac`, an HMAC over nonce + revision + sha256(body). Without it,
 *    anyone on the same Wi-Fi could answer with a different or older vault and the other device
 *    would merge it (injection / rollback). The attacker does not have the secret, so it cannot.
 *
 * Protocol (HTTP/1.1, body gzipped, `X-K2-Rev` carries the vault revision):
 *   GET  /info                      -> {"app":"k2pass","rev":N}  (no secrets, used to show a device)
 *   GET  /n                         -> single-use nonce (valid 30 s)
 *   GET  /v?a=<nonce>.<hmac>        -> vault, with X-K2-Rev + X-K2-Mac
 *   GET  /v?a=...&since=<millis>    -> only entries changed after that time (incremental)
 */
class LanSyncServer(
    private val secrets: () -> List<ByteArray>,
    private val vaultProvider: () -> String?,
    private val onEvent: (String) -> Unit = {},
    /** Optional: accept an upload from a paired device. Return true when it was taken (merged), false if not. */
    private val vaultSink: ((String) -> Boolean)? = null,
) {
    private val rng = SecureRandom()
    private val nonces = ConcurrentHashMap<String, Long>()
    private val pool = Executors.newFixedThreadPool(4)
    @Volatile private var server: ServerSocket? = null

    /** Starts listening; returns the bound port (0 = pick any free port). */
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
                val path = target.substringBefore('?')
                val query = target.substringAfter('?', "")
                when (path) {
                    "/info" -> {
                        val rev = vaultProvider()?.let { revOf(it) } ?: 0L
                        respond(c, 200, JSONObject().put("app", "k2pass").put("rev", rev).toString(), "application/json")
                    }
                    "/n" -> respond(c, 200, newNonce(), "text/plain")
                    "/v" -> {
                        val a = param(query, "a") ?: ""
                        val nonce = a.substringBefore('.', "")
                        if (!authorized(a)) { Thread.sleep(400); onEvent("denied"); return respond(c, 403, "forbidden") }
                        val vault = vaultProvider() ?: return respond(c, 404, "no vault")
                        val since = param(query, "since")?.toLongOrNull() ?: 0L
                        val payload = if (since > 0L) {
                            VaultData.fromBytes(vault.toByteArray(Charsets.UTF_8)).let {
                                VaultSync.changedSince(it, since).toBytes().toString(Charsets.UTF_8)
                            }
                        } else {
                            vault
                        }
                        val body = payload.toByteArray(Charsets.UTF_8)
                        val rev = revOf(vault)
                        val bodyHash = VaultSync.sha256(body)
                        // One MAC per paired secret; the client accepts the one that verifies.
                        val mac = secrets().joinToString(",") { VaultSync.responseMac(it, nonce, rev, bodyHash) }
                        onEvent("served")
                        respondBytes(c, 200, body, "application/json", gzip = true, rev = rev, mac = mac)
                    }
                    else -> respond(c, 404, "not found")
                }
            } catch (_: Exception) { /* client went away */ }
        }
    }

    /** POST /push?a=<nonce>.<hmac> — an upload from a paired device, revision-checked. */
    private fun acceptPush(c: Socket, head: String, query: String) {
        val sink = vaultSink ?: return respond(c, 405, "push not supported")
        val a = param(query, "a") ?: ""
        val nonce = a.substringBefore('.', "")
        if (!authorizedPush(a, nonce)) { Thread.sleep(400); onEvent("denied"); return respond(c, 403, "forbidden") }
        val len = head.lineSequence().firstOrNull { it.startsWith("Content-Length:", true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
        if (len <= 0 || len > 64 * 1024 * 1024) return respond(c, 400, "bad length")
        val body = ByteArray(len)
        var off = 0
        val ins = c.getInputStream()
        while (off < len) {
            val n = ins.read(body, off, len - off)
            if (n < 0) break
            off += n
        }
        val incoming = String(body, 0, off, Charsets.UTF_8)
        // Never accept a copy that is behind what this device already has.
        if (!VaultSync.acceptableRev(revOf(vaultProvider() ?: "{}"), revOf(incoming))) {
            onEvent("stale")
            return respond(c, 409, "stale revision")
        }
        if (sink(incoming)) {
            onEvent("received")
            respond(c, 200, "ok")
        } else {
            respond(c, 409, "cannot merge right now")
        }
    }

    private fun authorizedPush(a: String, nonce: String): Boolean {
        val mac = a.substringAfter('.', "")
        if (nonce.isEmpty() || mac.isEmpty()) return false
        val exp = nonces.remove(nonce) ?: return false
        if (exp < System.currentTimeMillis()) return false
        val given = mac.lowercase().toByteArray()
        var ok = false
        for (sec in secrets()) if (MessageDigest.isEqual(given, VaultSync.mac(sec, "p|$nonce").toByteArray())) ok = true
        return ok
    }

    private fun newNonce(): String {
        val now = System.currentTimeMillis()
        nonces.entries.removeIf { it.value < now }
        if (nonces.size > 50) nonces.clear()
        val n = VaultSync.sha256(ByteArray(16).also { rng.nextBytes(it) }).substring(0, 32)
        nonces[n] = now + 30_000
        return n
    }

    private fun authorized(a: String): Boolean {
        val nonce = a.substringBefore('.', ""); val mac = a.substringAfter('.', "")
        if (nonce.isEmpty() || mac.isEmpty()) return false
        val exp = nonces.remove(nonce) ?: return false          // single use
        if (exp < System.currentTimeMillis()) return false
        val given = mac.lowercase().toByteArray()
        var ok = false
        for (sec in secrets()) if (MessageDigest.isEqual(given, VaultSync.mac(sec, "v|$nonce").toByteArray())) ok = true
        return ok
    }

    private fun revOf(json: String): Long = try {
        JSONObject(json).optLong("rev", 0L)
    } catch (e: Exception) {
        0L
    }

    private fun param(q: String, key: String): String? =
        q.split('&').firstOrNull { it.startsWith("$key=") }?.substringAfter('=')?.takeIf { it.isNotEmpty() }

    private fun respond(
        c: Socket,
        code: Int,
        body: String,
        type: String = "text/plain",
        gzip: Boolean = false,
        rev: Long = 0L,
        mac: String? = null,
    ) = respondBytes(c, code, body.toByteArray(Charsets.UTF_8), type, gzip, rev, mac)

    private fun respondBytes(
        c: Socket,
        code: Int,
        raw: ByteArray,
        type: String,
        gzip: Boolean,
        rev: Long,
        mac: String?,
    ) {
        val bytes = if (gzip) VaultSync.encode(raw) else raw
        val status = when (code) { 200 -> "OK"; 204 -> "No Content"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 405 -> "Method Not Allowed"; else -> "Error" }
        val h = buildString {
            append("HTTP/1.1 $code $status\r\n")
            append("Content-Type: $type; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            if (gzip) append("X-K2-Enc: gzip\r\n")
            if (rev > 0L) append("X-K2-Rev: $rev\r\n")
            if (mac != null) append("X-K2-Mac: $mac\r\n")
            append("Cache-Control: no-store\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Private-Network: true\r\n")
            append("Access-Control-Allow-Methods: GET\r\n")
            append("Access-Control-Allow-Headers: *\r\n")
            append("Access-Control-Expose-Headers: X-K2-Rev, X-K2-Mac, X-K2-Enc\r\n")
            append("Connection: close\r\n\r\n")
        }
        c.getOutputStream().apply { write(h.toByteArray(Charsets.US_ASCII)); write(bytes); flush() }
    }

    companion object {
        fun macHex(secret: ByteArray, msg: String): String = VaultSync.mac(secret, msg)
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    }
}
