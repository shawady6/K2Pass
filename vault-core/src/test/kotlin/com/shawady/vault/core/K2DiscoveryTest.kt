package com.shawady.vault.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class K2DiscoveryTest {
    private val s = ByteArray(32) { it.toByte() }

    @Test fun rustVectorAndRoundtrip() {
        val m = K2Discovery.encode(s, "phone", 8765)
        assertEquals("phone" to 8765, K2Discovery.decode(m, listOf(ByteArray(32) { 9 }, s)))
        assertNull(K2Discovery.decode(m, listOf(ByteArray(32) { 9 })))
        assertNull(K2Discovery.decode(m.replace("8765", "9999"), listOf(s)))
        assertNull(K2Discovery.decode("garbage", listOf(s)))
    }
}
