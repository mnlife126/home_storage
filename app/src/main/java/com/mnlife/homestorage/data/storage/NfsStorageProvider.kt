package com.mnlife.homestorage.data.storage

import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.StorageFile
import com.mnlife.homestorage.data.storage.nfs.Nfs3Client
import com.mnlife.homestorage.data.storage.nfs.RpcAuth
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [StorageProvider] backed by the app's self-contained NFSv3 client. Paths are export-relative
 * (e.g. "/" for the export root, "/movies/clip.mp4" for a file).
 */
class NfsStorageProvider(private val account: Account) : StorageProvider {

    private val auth = RpcAuth(account.uid, account.gid)

    @Volatile
    private var connected: Nfs3Client? = null
    private val connectLock = Any()

    private fun client(): Nfs3Client {
        connected?.let { return it }
        return synchronized(connectLock) {
            connected ?: Nfs3Client(account.host, account.exportPath, auth)
                .also { it.connect() }
                .also { connected = it }
        }
    }

    override fun root(): StorageFile = StorageFile(
        path = "/",
        name = account.label.ifBlank { "${account.host}:${account.exportPath}" },
        isDirectory = true,
    )

    override suspend fun list(path: String): List<StorageFile> = withContext(Dispatchers.IO) {
        val c = client()
        val dirHandle = c.lookupPath(path)
        c.readDirPlus(dirHandle).map { entry ->
            val attr = entry.attr ?: runCatching { c.getAttr(entry.handle) }.getOrNull()
            val isDir = attr?.isDirectory ?: false
            StorageFile(
                path = NfsPaths.join(path, entry.name),
                name = entry.name,
                isDirectory = isDir,
                size = if (isDir) null else attr?.size,
                lastModifiedEpochMillis = attr?.mtimeMillis?.takeIf { it > 0 },
                contentType = null,
            )
        }
    }

    override suspend fun download(
        path: String,
        output: OutputStream,
        onProgress: (copied: Long, total: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val c = client()
        val handle = c.lookupPath(path)
        val total = runCatching { c.getAttr(handle).size }.getOrDefault(-1L)
        var offset = 0L
        onProgress(0L, total)
        while (true) {
            val (data, eof) = c.read(handle, offset, Nfs3Client.IO_CHUNK)
            if (data.isNotEmpty()) {
                output.write(data)
                offset += data.size
                onProgress(offset, total)
            }
            if (eof || data.isEmpty()) break
        }
        output.flush()
    }

    override suspend fun upload(
        folderPath: String,
        name: String,
        contentType: String?,
        size: Long,
        input: () -> InputStream,
    ) = withContext(Dispatchers.IO) {
        val c = client()
        val dirHandle = c.lookupPath(folderPath)
        val fileHandle = c.createFile(dirHandle, name)
        input().use { stream ->
            val buffer = ByteArray(Nfs3Client.IO_CHUNK)
            var offset = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                var written = 0
                while (written < read) {
                    val n = c.write(fileHandle, offset + written, buffer, written, read - written)
                    if (n <= 0) throw IOException("NFS WRITE returned $n")
                    written += n
                }
                offset += read
            }
        }
    }

    override suspend fun makeDirectory(folderPath: String, name: String): StorageFile =
        withContext(Dispatchers.IO) {
            val c = client()
            val dirHandle = c.lookupPath(folderPath)
            c.makeDir(dirHandle, name)
            StorageFile(path = NfsPaths.join(folderPath, name), name = name, isDirectory = true)
        }

    override suspend fun writeFile(path: String, contentType: String?, bytes: ByteArray) =
        withContext(Dispatchers.IO) {
            val c = client()
            val dirHandle = c.lookupPath(NfsPaths.parentOf(path))
            // CREATE (unchecked) truncates an existing file, giving overwrite semantics.
            val fileHandle = c.createFile(dirHandle, NfsPaths.nameOf(path))
            var offset = 0L
            while (offset < bytes.size) {
                val len = minOf(Nfs3Client.IO_CHUNK.toLong(), bytes.size - offset).toInt()
                val n = c.write(fileHandle, offset, bytes, offset.toInt(), len)
                if (n <= 0) throw IOException("NFS WRITE returned $n")
                offset += n
            }
        }

    override fun playbackSource(file: StorageFile): PlaybackSource = PlaybackSource.Nfs(
        host = account.host,
        export = account.exportPath,
        path = file.path,
        uid = account.uid,
        gid = account.gid,
    )
}

/** Pure helpers for export-relative NFS paths, kept Android-free so they can be unit-tested. */
object NfsPaths {
    /** Join a parent path and a child [name] into a normalized absolute export path. */
    fun join(parent: String, name: String): String {
        val base = parent.trimEnd('/')
        return if (base.isEmpty()) "/$name" else "$base/$name"
    }

    /** The parent directory of [path] (the export root "/" for a top-level entry). */
    fun parentOf(path: String): String {
        val trimmed = path.trimEnd('/')
        val slash = trimmed.lastIndexOf('/')
        return if (slash <= 0) "/" else trimmed.substring(0, slash)
    }

    /** The final path segment (file or directory name) of [path]. */
    fun nameOf(path: String): String = path.trimEnd('/').substringAfterLast('/')
}
