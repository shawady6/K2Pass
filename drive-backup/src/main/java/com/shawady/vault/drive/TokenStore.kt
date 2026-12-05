package com.shawady.vault.drive

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Refresh/access tokens at rest. The AES key never leaves the Android Keystore, so a copy of the
 * app's private files (or a backup) is not enough to use the Drive grant.
 */
internal object TokenStore {
    private const val KEY_ALIAS = "k2_drive_token"
    private const val PREFS = "k2_drive"
    private const val SLOT = "tokens"

    fun save(ctx: Context, t: DriveAuth.Tokens) {
        val plain = JSONObject()
            .put("refresh", t.refresh ?: "")
            .put("access", t.access ?: "")
            .put("exp", t.expiresAt)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ct = cipher.doFinal(plain)
        val b64 = Base64.getEncoder()
        val blob = b64.encodeToString(cipher.iv) + ":" + b64.encodeToString(ct)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(SLOT, blob).apply()
        plain.fill(0)
    }

    fun load(ctx: Context): DriveAuth.Tokens? {
        val blob = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(SLOT, null) ?: return null
        return try {
            val (ivB64, ctB64) = blob.split(":", limit = 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, key(),
                GCMParameterSpec(128, Base64.getDecoder().decode(ivB64)),
            )
            val plain = cipher.doFinal(Base64.getDecoder().decode(ctB64))
            val o = JSONObject(String(plain, Charsets.UTF_8))
            plain.fill(0)
            DriveAuth.Tokens(
                refresh = o.optString("refresh", "").ifEmpty { null },
                access = o.optString("access", "").ifEmpty { null },
                expiresAt = o.optLong("exp", 0L),
            )
        } catch (e: Exception) {
            null   // key rotated or blob damaged: the user just reconnects
        }
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(SLOT).apply()
        try {
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                if (containsAlias(KEY_ALIAS)) deleteEntry(KEY_ALIAS)
            }
        } catch (e: Exception) {
        }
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
