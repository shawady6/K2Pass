package com.shawady.vault.core

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * Client side of LAN sync.
 *
 * Push keeps the exact wire format the Windows app already speaks (plain JSON body, `p|<nonce>` HMAC),
 * so an existing pairing with the PC keeps working; it only adds the `X-K2-Rev` header, which an older
 * receiver ignores.
 *
 * Pull is the direction where a hostile network could feed us a vault, so the response is verified:
 * `X-K2-Mac` must match `r|nonce|rev|sha256(body)`. A peer that does not sign at all is "legacy":
 * it is only accepted when the caller explicitly allows it for that device.
 */
object LanPushClient {
    enum class Result { OK, DENIED, UNREACHABLE, REJECTED }

    class Pulled(val json: String, val rev: Long, val signed: Boolean)

    fun push(host: String, port: Int, secret: ByteArray, vaultJson: String, timeoutMs: Int = 5000): Result {
        return try {
            val nonce = nonce(host, port, timeoutMs) ?: return Result.UNREACHABLE
            val c = open("http://$host:$port/push?a=$nonce." + VaultSync.mac(secret, "p|$nonce"), "POST", timeoutMs)
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("X-K2-Rev", revOf(vaultJson).toString())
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
     * The peer's current vault. [since] > 0 asks for just the entries changed after that time.
     * Returns null on any failure; a response that is not signed is only accepted when [allowLegacy].
     */
    fun pull(
        host: String,
        port: Int,
        secret: ByteArray,
        since: Long = 0L,
        timeoutMs: Int = 5000,
        allowLegacy: Boolean = false,
    ): Pulled? {
        return try {
            val nonce = nonce(host, port, timeoutMs) ?: return null
            val url = "http://$host:$port/v?a=$nonce." + VaultSync.mac(secret, "v|$nonce") +
                if (since > 0L) "&since=$since" else ""
            val c = open(url, "GET", timeoutMs)
            if (c.responseCode != 200) return null
            val raw = c.inputStream.readBytes()
            val body = if (c.getHeaderField("X-K2-Enc") == "gzip") {
                GZIPInputStream(raw.inputStream()).use { it.readBytes() }
            } else {
                raw
            }
            val rev = c.getHeaderField("X-K2-Rev")?.toLongOrNull() ?: revOf(String(body, Charsets.UTF_8))
            val macHeader = c.getHeaderField("X-K2-Mac")
            val signed = if (macHeader.isNullOrBlank()) {
                if (!allowLegacy) return null     // unauthenticated body: refuse by default
                false
            } else {
                val expect = VaultSync.responseMac(secret, nonce, rev, VaultSync.sha256(body))
                if (!macHeader.split(',').any { it.trim() == expect }) return null
                true
            }
            Pulled(String(body, Charsets.UTF_8), rev, signed)
        } catch (e: Exception) {
            null
        }
    }

    /** Unauthenticated metadata, used only to show a discovered device. */
    fun info(host: String, port: Int, timeoutMs: Int = 1500): JSONObject? = try {
        val c = open("http://$host:$port/info", "GET", timeoutMs)
        if (c.responseCode == 200) JSONObject(c.inputStream.readBytes().toString(Charsets.UTF_8)) else null
    } catch (e: Exception) {
        null
    }

    private fun nonce(host: String, port: Int, timeoutMs: Int): String? {
        val c = open("http://$host:$port/n", "GET", timeoutMs)
        if (c.responseCode != 200) return null
        return c.inputStream.readBytes().toString(Charsets.UTF_8).trim()
    }

    fun revOf(json: String): Long = try {
        JSONObject(json).optLong("rev", 0L)
    } catch (e: Exception) {
        0L
    }

    private fun open(url: String, method: String, timeoutMs: Int) =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = timeoutMs; readTimeout = timeoutMs
        }
}
