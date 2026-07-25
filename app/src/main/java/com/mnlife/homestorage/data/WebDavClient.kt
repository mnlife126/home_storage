package com.mnlife.homestorage.data

import android.util.Log
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.source

/** Thrown for authentication failures (HTTP 401/403). */
class WebDavAuthException(message: String) : IOException(message)

/**
 * Thrown when the server responded successfully but its body is not a valid WebDAV multistatus
 * response (for example an HTML page returned by a NAS web UI instead of a WebDAV endpoint).
 */
class WebDavResponseException(message: String, cause: Throwable? = null) : IOException(message, cause)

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
    suspend fun list(url: String, username: String, password: String): List<StorageFile> =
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
                val contentType = response.header("Content-Type")
                val body = response.body?.string().orEmpty()
                val requestPath = try {
                    java.net.URI(url).path
                } catch (_: Exception) {
                    null
                }
                // A successful (2xx) response whose body is HTML rather than WebDAV XML almost
                // always means the request reached a web UI / login page / reverse proxy instead of
                // a real WebDAV endpoint (a plain PROPFIND to a WebDAV server returns a 207
                // multistatus, never an HTML page). Detect this early and surface the HTTP status
                // and Content-Type so the cause is visible instead of a cryptic XML parser error.
                if (looksLikeHtml(contentType, body)) {
                    throw WebDavResponseException(nonWebDavMessage(response.code, contentType))
                }
                try {
                    PropfindParser.parse(body, requestPath)
                        .map { it.copy(path = WebDavUrls.resolveHref(url, it.path)) }
                        .also { Log.d(TAG, "PROPFIND $url -> ${it.size} entr(y/ies)") }
                } catch (e: WebDavResponseException) {
                    // Enrich the parser's generic message with the HTTP status and Content-Type.
                    throw WebDavResponseException(nonWebDavMessage(response.code, contentType), e)
                }
            }
        }

    private fun looksLikeHtml(contentType: String?, body: String): Boolean {
        if (contentType != null && contentType.contains("html", ignoreCase = true)) return true
        val head = body.trimStart().take(512).lowercase()
        return head.startsWith("<!doctype html") || head.startsWith("<html")
    }

    private fun nonWebDavMessage(code: Int, contentType: String?): String =
        "The server did not return a valid WebDAV response (HTTP $code" +
            (contentType?.let { ", Content-Type: $it" } ?: "") +
            "). Make sure the URL points to a WebDAV endpoint (not a web page or reverse proxy)."

    companion object {
        private const val TAG = "WebDavClient"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(0, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor(loggingInterceptor())
            .build()

        /**
         * Lightweight interceptor that logs each request, its response code/timing, and — crucially
         * for diagnosing connection problems — the exact exception when a call fails (for example
         * "Cleartext HTTP traffic to ... not permitted", DNS failures, or connection refused).
         */
        private fun loggingInterceptor() = okhttp3.Interceptor { chain ->
            val request = chain.request()
            Log.d(TAG, "→ ${request.method} ${request.url}")
            val startNanos = System.nanoTime()
            try {
                val response = chain.proceed(request)
                val tookMs = (System.nanoTime() - startNanos) / 1_000_000
                Log.d(TAG, "← ${response.code} ${request.method} ${request.url} (${tookMs}ms)")
                response
            } catch (e: IOException) {
                Log.w(
                    TAG,
                    "✗ ${request.method} ${request.url} failed: " +
                        "${e.javaClass.simpleName}: ${e.message}",
                    e,
                )
                throw e
            }
        }
    }

    /**
     * Download [url] and copy its body into [output], reporting progress via [onProgress]
     * (copiedBytes, totalBytes where total is -1 when unknown). The caller owns [output] and is
     * responsible for closing it.
     */
    suspend fun download(
        url: String,
        username: String,
        password: String,
        output: java.io.OutputStream,
        onProgress: (copied: Long, total: Long) -> Unit = { _, _ -> },
    ) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .get()
            .applyAuth(username, password)
            .build()
        client.newCall(request).execute().use { response ->
            checkResponse(response)
            val body = response.body ?: throw IOException("Empty response body")
            val total = body.contentLength()
            body.byteStream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var copied = 0L
                onProgress(0L, total)
                while (true) {
                    ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    copied += read
                    onProgress(copied, total)
                }
                output.flush()
            }
        }
    }

    /** Upload [body] to [url] via HTTP PUT (creating or replacing the remote file). */
    suspend fun upload(
        url: String,
        username: String,
        password: String,
        contentType: String?,
        body: RequestBody,
    ) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .put(body)
            .apply { contentType?.let { header("Content-Type", it) } }
            .applyAuth(username, password)
            .build()
        client.newCall(request).execute().use { response -> checkResponse(response) }
    }

    /** Create the collection (directory) at [url] via MKCOL. Succeeds if it already exists. */
    suspend fun makeCollection(url: String, username: String, password: String) =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .method("MKCOL", null)
                .applyAuth(username, password)
                .build()
            client.newCall(request).execute().use { response ->
                // 405 (Method Not Allowed) means the collection already exists — treat as success.
                if (response.code == 401 || response.code == 403) {
                    throw WebDavAuthException("HTTP ${response.code}")
                }
                if (!response.isSuccessful && response.code != 405) {
                    throw IOException("Unexpected HTTP ${response.code}")
                }
            }
        }

    /** Delete the resource at [url] via DELETE. A missing resource (404) is treated as success. */
    suspend fun delete(url: String, username: String, password: String) =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .delete()
                .applyAuth(username, password)
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) {
                    throw WebDavAuthException("HTTP ${response.code}")
                }
                // 404 means the resource is already gone; treat DELETE as idempotent and succeed.
                if (!response.isSuccessful && response.code != 404) {
                    throw IOException("Unexpected HTTP ${response.code}")
                }
            }
        }

    /**
     * Move (or rename) the resource at [sourceUrl] to [destinationUrl] via the WebDAV MOVE method.
     * [overwrite] maps to the `Overwrite: T/F` header.
     */
    suspend fun move(
        sourceUrl: String,
        destinationUrl: String,
        username: String,
        password: String,
        overwrite: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(sourceUrl)
            .method("MOVE", null)
            .header("Destination", destinationUrl)
            .header("Overwrite", if (overwrite) "T" else "F")
            .applyAuth(username, password)
            .build()
        client.newCall(request).execute().use { response -> checkResponse(response) }
    }

    private fun Request.Builder.applyAuth(username: String, password: String): Request.Builder {
        if (username.isNotEmpty()) {
            header("Authorization", Credentials.basic(username, password))
        }
        return this
    }

    private fun checkResponse(response: okhttp3.Response) {
        when {
            response.code == 401 || response.code == 403 ->
                throw WebDavAuthException("HTTP ${response.code}")
            !response.isSuccessful ->
                throw IOException("Unexpected HTTP ${response.code}")
        }
    }
}

/** Build a streaming [RequestBody] that reads from [provider] each time it is sent. */
fun streamingRequestBody(
    contentType: String?,
    contentLength: Long,
    provider: () -> InputStream,
): RequestBody = object : RequestBody() {
    override fun contentType() = contentType?.toMediaTypeOrNull()
    override fun contentLength(): Long = contentLength
    override fun writeTo(sink: okio.BufferedSink) {
        provider().use { input -> sink.writeAll(input.source()) }
    }
}
