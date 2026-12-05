package com.shawady.vault.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Three-way merge: the fix for edits lost by a skewed clock. */
class Merge3Test {
    private fun e(id: String, pw: String, t: Long, notes: String = "", deleted: Boolean = false) =
        Entry(id = id, title = "t-$id", username = "u", password = pw, notes = notes, updatedAt = t, deleted = deleted)

    private fun v(rev: Long = 1, vararg x: Entry) = VaultData(x.toList(), rev)

    @Test fun onlyOneSideChangedWinsEvenWithABehindClock() {
        // base = the state both agreed on; the phone (behind clock) edited the password,
        // the laptop (ahead clock) did not touch this entry at all.
        val base = v(1, e("1", "old", 1000, "n"))
        val phone = v(2, e("1", "new-from-phone", 500, "n"))     // clock 500 < base 1000
        val laptop = v(2, e("1", "old", 1000, "n"), e("2", "other", 1200))
        val m = VaultMerge.merge3(base, phone, laptop)
        assertEquals("new-from-phone", m.entries.first { it.id == "1" }.password)
        assertEquals("other", m.entries.first { it.id == "2" }.password)
    }

    @Test fun bothSidesChangedTheSameEntryUsesTheNewestAndKeepsTheLoser() {
        val base = v(1, e("1", "old", 1000))
        val a = v(2, e("1", "from-a", 2000))
        val b = v(2, e("1", "from-b", 1500))
        val m = VaultMerge.merge3(base, a, b)
        val one = m.entries.single { it.id == "1" }
        assertEquals("from-a", one.password)
        assertTrue(one.history.any { it.password == "from-b" })
    }

    @Test fun deletionsPropagateWhenTheOtherSideDidNotTouchTheEntry() {
        val base = v(1, e("1", "pw", 1000))
        val deleted = v(2, e("1", "pw", 1100, deleted = true))
        val untouched = v(2, e("1", "pw", 1000))
        assertEquals(true, VaultMerge.merge3(base, deleted, untouched).entries.single().deleted)
        // and a deletion made on the other side too
        assertEquals(true, VaultMerge.merge3(base, untouched, deleted).entries.single().deleted)
    }

    @Test fun withoutABaseItFallsBackToTwoWay() {
        val a = v(2, e("1", "a", 2000))
        val b = v(2, e("1", "b", 1500))
        assertEquals(VaultMerge.merge(a, b).entries, VaultMerge.merge3(null, a, b).entries)
    }

    @Test fun symmetricAndStable() {
        val base = v(1, e("1", "old", 1000), e("2", "keep", 900))
        val a = v(2, e("1", "a", 1500), e("3", "new-a", 1600))
        val b = v(2, e("2", "changed-b", 1400))
        val ab = VaultMerge.merge3(base, a, b)
        val ba = VaultMerge.merge3(base, b, a)
        assertEquals(ab.entries, ba.entries)
        // merging the same three again changes nothing
        assertEquals(ab.entries, VaultMerge.merge3(base, ab, b).entries)
    }
}
