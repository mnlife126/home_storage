package com.mnlife.homestorage.data.storage

import com.mnlife.homestorage.data.StorageFile
import java.io.InputStream
import java.io.OutputStream

/**
 * How a [StorageFile] should be played by the built-in Media3 player. Each backend maps to the
 * kind of data source ExoPlayer needs, since the player has to build the right
 * `DataSource.Factory` (HTTP with auth, a `content://` URI, or a raw NFS reader).
 */
sealed class PlaybackSource {
    /** Streamed over HTTP(S); [authHeader] is a full `Authorization` header value or null. */
    data class Http(val url: String, val authHeader: String?) : PlaybackSource()

    /** A local `content://` (or `file://`) URI handled by the platform data source. */
    data class ContentUri(val uri: String) : PlaybackSource()

    /** An NFSv3 file, read through a custom data source. */
    data class Nfs(
        val host: String,
        val export: String,
        val path: String,
        val uid: Int,
        val gid: Int,
    ) : PlaybackSource()
}

/**
 * Backend-neutral view of a storage location. Implementations wrap a concrete backend (WebDAV,
 * local SAF tree, NFS export) so the browser, player and transfer engine can work against any of
 * them without knowing the details.
 *
 * All suspend functions perform blocking I/O and must be called off the main thread (they switch to
 * an IO dispatcher internally).
 */
interface StorageProvider {

    /** The entry to start browsing from (the account's configured root). */
    fun root(): StorageFile

    /** List the direct children of the collection identified by [path]. */
    suspend fun list(path: String): List<StorageFile>

    /**
     * Download the file at [path], writing its bytes to [output] and reporting progress via
     * [onProgress] (copiedBytes, totalBytes where total is -1 when unknown). The caller owns and
     * closes [output].
     */
    suspend fun download(
        path: String,
        output: OutputStream,
        onProgress: (copied: Long, total: Long) -> Unit = { _, _ -> },
    )

    /**
     * Upload a new file named [name] into the collection [folderPath]. [size] is the content length
     * (or -1 when unknown) and [input] supplies a fresh stream of the content each time it is
     * called.
     */
    suspend fun upload(
        folderPath: String,
        name: String,
        contentType: String?,
        size: Long,
        input: () -> InputStream,
    )

    /** Create a child collection named [name] under [folderPath] and return it. */
    suspend fun makeDirectory(folderPath: String, name: String): StorageFile

    /**
     * Overwrite the file identified by [path] with [bytes] (truncating any existing content). Used
     * by the built-in text editor to save changes back to the backend.
     */
    suspend fun writeFile(path: String, contentType: String?, bytes: ByteArray)

    /** Describe how [file] should be played by the built-in player. */
    fun playbackSource(file: StorageFile): PlaybackSource
}
