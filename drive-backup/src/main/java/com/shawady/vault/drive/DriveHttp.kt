package com.shawady.vault.drive

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Minimal HTTP: this module has no dependencies beyond the platform. */
internal object DriveHttp {
    class HttpError(val status: Int, val body: String) : Exception("HTTP $status")

    private const val TIMEOUT = 30_000

    fun postForm(url: String, params: Map<String, String>): JSONObject {
        val body = params.entries.joinToString("&") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        val c = open(url)
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        return JSONObject(read(c))
    }

    fun postJson(url: String, token: String, json: String): JSONObject {
        val c = open(url)
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        c.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        return JSONObject(read(c))
    }

    fun postMultipart(url: String, token: String, boundary: String, body: ByteArray): JSONObject {
        val c = open(url)
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        c.outputStream.use { it.write(body) }
        return JSONObject(read(c))
    }

    fun get(url: String, token: String): JSONObject {
        val c = open(url)
        c.setRequestProperty("Authorization", "Bearer $token")
        return JSONObject(read(c))
    }

    fun getBytes(url: String, token: String): ByteArray {
        val c = open(url)
        c.setRequestProperty("Authorization", "Bearer $token")
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        c.disconnect()
        if (code !in 200..299) throw HttpError(code, String(bytes, Charsets.UTF_8).take(400))
        return bytes
    }

    fun delete(url: String, token: String) {
        val c = open(url)
        c.requestMethod = "DELETE"
        c.setRequestProperty("Authorization", "Bearer $token")
        read(c)
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT
            readTimeout = TIMEOUT
            instanceFollowRedirects = false
        }

    private fun read(c: HttpURLConnection): String {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.use { s ->
            val out = ByteArrayOutputStream()
            s.copyTo(out)
            out.toString("UTF-8")
        } ?: ""
        c.disconnect()
        if (code !in 200..299) throw HttpError(code, text.take(400))
        return text
    }
}
