package com.mnlife.homestorage.data.storage

import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.StorageFile
import com.mnlife.homestorage.data.WebDavClient
import com.mnlife.homestorage.data.streamingRequestBody
import java.io.InputStream
import java.io.OutputStream
import okhttp3.Credentials

/**
 * [StorageProvider] backed by the app's built-in [WebDavClient]. Paths are absolute WebDAV URLs.
 */
class WebDavStorageProvider(
    private val account: Account,
    private val client: WebDavClient = WebDavClient(),
) : StorageProvider {

    override fun root(): StorageFile = StorageFile(
        path = account.normalizedBaseUrl,
        name = account.label.ifBlank { account.baseUrl },
        isDirectory = true,
    )

    override suspend fun list(path: String): List<StorageFile> =
        client.list(path, account.username, account.password)

    override suspend fun download(
        path: String,
        output: OutputStream,
        onProgress: (copied: Long, total: Long) -> Unit,
    ) {
        client.download(path, account.username, account.password, output, onProgress)
    }

    override suspend fun upload(
        folderPath: String,
        name: String,
        contentType: String?,
        size: Long,
        input: () -> InputStream,
    ) {
        val putUrl = joinUrl(folderPath, name)
        val body = streamingRequestBody(contentType, size, input)
        client.upload(putUrl, account.username, account.password, contentType, body)
    }

    override suspend fun makeDirectory(folderPath: String, name: String): StorageFile {
        val url = joinUrl(folderPath, name)
        client.makeCollection(url, account.username, account.password)
        return StorageFile(path = if (url.endsWith("/")) url else "$url/", name = name, isDirectory = true)
    }

    override suspend fun writeFile(path: String, contentType: String?, bytes: ByteArray) {
        val body = streamingRequestBody(contentType, bytes.size.toLong()) {
            java.io.ByteArrayInputStream(bytes)
        }
        client.upload(path, account.username, account.password, contentType, body)
    }

    override fun playbackSource(file: StorageFile): PlaybackSource {
        val auth = if (account.username.isNotEmpty()) {
            Credentials.basic(account.username, account.password)
        } else {
            null
        }
        return PlaybackSource.Http(url = file.path, authHeader = auth)
    }

    private fun joinUrl(folderUrl: String, name: String): String {
        val base = if (folderUrl.endsWith("/")) folderUrl else "$folderUrl/"
        return base + android.net.Uri.encode(name)
    }
}
