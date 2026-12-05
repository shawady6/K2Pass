package com.shawady.vault.drive

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.UUID

/**
 * The Drive calls K2Pass needs, and nothing more: one folder, upload, list, download, delete.
 * Every query is limited to `drive.file`, so only files this app created are ever visible.
 */
object DriveApi {

    /** A valid access token, refreshing it with the Keystore-held refresh token when needed. */
    fun accessToken(ctx: Context): String? {
        val t = TokenStore.load(ctx) ?: return null
        if (t.access != null && t.expiresAt - 60_000L > System.currentTimeMillis()) return t.access
        val r = t.refresh ?: return null
        val fresh = DriveAuth.refresh(r)
        TokenStore.save(ctx, fresh)
        return fresh.access
    }

    fun isConnected(ctx: Context): Boolean = TokenStore.load(ctx)?.refresh != null

    fun disconnect(ctx: Context) = TokenStore.clear(ctx)

    /** The app's own folder; created on first use. */
    fun folderId(ctx: Context, token: String): String {
        val q = "name = '${DriveConfig.FOLDER_NAME}' and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
        val found = list(ctx, token, q)
        found.firstOrNull()?.let { return it.id }
        val body = JSONObject()
            .put("name", DriveConfig.FOLDER_NAME)
            .put("mimeType", "application/vnd.google-apps.folder")
            .toString()
        val created = DriveHttp.postJson(DriveConfig.apiBase + "/files?fields=id", token, body)
        return created.getString("id")
    }

    data class RemoteFile(val id: String, val name: String, val modifiedTime: String, val size: Long)

    fun list(ctx: Context, token: String, q: String): List<RemoteFile> {
        val url = DriveConfig.apiBase + "/files?spaces=drive&fields=files(id,name,modifiedTime,size)" +
            "&pageSize=50&q=" + URLEncoder.encode(q, "UTF-8")
        val o = DriveHttp.get(url, token)
        val arr = o.optJSONArray("files") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val f = arr.getJSONObject(i)
            RemoteFile(
                id = f.getString("id"),
                name = f.optString("name", ""),
                modifiedTime = f.optString("modifiedTime", ""),
                size = f.optString("size", "0").toLongOrNull() ?: 0L,
            )
        }
    }

    /** Newest backups first. */
    fun listBackups(ctx: Context, token: String, folderId: String): List<RemoteFile> =
        list(ctx, token, "'$folderId' in parents and name contains '${DriveConfig.BACKUP_PREFIX}' and trashed = false")
            .sortedByDescending { it.modifiedTime }

    /** Multipart upload of one already-encrypted vault file. */
    fun upload(ctx: Context, token: String, name: String, bytes: ByteArray, folderId: String): RemoteFile {
        val boundary = "k2-" + UUID.randomUUID().toString().replace("-", "")
        val meta = JSONObject().put("name", name).put("parents", org.json.JSONArray().put(folderId)).toString()
        val out = ByteArrayOutputStream()
        out.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray())
        out.write(meta.toByteArray(Charsets.UTF_8))
        out.write("\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray())
        out.write(bytes)
        out.write("\r\n--$boundary--\r\n".toByteArray())
        val url = DriveConfig.uploadBase + "/files?uploadType=multipart&fields=id,name,modifiedTime,size"
        val o = DriveHttp.postMultipart(url, token, boundary, out.toByteArray())
        return RemoteFile(
            id = o.getString("id"),
            name = o.optString("name", name),
            modifiedTime = o.optString("modifiedTime", ""),
            size = o.optString("size", bytes.size.toString()).toLongOrNull() ?: bytes.size.toLong(),
        )
    }

    fun download(ctx: Context, token: String, id: String): ByteArray =
        DriveHttp.getBytes(DriveConfig.apiBase + "/files/$id?alt=media", token)

    fun delete(ctx: Context, token: String, id: String) {
        DriveHttp.delete(DriveConfig.apiBase + "/files/$id", token)
    }
}
