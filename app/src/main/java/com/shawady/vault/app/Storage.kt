package com.shawady.vault.app

import android.content.Context
import android.util.Base64
import com.shawady.vault.core.BiometricUnlock
import com.shawady.vault.core.VaultCrypto
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Private-storage persistence. The vault file is always encrypted; nothing sensitive is stored in clear. */
class VaultStore(ctx: Context) {
    private val appCtx: Context = ctx.applicationContext
    private val dir: File = ctx.filesDir
    private val vaultFile = File(dir, "vault.json")
    private val bioFile = File(dir, "bio.json")
    /** Rolling copy of the last known-good vault (see [rollBackup]); used if vault.json is ever unreadable. */
    private val bakFile = File(dir, "vault.json.bak")
    /** The vault that was on this device just before an import replaced it. Encrypted like the vault itself. */
    private val preImportFile = File(dir, "vault.json.pre-import")
    private val prefs = ctx.getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)

    fun appContext(): Context = appCtx

    fun exists(): Boolean = vaultFile.exists()
    fun rawJson(): String = vaultFile.readText()
    fun load(): VaultCrypto.VaultFile = try {
        VaultCrypto.VaultFile.fromJson(rawJson())
    } catch (e: Exception) {
        // vault.json is unreadable (e.g. a torn write after power loss): fall back to the last good copy.
        if (bakFile.exists()) VaultCrypto.VaultFile.fromJson(bakFile.readText()) else throw e
    }

    fun save(f: VaultCrypto.VaultFile) {
        rollBackup()
        writeAtomic(vaultFile, f.toJson())
    }

    /** Replace the local vault with a file from another device (validated first). */
    fun importRaw(json: String) {
        VaultCrypto.VaultFile.fromJson(json)
        // The unlocked in-memory copy belongs to the vault being replaced; it must never be written back over the import.
        Session.lock()
        if (vaultFile.exists()) {
            try {
                Files.copy(vaultFile.toPath(), preImportFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
            }
        }
        writeAtomic(vaultFile, json)
        deleteBlob()
        PinStore(appCtx).clear()
    }

    fun saveBlob(b: BiometricUnlock.Blob) = writeAtomic(
        bioFile,
        JSONObject().put("iv", enc(b.iv)).put("ct", enc(b.ciphertext)).toString(),
    )

    fun loadBlob(): BiometricUnlock.Blob? {
        if (!bioFile.exists()) return null
        return try {
            val o = JSONObject(bioFile.readText())
            BiometricUnlock.Blob(dec(o.getString("iv")), dec(o.getString("ct")))
        } catch (e: Exception) {
            null
        }
    }

    fun deleteBlob() { bioFile.delete() }

    /** Biometric unlock is only allowed for 7 days after the last master-password unlock. */
    fun markMasterUnlock() { prefs.edit().putLong("last_master", System.currentTimeMillis()).apply() }

    fun biometricStillAllowed(): Boolean =
        System.currentTimeMillis() - prefs.getLong("last_master", 0L) < 7L * 24 * 3600 * 1000

    /** write -> fsync -> atomic rename, so a crash or power loss leaves either the old or the new file, never a torn one. */
    private fun writeAtomic(target: File, text: String) {
        val tmp = File(dir, target.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    /**
     * Keeps a copy of the current vault file before it is replaced, at most once every [BACKUP_MIN_AGE_MS]
     * (a vault with voice notes can be large). The current file is only copied if it parses, so a corrupt
     * vault.json can never overwrite the good backup.
     */
    private fun rollBackup() {
        try {
            if (!vaultFile.exists()) return
            if (bakFile.exists() && System.currentTimeMillis() - bakFile.lastModified() < BACKUP_MIN_AGE_MS) return
            VaultCrypto.VaultFile.fromJson(vaultFile.readText())
            val tmp = File(dir, bakFile.name + ".tmp")
            Files.copy(vaultFile.toPath(), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING)
            Files.move(tmp.toPath(), bakFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            // A failed backup must never block saving the vault itself.
        }
    }

    private companion object {
        const val BACKUP_MIN_AGE_MS = 10L * 60 * 1000
    }

    private fun enc(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun dec(s: String) = Base64.decode(s, Base64.NO_WRAP)
}
