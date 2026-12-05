package com.shawady.vault.drive

import android.content.Context
import android.net.Uri

/**
 * The two halves of the OAuth handshake, so the app never touches tokens or the PKCE verifier itself.
 * Nothing here runs unless the user turns the feature on.
 */
object DriveConnect {
    private const val PREFS = "k2_drive_flow"
    private const val K_VERIFIER = "verifier"
    private const val K_STATE = "state"

    /** Build the consent URL and remember the PKCE verifier for the return trip. */
    fun begin(ctx: Context): String {
        val verifier = Pkce.verifier()
        val state = Pkce.state()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(K_VERIFIER, verifier).putString(K_STATE, state).apply()
        return DriveAuth.authUrl(state, verifier)
    }

    /** true = this URI was our redirect and the connection is now stored. */
    fun complete(ctx: Context, uri: Uri): Boolean {
        if (!uri.toString().startsWith(DriveConfig.redirectScheme + ":")) return false
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val verifier = sp.getString(K_VERIFIER, null) ?: throw IllegalStateException("no pending sign-in")
        val state = sp.getString(K_STATE, null)
        val (code, gotState) = DriveAuth.parseRedirect(uri) ?: throw IllegalStateException("no code in redirect")
        if (state == null || gotState != state) throw IllegalStateException("state mismatch")
        val tokens = DriveAuth.exchange(code, verifier)
        TokenStore.save(ctx, tokens)
        sp.edit().clear().apply()
        return true
    }

    fun signOut(ctx: Context) {
        DriveApi.disconnect(ctx)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
