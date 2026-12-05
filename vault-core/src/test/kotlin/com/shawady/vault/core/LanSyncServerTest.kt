package com.shawady.vault.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.URL

class LanSyncServerTest {
    private val secret = ByteArray(32) { it.toByte() }
    private var served = 0
    private val secret2 = ByteArray(32) { (it + 100).toByte() }
    private var locked = false
    private val pushed = mutableListOf<String>()
    private val srv = LanSyncServer({ listOf(secret, secret2) }, { """{"v":1}""" }, { if (it == "served") served++ }) { if (locked) false else { pushed.add(it); true } }
    private val port = srv.start(0)

    @After fun stop() = srv.stop()

    private fun get(path: String): Pair<Int, String> {
        val c = URL("http://127.0.0.1:$port$path").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 3000; c.readTimeout = 3000
        val code = c.responseCode
        val body = (if (code < 400) c.inputStream else c.errorStream)?.readBytes()?.toString(Charsets.UTF_8) ?: ""
        return code to body
    }

    private fun post(a: String, body: String): Int {
        val c = URL("http://127.0.0.1:$port/push?a=$a").openConnection() as java.net.HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 3000; c.readTimeout = 3000
        c.outputStream.use { it.write(body.toByteArray()) }
        return c.responseCode
    }

    private fun nonce() = get("/n").second

    @Test fun hmacVectorMatchesJsClient() {
        // Same vector is asserted in extension/test/extension.test.mjs
        assertEquals(VECTOR, LanSyncServer.macHex(secret, "v|abc123"))
    }

    @Test fun servesVaultWithValidMacAndNonceIsSingleUse() {
        val n = nonce()
        val a = "$n." + LanSyncServer.macHex(secret, "v|$n")
        assertEquals(200 to """{"v":1}""", get("/v?a=$a"))
        assertEquals(403, get("/v?a=$a").first) // replay
        assertEquals(1, served)
    }

    @Test fun answerIsSignedAndVerifiable() {
        val n = nonce()
        val c = URL("http://127.0.0.1:$port/v?a=$n." + LanSyncServer.macHex(secret, "v|$n")).openConnection() as java.net.HttpURLConnection
        val body = c.inputStream.readBytes()
        val mac = c.getHeaderField("X-K2-Mac")
        assertEquals(true, LanSyncServer.verifyResponse(secret, n, body, mac))
        assertEquals(true, LanSyncServer.verifyResponse(secret2, n, body, mac))
        assertEquals(false, LanSyncServer.verifyResponse(ByteArray(32), n, body, mac))
        assertEquals(false, LanSyncServer.verifyResponse(secret, n, "other".toByteArray(), mac))
        assertEquals(false, LanSyncServer.verifyResponse(secret, n, body, null))
    }

    @Test fun acceptsASignedPushAndRefusesTheRest() {
        val vault = """{"v":1,"wk":"x","data":"y"}"""
        val n = nonce()
        val a = "$n." + LanSyncServer.macHex(secret, "p|$n")
        assertEquals(200, post(a, vault))
        assertEquals(listOf(vault), pushed)
        assertEquals(403, post(a, vault))                                      // nonce is single use
        val n2 = nonce()
        assertEquals(403, post("$n2." + LanSyncServer.macHex(secret, "v|$n2"), vault))   // a pull signature is not a push signature
        val n3 = nonce()
        assertEquals(400, post("$n3." + LanSyncServer.macHex(secret, "p|$n3"), "garbage"))
        locked = true
        val n4 = nonce()
        assertEquals(409, post("$n4." + LanSyncServer.macHex(secret, "p|$n4"), vault))
        assertEquals(1, pushed.size)
    }

    @Test fun anyPairedSecretWorks() {
        val n = nonce()
        assertEquals(200, get("/v?a=$n." + LanSyncServer.macHex(secret2, "v|$n")).first)
    }

    @Test fun rejectsWrongSecretMissingAuthAndUnknownPaths() {
        val n = nonce()
        val bad = "$n." + LanSyncServer.macHex(ByteArray(32), "v|$n")
        assertEquals(403, get("/v?a=$bad").first)
        assertEquals(403, get("/v").first)
        assertEquals(403, get("/v?a=garbage").first)
        assertEquals(404, get("/other").first)
        assertEquals(0, served)
    }

    companion object {
        // HMAC-SHA256(key = bytes 0..31, "v|abc123") — computed independently with Python's hmac module.
        const val VECTOR = "c014485e217b5e52e47739d96c38968362350723cffe5695d34aa737f274d2af"
    }
}
