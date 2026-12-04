package com.shawady.vault.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Argon2kt is a native Android library, so the crypto round-trip cannot run in a JVM unit test (it needs an
 * instrumented test). The parameter checks, which protect against hostile vault files, are pure Kotlin.
 */
class KdfParamsTest {

    private fun vaultJson(m: Int, t: Int, p: Int, v: Int = 1) =
        """{"v":$v,"m":$m,"t":$t,"p":$p,"salt":"AAAA","wk":"AAAA","data":"AAAA"}"""

    @Test
    fun defaultsAreAccepted() {
        VaultCrypto.KdfParams().validate()
        val f = VaultCrypto.VaultFile.fromJson(vaultJson(65536, 3, 2))
        assertEquals(65536, f.kdf.memoryKiB)
    }

    @Test
    fun pinParamsAreAccepted() {
        VaultCrypto.KdfParams(32768, 3, 2).validate()
    }

    @Test
    fun hugeMemoryIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.VaultFile.fromJson(vaultJson(Int.MAX_VALUE, 3, 2))
        }
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.VaultFile.fromJson(vaultJson(VaultCrypto.KdfParams.MAX_MEMORY_KIB + 1, 3, 2))
        }
    }

    @Test
    fun hugeIterationsOrParallelismAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.VaultFile.fromJson(vaultJson(65536, Int.MAX_VALUE, 2))
        }
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.VaultFile.fromJson(vaultJson(65536, 3, 1000))
        }
    }

    @Test
    fun zeroOrNegativeValuesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { VaultCrypto.VaultFile.fromJson(vaultJson(65536, 0, 2)) }
        assertThrows(IllegalArgumentException::class.java) { VaultCrypto.VaultFile.fromJson(vaultJson(65536, 3, 0)) }
        assertThrows(IllegalArgumentException::class.java) { VaultCrypto.VaultFile.fromJson(vaultJson(-1, 3, 2)) }
    }

    @Test
    fun memoryMustBeAtLeastEightKiBPerLane() {
        assertThrows(IllegalArgumentException::class.java) { VaultCrypto.KdfParams(15, 3, 2).validate() }
        VaultCrypto.KdfParams(16, 1, 2).validate()
    }

    @Test
    fun unsupportedVersionIsStillRejected() {
        assertThrows(IllegalArgumentException::class.java) { VaultCrypto.VaultFile.fromJson(vaultJson(65536, 3, 2, v = 2)) }
    }
}
