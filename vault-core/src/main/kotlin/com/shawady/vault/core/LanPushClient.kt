package com.shawady.vault.core

import java.net.HttpURLConnection
import java.net.URL

/**
 * Pushes the (already encrypted) vault file to the Windows app's receiver (windows/k2-lan):
 *   GET /n -> nonce ; POST /push?a=<nonce>.<hex HMAC-SHA256(secret,"p|"+nonce)> with the vault file as body.
 */
object LanPushClient {
    enum class Result { OK, DENIED, UNREACHABLE, REJECTED }

    fun push(host: String, port: Int, secret: ByteArray, vaultJson: String, timeoutMs: Int = 5000): Result {
        return try {
            val nonce = open("http://$host:$port/n", "GET", timeoutMs).let { c ->
                if (c.responseCode != 200) return Result.UNREACHABLE
                c.inputStream.readBytes().toString(Charsets.UTF_8).trim()
            }
            val mac = LanSyncServer.macHex(secret, "p|$nonce")
            val c = open("http://$host:$port/push?a=$nonce.$mac", "POST", timeoutMs)
            c.doOutput = true
            c.outputStream.use { it.write(vaultJson.toByteArray(Charsets.UTF_8)) }
            when (c.responseCode) {
                200 -> Result.OK
                403 -> Result.DENIED
                else -> Result.REJECTED
            }
        } catch (e: Exception) {
            Result.UNREACHABLE
        }
    }

    /**
     * The PC's current (merged) vault file: GET /n, then GET /v?a=<nonce>.<hex HMAC-SHA256(secret,"v|"+nonce)>.
     * The answer must carry a valid X-K2-Mac, otherwise it is refused (null): anything on the Wi-Fi could answer otherwise.
     */
    fun pull(host: String, port: Int, secret: ByteArray, timeoutMs: Int = 5000): String? = try {
        val nonce = open("http://$host:$port/n", "GET", timeoutMs).let { c ->
            if (c.responseCode != 200) return null
            c.inputStream.readBytes().toString(Charsets.UTF_8).trim()
        }
        val c = open("http://$host:$port/v?a=$nonce." + LanSyncServer.macHex(secret, "v|$nonce"), "GET", timeoutMs)
        if (c.responseCode != 200) null
        else {
            val body = c.inputStream.readBytes()
            if (LanSyncServer.verifyResponse(secret, nonce, body, c.getHeaderField("X-K2-Mac"))) body.toString(Charsets.UTF_8) else null
        }
    } catch (e: Exception) {
        null
    }

    /** True when a K2Pass receiver (the PC app) answers GET /n at [host]:[port]. */
    fun probe(host: String, port: Int, timeoutMs: Int = 600): Boolean = try {
        val c = open("http://$host:$port/n", "GET", timeoutMs)
        c.responseCode == 200 && c.inputStream.readBytes().toString(Charsets.UTF_8).trim().length == 32
    } catch (e: Exception) {
        false
    }

    /**
     * Looks for the PC app on the same /24 networks ("192.168.1") by probing every host on [port]. Returns the hosts
     * that answered. Only a probe: nothing secret is sent.
     */
    fun scan(prefixes: List<String>, port: Int, timeoutMs: Int = 400): List<String> {
        val pool = java.util.concurrent.Executors.newFixedThreadPool(64)
        try {
            val jobs = prefixes.flatMap { p -> (1..254).map { "$p.$it" } }.map { ip ->
                pool.submit<String?> { if (probe(ip, port, timeoutMs)) ip else null }
            }
            return jobs.mapNotNull { runCatching { it.get() }.getOrNull() }
        } finally { pool.shutdownNow() }
    }

    private fun open(url: String, method: String, timeoutMs: Int) =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = timeoutMs; readTimeout = timeoutMs
        }
}
