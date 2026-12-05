package com.shawady.vault.drive

/**
 * Everything that decides where the backup goes. The client id is baked in at build time
 * (`K2_DRIVE_CLIENT_ID` gradle property) and is empty until the user creates an OAuth client.
 *
 * Scope is `drive.file` on purpose: the app can only see and touch the files it created itself.
 * It cannot read the rest of the user's Drive.
 */
object DriveConfig {
    /** Android OAuth client id, e.g. "1234567890-abc.apps.googleusercontent.com". Empty = feature unavailable. */
    var clientId: String = ""

    const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val FOLDER_NAME = "K2Pass backup"
    const val BACKUP_PREFIX = "k2pass-"

    /** Google's native-app redirect: the reversed client id as the scheme, `:/oauth2redirect` as the path. */
    val redirectScheme: String
        get() = if (clientId.isEmpty()) "com.shawady.vault.nooauth"
        else "com.googleusercontent.apps." + clientId.substringBefore(".apps.googleusercontent.com")

    val redirectUri: String get() = "$redirectScheme:/oauth2redirect"

    fun configured(): Boolean = clientId.isNotEmpty()

    val authEndpoint = "https://accounts.google.com/o/oauth2/v2/auth"
    val tokenEndpoint = "https://oauth2.googleapis.com/token"
    val apiBase = "https://www.googleapis.com/drive/v3"
    val uploadBase = "https://www.googleapis.com/upload/drive/v3"
}
