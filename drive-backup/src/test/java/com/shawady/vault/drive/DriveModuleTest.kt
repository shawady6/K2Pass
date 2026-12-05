package com.shawady.vault.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveModuleTest {

    @Test fun pkceMatchesTheRfcVector() {
        // RFC 7636, appendix B.
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test fun verifierIsUrlSafeAndLongEnough() {
        val v = Pkce.verifier()
        assertTrue(v.length in 43..128)
        assertTrue(v.all { it.isLetterOrDigit() || it in "-._~" })
        assertTrue(Pkce.verifier() != v)
    }

    @Test fun redirectUsesTheReversedClientId() {
        DriveConfig.clientId = "1234567890-abcdef.apps.googleusercontent.com"
        assertEquals("com.googleusercontent.apps.1234567890-abcdef", DriveConfig.redirectScheme)
        assertEquals("com.googleusercontent.apps.1234567890-abcdef:/oauth2redirect", DriveConfig.redirectUri)
        assertTrue(DriveConfig.configured())
    }

    @Test fun withoutAClientIdTheFeatureIsOffAndTheSchemeIsInert() {
        DriveConfig.clientId = ""
        assertTrue(!DriveConfig.configured())
        assertEquals("com.shawady.vault.nooauth", DriveConfig.redirectScheme)
    }

    @Test fun authUrlAsksForDriveFileOnlyAndCarriesPkce() {
        DriveConfig.clientId = "123-abc.apps.googleusercontent.com"
        val url = DriveAuth.authUrl(state = "st4te", codeVerifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")
        assertTrue(url.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"))
        assertTrue(url.contains("scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fdrive.file"))
        assertTrue(url.contains("code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("access_type=offline"))
        assertTrue(url.contains("state=st4te"))
        assertTrue(url.contains("redirect_uri=com.googleusercontent.apps.123-abc%3A%2Foauth2redirect"))
        // A native app must never carry a client secret.
        assertTrue(!url.contains("client_secret"))
    }

    @Test fun backupNamesSortChronologically() {
        val a = DriveBackup.backupName(1_700_000_000_000L)
        val b = DriveBackup.backupName(1_700_100_000_000L)
        assertTrue(a.startsWith("k2pass-"))
        assertTrue(a.endsWith(".vault"))
        assertTrue(a < b)
    }
}
