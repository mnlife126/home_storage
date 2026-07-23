package com.mnlife.homestorage.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Thrown for authentication failures (HTTP 401/403). */
class WebDavAuthException(message: String) : IOException(message)

/**
 * A very small WebDAV client built on OkHttp. Supports the operations the browser needs:
 * listing a collection via PROPFIND and building download/stream URLs.
 */
class WebDavClient(
    private val client: OkHttpClient = defaultClient(),
) {

    private val propfindBody = """
        <?xml version="1.0" encoding="utf-8"?>
        <d:propfind xmlns:d="DAV:">
          <d:prop>
            <d:resourcetype/>
            <d:getcontentlength/>
            <d:getlastmodified/>
            <d:getcontenttype/>
            <d:displayname/>
          </d:prop>
        </d:propfind>
    """.trimIndent()

    /**
     * List the direct children of [url] using PROPFIND Depth: 1.
     * The requested collection itself is filtered out of the results.
     */
    suspend fun list(url: String, username: String, password: String): List<WebDavFile> =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .method("PROPFIND", propfindBody.toRequestBody())
                .header("Depth", "1")
                .header("Content-Type", "application/xml; charset=utf-8")
                .apply {
                    if (username.isNotEmpty()) {
                        header("Authorization", Credentials.basic(username, password))
                    }
                }
                .build()

            client.newCall(request).execute().use { response ->
                when {
                    response.code == 401 || response.code == 403 ->
                        throw WebDavAuthException("HTTP ${response.code}")
                    !response.isSuccessful ->
                        throw IOException("Unexpected HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                val requestPath = try {
                    java.net.URI(url).path
                } catch (_: Exception) {
                    null
                }
                PropfindParser.parse(body, requestPath)
                    .map { it.copy(href = WebDavUrls.resolveHref(url, it.href)) }
            }
        }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
