package com.shawady.vault.app

import android.content.Context
import android.util.Base64
import com.shawady.vault.core.LanPushClient
import com.shawady.vault.core.VaultCrypto
import com.shawady.vault.core.VaultData
import com.shawady.vault.core.VaultMerge
import com.shawady.vault.core.VaultSync
import java.io.File

/**
 * The sync engine. One round:
 *  1. read the base (the last state both sides agreed on) for this peer,
 *  2. pull the peer's vault (gzipped, signed — an unsigned body is refused unless the peer is a
 *     legacy build the user explicitly allowed),
 *  3. three-way merge base/local/remote, so an edit made on a device whose clock is behind still wins,
 *  4. push our merged state back and store it as the new base.
 *
 * The vault file itself is what travels: it is already encrypted with the master password, so this
 * code never sees plaintext and never needs the key to move data — only to merge.
 */
object LanSyncOps {
    data class Outcome(val ok: Boolean, val changed: Boolean, val message: String)

    private fun baseFile(ctx: Context, secret: ByteArray): File =
        File(ctx.filesDir, "sync-base-" + VaultSync.sha256(secret).take(16) + ".json")

    private fun readBase(ctx: Context, secret: ByteArray, key: ByteArray): VaultData? {
        val f = baseFile(ctx, secret)
        if (!f.exists()) return null
        return try {
            VaultData.fromBytes(VaultCrypto.readPayload(VaultCrypto.VaultFile.fromJson(f.readText()), key))
        } catch (e: Exception) {
            null
        }
    }

    private fun writeBase(ctx: Context, secret: ByteArray, raw: String) {
        try {
            baseFile(ctx, secret).writeText(raw)
        } catch (e: Exception) {
        }
    }

    /** Full round trip with one peer. Must run off the main thread. */
    fun syncNow(
        ctx: Context,
        store: VaultStore,
        host: String,
        port: Int,
        secret: ByteArray,
        allowLegacy: Boolean = false,
    ): Outcome {
        val local = Session.data ?: return Outcome(false, false, "افتح الخزنة الأول")
        val key = Session.keyCopy() ?: return Outcome(false, false, "افتح الخزنة الأول")
        try {
            val base = readBase(ctx, secret, key)
            val pulled = LanPushClient.pull(host, port, secret, 0L, 5000, allowLegacy)
                ?: return Outcome(false, false, "الجهاز التاني ما ردّش برد موثّق")
            val remote = VaultData.fromBytes(VaultCrypto.readPayload(VaultCrypto.VaultFile.fromJson(pulled.json), key))
            if (!VaultSync.acceptableRev(local.rev, remote.rev)) {
                return Outcome(false, false, "النسخة اللي جاية أقدم من نسختك — اترفضت")
            }
            val merged = VaultMerge.merge3(base, local, remote)
            val changed = merged.entries != local.entries
            if (changed) {
                Session.quiet = true
                try { Session.persist(store, merged) } finally { Session.quiet = false }
            }
            val raw = store.rawJson()
            LanPushClient.push(host, port, secret, raw, 5000)   // best effort: the peer may be pull-only
            writeBase(ctx, secret, raw)
            return Outcome(
                true, changed,
                if (changed) "اتزامن ✔ فيه تحديثات" else "متزامن — مفيش جديد",
            )
        } catch (e: Exception) {
            return Outcome(false, false, "فشل التزامن: " + (e.message ?: "خطأ"))
        } finally {
            key.fill(0)
        }
    }

    /**
     * A peer pushed its vault to us (we are the server). Merge it into the open vault; refuse while
     * locked, because merging needs the key and silently replacing the vault would be worse.
     */
    fun mergeIncoming(store: VaultStore, json: String): Boolean {
        val local = Session.data ?: return false
        val key = Session.keyCopy() ?: return false
        val remote = try {
            VaultData.fromBytes(VaultCrypto.readPayload(VaultCrypto.VaultFile.fromJson(json), key))
        } catch (e: Exception) {
            return false
        } finally {
            key.fill(0)
        }
        val merged = VaultMerge.merge(local, remote)
        if (merged.entries == local.entries) return true
        Session.quiet = true
        try { Session.persist(store, merged) } finally { Session.quiet = false }
        return true
    }

    fun secretBytes(b64: String): ByteArray = Base64.decode(b64, Base64.URL_SAFE)

    /** Every paired secret, newest last. */
    fun secrets(ctx: Context): List<String> = LanSecrets.list(ctx)
}
