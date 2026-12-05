package com.shawady.vault.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Last used" is usage metadata added in 1.11.0: it must never disturb content, merge, or old files. */
class LastUsedTest {
    private fun e(id: String, pw: String, t: Long, used: Long = 0L) =
        Entry(id = id, title = "t-$id", username = "u", password = pw, updatedAt = t, lastUsedAt = used)

    private fun v(vararg x: Entry) = VaultData(x.toList())

    @Test fun oldVaultWithoutTheFieldLoads() {
        // Exactly what 1.10.x wrote: no "used" key anywhere.
        val legacy = JSONObject(
            """{"entries":[{"id":"1","title":"Gmail","user":"me","pass":"p","url":"","notes":"","ts":1700000000000,"del":false,"cat":"other","type":"login","fav":false}]}""",
        )
        val back = VaultData.fromBytes(legacy.toString().toByteArray())
        assertEquals(0L, back.entries.single().lastUsedAt)
        assertEquals("Gmail", back.entries.single().title)
        // Re-writing it must not add noise when the item was never used.
        assertTrue(!back.entries.single().toJson().has("used"))
    }

    @Test fun roundTripKeepsLastUsed() {
        val one = e("1", "p", 10, used = 777)
        val back = VaultData.fromBytes(v(one).toBytes()).entries.single()
        assertEquals(777L, back.lastUsedAt)
    }

    @Test fun usageDoesNotCountAsAContentChange() {
        // Same content, different "last used": must not be treated as a conflicting edit.
        val a = e("1", "p", 10, used = 5)
        val b = e("1", "p", 10, used = 900)
        assertTrue(a.sameContent(b))
        val m = VaultMerge.merge(v(a), v(b)).entries.single()
        assertEquals(900L, m.lastUsedAt)
        assertTrue(m.history.isEmpty())
    }

    @Test fun mergeTakesTheNewestTouchOnBothSides() {
        val a = v(e("1", "p", 10, used = 500), e("2", "q", 10, used = 100))
        val b = v(e("1", "p", 10, used = 100), e("2", "q", 10, used = 900))
        val m = VaultMerge.merge(a, b)
        assertEquals(500L, m.entries.first { it.id == "1" }.lastUsedAt)
        assertEquals(900L, m.entries.first { it.id == "2" }.lastUsedAt)
        // Still commutative and idempotent with the new field in play.
        assertEquals(m, VaultMerge.merge(b, a))
        assertEquals(m, VaultMerge.merge(m, m))
    }

    @Test fun touchOnOneSideDoesNotResurrectADeletion() {
        val live = e("1", "p", 10, used = 900)
        val dead = e("1", "p", 20).copy(deleted = true)
        val m = VaultMerge.merge(v(live), v(dead)).entries.single()
        assertTrue(m.deleted)
        assertEquals(900L, m.lastUsedAt)
    }
}
