package com.mnlife.homestorage.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.StorageFile
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * [StorageProvider] backed by on-device storage picked through the Storage Access Framework.
 *
 * The account's [Account.baseUrl] holds the persisted tree URI (from `ACTION_OPEN_DOCUMENT_TREE`).
 * Paths are SAF *document ids*; the tree URI is combined with a document id to build the concrete
 * `content://` document URI for each operation.
 */
class LocalStorageProvider(
    context: Context,
    treeUriString: String,
    private val label: String,
) : StorageProvider {

    private val appContext = context.applicationContext
    private val resolver get() = appContext.contentResolver
    private val treeUri: Uri = Uri.parse(treeUriString)
    private val rootDocId: String = DocumentsContract.getTreeDocumentId(treeUri)

    override fun root(): StorageFile = StorageFile(
        path = rootDocId,
        name = label.ifBlank { LocalPaths.displayNameFromDocId(rootDocId) },
        isDirectory = true,
    )

    override suspend fun list(path: String): List<StorageFile> = withContext(Dispatchers.IO) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, path)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val out = mutableListOf<StorageFile>()
        resolver.query(childrenUri, projection, null, null, null)?.use { c ->
            val idIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
            val modIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (c.moveToNext()) {
                val docId = c.getString(idIdx)
                val mime = if (c.isNull(mimeIdx)) null else c.getString(mimeIdx)
                val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                val name = c.getString(nameIdx)?.takeIf { it.isNotBlank() }
                    ?: LocalPaths.displayNameFromDocId(docId)
                val size = if (c.isNull(sizeIdx)) null else c.getLong(sizeIdx)
                val modified = if (c.isNull(modIdx)) null else c.getLong(modIdx).takeIf { it > 0 }
                out += StorageFile(
                    path = docId,
                    name = name,
                    isDirectory = isDir,
                    size = if (isDir) null else size,
                    lastModifiedEpochMillis = modified,
                    contentType = mime?.takeIf { !isDir },
                )
            }
        }
        out
    }

    override suspend fun download(
        path: String,
        output: OutputStream,
        onProgress: (copied: Long, total: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, path)
        val total = sizeOf(uri)
        (resolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")).use { input ->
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

    override suspend fun upload(
        folderPath: String,
        name: String,
        contentType: String?,
        size: Long,
        input: () -> InputStream,
    ) = withContext(Dispatchers.IO) {
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, folderPath)
        val created = DocumentsContract.createDocument(
            resolver,
            parentUri,
            contentType ?: "application/octet-stream",
            name,
        ) ?: throw IOException("Cannot create $name")
        (resolver.openOutputStream(created) ?: throw IOException("Cannot open $created")).use { out ->
            input().use { it.copyTo(out) }
            out.flush()
        }
    }

    override suspend fun makeDirectory(folderPath: String, name: String): StorageFile =
        withContext(Dispatchers.IO) {
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, folderPath)
            val created = DocumentsContract.createDocument(
                resolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name,
            ) ?: throw IOException("Cannot create folder $name")
            StorageFile(
                path = DocumentsContract.getDocumentId(created),
                name = name,
                isDirectory = true,
            )
        }

    override suspend fun delete(file: StorageFile, parentFolderPath: String) =
        withContext(Dispatchers.IO) {
            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, file.path)
            if (!DocumentsContract.deleteDocument(resolver, uri)) {
                throw IOException("Cannot delete ${file.name}")
            }
            Unit
        }

    override suspend fun rename(
        file: StorageFile,
        parentFolderPath: String,
        newName: String,
    ): StorageFile = withContext(Dispatchers.IO) {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, file.path)
        val newUri = DocumentsContract.renameDocument(resolver, uri, newName)
            ?: throw IOException("Cannot rename ${file.name}")
        file.copy(path = DocumentsContract.getDocumentId(newUri), name = newName)
    }

    override suspend fun move(
        file: StorageFile,
        fromFolderPath: String,
        toFolderPath: String,
    ): StorageFile = withContext(Dispatchers.IO) {
        val sourceUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, file.path)
        val sourceParentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, fromFolderPath)
        val targetParentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, toFolderPath)
        val movedUri = DocumentsContract.moveDocument(
            resolver,
            sourceUri,
            sourceParentUri,
            targetParentUri,
        ) ?: throw IOException("Cannot move ${file.name}")
        file.copy(path = DocumentsContract.getDocumentId(movedUri))
    }

    override suspend fun writeFile(path: String, contentType: String?, bytes: ByteArray) =
        withContext(Dispatchers.IO) {
            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, path)
            // "wt" truncates existing content before writing.
            (resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open $uri")).use {
                it.write(bytes)
                it.flush()
            }
        }

    override fun playbackSource(file: StorageFile): PlaybackSource {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, file.path)
        return PlaybackSource.ContentUri(uri.toString())
    }

    override fun externalPlaybackUri(file: StorageFile): String? =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, file.path).toString()

    private fun sizeOf(uri: Uri): Long {
        resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null, null)
            ?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) return c.getLong(0)
            }
        return -1L
    }
}

/** Pure helpers for SAF document ids, kept Android-free so they can be unit-tested on the JVM. */
object LocalPaths {
    /**
     * Derive a human display name from a SAF document id such as `primary:Music/Albums` or
     * `1B0C-0E1D:DCIM`, taking the last path segment after `/` and any `:` volume prefix.
     */
    fun displayNameFromDocId(docId: String): String {
        val lastSegment = docId.substringAfterLast('/')
        val afterColon = lastSegment.substringAfterLast(':')
        return afterColon.ifBlank { lastSegment.ifBlank { docId } }
    }
}
