package com.shawady.vault.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

/** The receiving side of a push: MAC required, and a copy older than ours is refused. */
class LanPushAcceptTest {
    private val secret = ByteArray(32) { it.toByte() }
    @Volatile private var local = """{"entries":[],"rev":10}"""
    @Volatile private var accepted: String? = null
    private val srv = LanSyncServer(
        { listOf(secret) },
        { local },
        {},
        { json -> accepted = json; true },
    )
    private val port = srv.start(0)

    @After fun stop() = srv.stop()

    private fun nonce(): String {
        val c = URL("http://127.0.0.1:$port/n").openConnection() as HttpURLConnection
        return c.inputStream.readBytes().toString(Charsets.UTF_8).trim()
    }

    private fun push(body: String, macNonce: String? = null, secretBytes: ByteArray = secret): Int {
        val n = macNonce ?: nonce()
        val c = URL("http://127.0.0.1:$port/push?a=$n." + VaultSync.mac(secretBytes, "p|$n")).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.outputStream.use { it.write(body.toByteArray()) }
        return c.responseCode
    }

    @Test fun acceptsANewerSignedCopy() {
        assertEquals(200, push("""{"entries":[],"rev":11}"""))
        assertEquals("""{"entries":[],"rev":11}""", accepted)
    }

    @Test fun refusesAStaleCopy() {
        assertEquals(409, push("""{"entries":[],"rev":9}"""))
        assertEquals(null, accepted)
    }

    @Test fun refusesAWrongSecret() {
        assertEquals(403, push("""{"entries":[],"rev":12}""", secretBytes = ByteArray(32) { 9 }))
        assertEquals(null, accepted)
    }

    @Test fun nonceIsSingleUseForPushToo() {
        val n = nonce()
        assertEquals(200, push("""{"entries":[],"rev":12}""", macNonce = n))
        assertEquals(403, push("""{"entries":[],"rev":13}""", macNonce = n))
    }
}
