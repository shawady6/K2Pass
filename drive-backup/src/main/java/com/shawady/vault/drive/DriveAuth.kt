package com.shawady.vault.drive

import android.net.Uri
import org.json.JSONObject
import java.net.URLEncoder

/** OAuth 2.0 authorization-code flow with PKCE against Google, for the `drive.file` scope only. */
object DriveAuth {
    data class Tokens(val refresh: String?, val access: String?, val expiresAt: Long)

    /** The consent URL to open in a browser / Custom Tab. */
    fun authUrl(state: String, codeVerifier: String): String {
        require(DriveConfig.configured()) { "no client id" }
        return DriveConfig.authEndpoint + "?" + listOf(
            "client_id" to DriveConfig.clientId,
            "redirect_uri" to DriveConfig.redirectUri,
            "response_type" to "code",
            "scope" to DriveConfig.SCOPE,
            "code_challenge" to Pkce.challenge(codeVerifier),
            "code_challenge_method" to "S256",
            "access_type" to "offline",
            "prompt" to "consent",
            "include_granted_scopes" to "true",
            "state" to state,
        ).joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
    }

    fun exchange(code: String, codeVerifier: String): Tokens {
        val o = DriveHttp.postForm(
            DriveConfig.tokenEndpoint,
            mapOf(
                "client_id" to DriveConfig.clientId,
                "code" to code,
                "code_verifier" to codeVerifier,
                "grant_type" to "authorization_code",
                "redirect_uri" to DriveConfig.redirectUri,
            ),
        )
        return parse(o)
    }

    fun refresh(refreshToken: String): Tokens {
        val o = DriveHttp.postForm(
            DriveConfig.tokenEndpoint,
            mapOf(
                "client_id" to DriveConfig.clientId,
                "refresh_token" to refreshToken,
                "grant_type" to "refresh_token",
            ),
        )
        return parse(o).let { it.copy(refresh = it.refresh ?: refreshToken) }
    }

    private fun parse(o: JSONObject): Tokens = Tokens(
        refresh = o.optString("refresh_token", "").ifEmpty { null },
        access = o.optString("access_token", "").ifEmpty { null },
        expiresAt = System.currentTimeMillis() + o.optLong("expires_in", 3600L) * 1000L,
    )

    /** Reads `code`/`state` out of the redirect the browser came back with. */
    fun parseRedirect(uri: Uri): Pair<String, String>? {
        val code = uri.getQueryParameter("code") ?: return null
        val state = uri.getQueryParameter("state") ?: return null
        return code to state
    }
}
