package com.shawady.vault.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Wire format helpers for LAN sync. Everything here is pure: no Android, no sockets, so it is
 * covered by JVM tests.
 *
 * Two things the old protocol was missing:
 *  - the RESPONSE was never authenticated, so anything on the Wi-Fi could answer with a different
 *    (or older) vault and the phone would merge it. [responseMac] binds nonce + revision + body hash
 *    to the pairing secret, which an attacker does not have.
 *  - nothing stopped an old vault file from being replayed. [acceptableRev] rejects a copy whose
 *    revision is behind ours instead of merging it.
 */
object VaultSync {
    /** Body is the vault JSON, gzipped on the wire. */
    fun encode(json: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(json) }
        return out.toByteArray()
    }

    fun decode(gz: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(gz)).use { it.readBytes() }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * MAC over a response: `r|<nonce>|<rev>|<sha256(body)>`. The nonce makes every answer unique, the
     * revision stops an old body from being swapped in, and the body hash covers the payload.
     */
    fun responseMac(secret: ByteArray, nonce: String, rev: Long, bodyHash: String): String =
        mac(secret, "r|$nonce|$rev|$bodyHash")

    /** MAC the client puts on an upload: `p|<nonce>|<rev>|<sha256(body)>`. */
    fun pushMac(secret: ByteArray, nonce: String, rev: Long, bodyHash: String): String =
        mac(secret, "p|$nonce|$rev|$bodyHash")

    fun mac(secret: ByteArray, msg: String): String {
        val m = Mac.getInstance("HmacSHA256")
        m.init(SecretKeySpec(secret, "HmacSHA256"))
        return m.doFinal(msg.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    /** A copy must not be older than what we already have; a newer one wins, an equal one is a no-op. */
    fun acceptableRev(localRev: Long, remoteRev: Long): Boolean = remoteRev >= localRev

    /** Entries touched after [since] (epoch millis), for incremental pulls. */
    fun changedSince(v: VaultData, since: Long): VaultData =
        VaultData(v.entries.filter { it.updatedAt > since }, v.rev)

    fun maxUpdatedAt(v: VaultData): Long = v.entries.maxOfOrNull { it.updatedAt } ?: 0L
}
