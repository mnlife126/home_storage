package com.mnlife.homestorage.data.storage

import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.StorageFile
import com.mnlife.homestorage.data.WebDavClient
import com.mnlife.homestorage.data.WebDavUrls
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

    override suspend fun delete(file: StorageFile, parentFolderPath: String) {
        client.delete(file.path, account.username, account.password)
    }

    override suspend fun rename(
        file: StorageFile,
        parentFolderPath: String,
        newName: String,
    ): StorageFile {
        val dest = destUrl(parentFolderPath, newName, file.isDirectory)
        client.move(file.path, dest, account.username, account.password)
        return StorageFile(
            path = dest,
            name = newName,
            isDirectory = file.isDirectory,
            size = file.size,
            lastModifiedEpochMillis = file.lastModifiedEpochMillis,
            contentType = file.contentType,
        )
    }

    override suspend fun move(
        file: StorageFile,
        fromFolderPath: String,
        toFolderPath: String,
    ): StorageFile {
        val dest = destUrl(toFolderPath, file.name, file.isDirectory)
        client.move(file.path, dest, account.username, account.password)
        return file.copy(path = dest)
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

    override fun externalPlaybackUri(file: StorageFile): String? =
        WebDavUrls.withEmbeddedCredentials(file.path, account.username, account.password)

    private fun joinUrl(folderUrl: String, name: String): String {
        val base = if (folderUrl.endsWith("/")) folderUrl else "$folderUrl/"
        return base + android.net.Uri.encode(name)
    }

    /** Absolute destination URL for a MOVE, appending a trailing slash for collections. */
    private fun destUrl(folderUrl: String, name: String, isDirectory: Boolean): String {
        val url = joinUrl(folderUrl, name)
        return if (isDirectory && !url.endsWith("/")) "$url/" else url
    }
}
