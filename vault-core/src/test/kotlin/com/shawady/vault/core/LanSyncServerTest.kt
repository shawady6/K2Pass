package com.shawady.vault.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.URL

class LanSyncServerTest {
    private val secret = ByteArray(32) { it.toByte() }
    private var served = 0
    private val secret2 = ByteArray(32) { (it + 100).toByte() }
    private val srv = LanSyncServer({ listOf(secret, secret2) }, { """{"v":1}""" }, { if (it == "served") served++ })
    private val port = srv.start(0)

    @After fun stop() = srv.stop()

    private class R(val code: Int, val body: String, val rev: Long, val mac: String?)

    private fun get(path: String): R {
        val c = URL("http://127.0.0.1:$port$path").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 3000; c.readTimeout = 3000
        val code = c.responseCode
        val raw = (if (code < 400) c.inputStream else c.errorStream)?.readBytes() ?: ByteArray(0)
        val bytes = if (c.getHeaderField("X-K2-Enc") == "gzip") VaultSync.decode(raw) else raw
        return R(code, String(bytes, Charsets.UTF_8), c.getHeaderField("X-K2-Rev")?.toLongOrNull() ?: 0L, c.getHeaderField("X-K2-Mac"))
    }

    private fun nonce() = get("/n").body

    @Test fun hmacVectorMatchesJsClient() {
        // Same vector is asserted in extension/test/extension.test.mjs
        assertEquals(VECTOR, LanSyncServer.macHex(secret, "v|abc123"))
    }

    @Test fun servesVaultWithValidMacAndNonceIsSingleUse() {
        val n = nonce()
        val a = "$n." + LanSyncServer.macHex(secret, "v|$n")
        val r = get("/v?a=$a")
        assertEquals(200, r.code)
        assertEquals("""{"v":1}""", r.body)
        // the response is signed over nonce + revision + body hash, so a swapped/older body cannot pass
        assertEquals(
            VaultSync.responseMac(secret, n, r.rev, VaultSync.sha256(r.body.toByteArray())),
            r.mac?.split(',')?.first(),
        )
        assertEquals(403, get("/v?a=$a").code) // replay
        assertEquals(1, served)
    }

    @Test fun anyPairedSecretWorks() {
        val n = nonce()
        assertEquals(200, get("/v?a=$n." + LanSyncServer.macHex(secret2, "v|$n")).code)
    }

    @Test fun rejectsWrongSecretMissingAuthAndUnknownPaths() {
        val n = nonce()
        val bad = "$n." + LanSyncServer.macHex(ByteArray(32), "v|$n")
        assertEquals(403, get("/v?a=$bad").code)
        assertEquals(403, get("/v").code)
        assertEquals(403, get("/v?a=garbage").code)
        assertEquals(404, get("/other").code)
        assertEquals(0, served)
    }

    companion object {
        // HMAC-SHA256(key = bytes 0..31, "v|abc123") — computed independently with Python's hmac module.
        const val VECTOR = "c014485e217b5e52e47739d96c38968362350723cffe5695d34aa737f274d2af"
    }
}
