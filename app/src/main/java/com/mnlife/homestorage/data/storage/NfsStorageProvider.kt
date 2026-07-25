package com.mnlife.homestorage.data.storage

import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.StorageFile
import com.mnlife.homestorage.data.storage.nfs.Nfs3Client
import com.mnlife.homestorage.data.storage.nfs.RpcAuth
import com.mnlife.homestorage.data.storage.nfs.RpcException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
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
            connected ?: try {
                Nfs3Client(account.host, account.exportPath, auth)
                    .also { it.connect() }
                    .also { connected = it }
            } catch (e: RpcException) {
                // RpcException already contains detailed debug info
                throw IOException("NFS connection failed: ${e.message}", e)
            } catch (e: Exception) {
                throw IOException(
                    "NFS connection error for ${account.host}:${account.exportPath} " +
                    "(uid=${account.uid}, gid=${account.gid}): ${e.message}",
                    e
                )
            }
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
            ensureActive()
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

    override suspend fun delete(file: StorageFile, parentFolderPath: String) =
        withContext(Dispatchers.IO) {
            val c = client()
            deleteRecursively(c, parentFolderPath, file.name, file.isDirectory)
        }

    private fun deleteRecursively(
        c: Nfs3Client,
        parentPath: String,
        name: String,
        isDirectory: Boolean,
    ) {
        val parentHandle = c.lookupPath(parentPath)
        if (isDirectory) {
            val path = NfsPaths.join(parentPath, name)
            val dirHandle = c.lookupPath(path)
            for (entry in c.readDirPlus(dirHandle)) {
                val entryIsDir = entry.attr?.isDirectory
                    ?: runCatching { c.getAttr(entry.handle).isDirectory }.getOrDefault(false)
                deleteRecursively(c, path, entry.name, entryIsDir)
            }
            c.removeDir(parentHandle, name)
        } else {
            c.remove(parentHandle, name)
        }
    }

    override suspend fun rename(
        file: StorageFile,
        parentFolderPath: String,
        newName: String,
    ): StorageFile = withContext(Dispatchers.IO) {
        val c = client()
        val dirHandle = c.lookupPath(parentFolderPath)
        c.rename(dirHandle, file.name, dirHandle, newName)
        file.copy(path = NfsPaths.join(parentFolderPath, newName), name = newName)
    }

    override suspend fun move(
        file: StorageFile,
        fromFolderPath: String,
        toFolderPath: String,
    ): StorageFile = withContext(Dispatchers.IO) {
        val c = client()
        val fromHandle = c.lookupPath(fromFolderPath)
        val toHandle = c.lookupPath(toFolderPath)
        c.rename(fromHandle, file.name, toHandle, file.name)
        file.copy(path = NfsPaths.join(toFolderPath, file.name))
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

    // NFS URIs are not understood by generic external players, so external playback is unsupported.
    override fun externalPlaybackUri(file: StorageFile): String? = null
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
