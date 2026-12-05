package com.shawady.vault.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Pairing secrets, encrypted with a key that lives in the Android Keystore. They used to sit in plain
 * SharedPreferences; a stolen/rooted copy of the app's files could then be used to pull the vault.
 * Any secrets found in the old plaintext slot are migrated once and the old slot is wiped.
 */
object LanSecrets {
    private const val PREFS = "k2_lan"
    private const val SLOT = "secrets"
    private const val OLD_PREFS = "k2_settings"
    private const val OLD_SLOT = "lan_secrets"
    private const val KEY_ALIAS = "k2_lan_secrets"

    fun list(ctx: Context): List<String> {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        migrateIfNeeded(ctx)
        val blob = sp.getString(SLOT, null) ?: return emptyList()
        return try {
            val (ivB64, ctB64) = blob.split(":", limit = 2)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP)))
            String(c.doFinal(Base64.decode(ctB64, Base64.NO_WRAP)), Charsets.UTF_8)
                .split(',').filter { it.length == 43 }
        } catch (e: Exception) {
            emptyList()   // key rotated: the user re-pairs
        }
    }

    fun add(ctx: Context, secretB64: String) {
        if (secretB64.length != 43) return
        write(ctx, (list(ctx) + secretB64).distinct().takeLast(5))
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(SLOT).apply()
        ctx.getSharedPreferences(OLD_PREFS, Context.MODE_PRIVATE).edit().remove(OLD_SLOT).apply()
    }

    private fun write(ctx: Context, secrets: List<String>) {
        val plain = secrets.joinToString(",").toByteArray(Charsets.UTF_8)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(plain)
        val blob = Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(SLOT, blob).apply()
        plain.fill(0)
    }

    private fun migrateIfNeeded(ctx: Context) {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (sp.contains(SLOT)) return
        val old = ctx.getSharedPreferences(OLD_PREFS, Context.MODE_PRIVATE)
        val plain = (old.getString(OLD_SLOT, "") ?: "").split(',').filter { it.length == 43 }
        if (plain.isEmpty()) return
        write(ctx, plain)
        old.edit().remove(OLD_SLOT).apply()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }
}
