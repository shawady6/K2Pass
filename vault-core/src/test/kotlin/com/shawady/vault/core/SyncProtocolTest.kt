package com.shawady.vault.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncProtocolTest {
    private val secret = ByteArray(32) { it.toByte() }

    @Test fun gzipRoundTrip() {
        val json = """{"entries":[],"rev":3}""".toByteArray()
        assertEquals(json.toList(), VaultSync.decode(VaultSync.encode(json)).toList())
        assertTrue(VaultSync.encode(json).size < json.size + 32)
    }

    @Test fun responseMacBindsNonceRevisionAndBody() {
        val h = VaultSync.sha256("body".toByteArray())
        val good = VaultSync.responseMac(secret, "n1", 7, h)
        // same everything -> same mac
        assertEquals(good, VaultSync.responseMac(secret, "n1", 7, h))
        // replay of an older revision does not verify
        assertFalse(good == VaultSync.responseMac(secret, "n1", 6, h))
        // another nonce does not verify
        assertFalse(good == VaultSync.responseMac(secret, "n2", 7, h))
        // a different body does not verify
        assertFalse(good == VaultSync.responseMac(secret, "n1", 7, VaultSync.sha256("evil".toByteArray())))
        // and the wrong secret does not verify
        assertFalse(good == VaultSync.responseMac(ByteArray(32), "n1", 7, h))
    }

    @Test fun rollbackIsRejected() {
        assertTrue(VaultSync.acceptableRev(5, 5))
        assertTrue(VaultSync.acceptableRev(5, 6))
        assertFalse(VaultSync.acceptableRev(5, 4))
    }

    @Test fun revisionSurvivesTheFileAndOldFilesStartAtZero() {
        val v = VaultData(emptyList(), 42)
        assertEquals(42L, VaultData.fromBytes(v.toBytes()).rev)
        assertEquals(43L, v.bumped().rev)
        // 1.10/1.11 vaults had no rev
        val legacy = JSONObject("""{"entries":[]}""").toString().toByteArray()
        assertEquals(0L, VaultData.fromBytes(legacy).rev)
    }

    @Test fun incrementalPullReturnsOnlyNewerEntries() {
        val old = Entry(id = "1", title = "a", username = "u", password = "p", updatedAt = 1000)
        val new = Entry(id = "2", title = "b", username = "u", password = "p", updatedAt = 3000)
        val v = VaultData(listOf(old, new), 9)
        val delta = VaultSync.changedSince(v, 2000)
        assertEquals(listOf("2"), delta.entries.map { it.id })
        assertEquals(9L, delta.rev)
    }
}
