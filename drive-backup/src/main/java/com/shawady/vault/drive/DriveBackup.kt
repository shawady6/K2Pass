package com.shawady.vault.drive

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the app calls. Takes the bytes that are already encrypted with the user's master password and
 * puts them in the app's own Drive folder; keeps the last [KEEP] copies and never uploads anything else.
 */
object DriveBackup {
    const val KEEP = 7

    fun isConfigured(): Boolean = DriveConfig.configured()

    fun isConnected(ctx: Context): Boolean = DriveApi.isConnected(ctx)

    fun disconnect(ctx: Context) = DriveApi.disconnect(ctx)

    fun backupName(now: Long = System.currentTimeMillis()): String =
        DriveConfig.BACKUP_PREFIX + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now)) + ".vault"

    /** Uploads and prunes old copies. Returns the uploaded file name. Throws on network/auth failure. */
    fun upload(ctx: Context, encrypted: ByteArray): String {
        val token = DriveApi.accessToken(ctx) ?: throw IllegalStateException("not connected")
        val folder = DriveApi.folderId(ctx, token)
        val name = backupName()
        DriveApi.upload(ctx, token, name, encrypted, folder)
        val all = DriveApi.listBackups(ctx, token, folder)
        all.drop(KEEP).forEach { old ->
            try {
                DriveApi.delete(ctx, token, old.id)
            } catch (e: Exception) {
                // pruning is best effort: a leftover copy is harmless
            }
        }
        return name
    }

    /** Newest backup's bytes, for "استرجاع من درايف". */
    fun latest(ctx: Context): Pair<String, ByteArray>? {
        val token = DriveApi.accessToken(ctx) ?: return null
        val folder = DriveApi.folderId(ctx, token)
        val newest = DriveApi.listBackups(ctx, token, folder).firstOrNull() ?: return null
        return newest.name to DriveApi.download(ctx, token, newest.id)
    }

    fun list(ctx: Context): List<DriveApi.RemoteFile> {
        val token = DriveApi.accessToken(ctx) ?: return emptyList()
        val folder = DriveApi.folderId(ctx, token)
        return DriveApi.listBackups(ctx, token, folder)
    }
}
