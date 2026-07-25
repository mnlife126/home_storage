package com.mnlife.homestorage.transfer

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.mnlife.homestorage.data.StorageFile
import com.mnlife.homestorage.data.storage.StorageProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TransferDirection { DOWNLOAD, UPLOAD }

enum class TransferState { RUNNING, SUCCESS, FAILED, CANCELED }

/** A single in-flight or finished file transfer, surfaced to the UI. */
data class Transfer(
    val id: Long,
    val name: String,
    val direction: TransferDirection,
    val state: TransferState = TransferState.RUNNING,
    val bytes: Long = 0,
    val total: Long = -1,
    val error: String? = null,
) {
    /** Completion fraction in 0..1, or null when the total size is unknown. */
    val fraction: Float?
        get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else null
}

/**
 * Performs file transfers entirely inside the app (replacing the need for an external sync app such
 * as Round Sync): download files/folders to the device's Downloads and upload local files to the
 * active storage backend. Transfers go through a backend-neutral [StorageProvider], so they work
 * for WebDAV, local and NFS accounts alike. Progress is exposed as an observable [StateFlow].
 */
object TransferManager {

    private const val DOWNLOAD_SUBDIR = "HomeStorage"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val counter = AtomicLong(0)

    /** Running jobs by transfer id, so a transfer can be cancelled from the UI. */
    private val jobs = ConcurrentHashMap<Long, Job>()

    private val _transfers = MutableStateFlow<List<Transfer>>(emptyList())
    val transfers: StateFlow<List<Transfer>> = _transfers.asStateFlow()

    /** Download a single [file] into Downloads/HomeStorage. */
    fun downloadFile(context: Context, provider: StorageProvider, file: StorageFile) {
        val appContext = context.applicationContext
        val id = start(file.name, TransferDirection.DOWNLOAD)
        launchTracked(id) {
            try {
                saveDownload(appContext, DOWNLOAD_SUBDIR, file.name) { out ->
                    provider.download(file.path, out) { c, t ->
                        patch(id) { it.copy(bytes = c, total = t) }
                    }
                }
                patch(id) { it.copy(state = TransferState.SUCCESS) }
            } catch (e: CancellationException) {
                patch(id) { it.copy(state = TransferState.CANCELED) }
                throw e
            } catch (e: Exception) {
                patch(id) { it.copy(state = TransferState.FAILED, error = e.message) }
            }
        }
    }

    /** Recursively download the folder at [folderPath] into Downloads/HomeStorage/[folderName]. */
    fun downloadFolder(
        context: Context,
        provider: StorageProvider,
        folderPath: String,
        folderName: String,
    ) {
        val appContext = context.applicationContext
        val id = start(folderName, TransferDirection.DOWNLOAD)
        launchTracked(id) {
            try {
                walkAndDownload(appContext, provider, folderPath, "$DOWNLOAD_SUBDIR/$folderName", id)
                patch(id) { it.copy(state = TransferState.SUCCESS, name = folderName) }
            } catch (e: CancellationException) {
                patch(id) { it.copy(state = TransferState.CANCELED, name = folderName) }
                throw e
            } catch (e: Exception) {
                patch(id) { it.copy(state = TransferState.FAILED, error = e.message) }
            }
        }
    }

    private suspend fun walkAndDownload(
        context: Context,
        provider: StorageProvider,
        path: String,
        relativeDir: String,
        id: Long,
    ) {
        val entries = provider.list(path)
        for (entry in entries) {
            if (entry.isDirectory) {
                walkAndDownload(context, provider, entry.path, "$relativeDir/${entry.name}", id)
            } else {
                patch(id) { it.copy(name = entry.name) }
                saveDownload(context, relativeDir, entry.name) { out ->
                    provider.download(entry.path, out) { c, t ->
                        patch(id) { it.copy(bytes = c, total = t) }
                    }
                }
            }
        }
    }

    /** Upload the content at [localUri] into the collection [targetFolderPath]. */
    fun uploadFile(
        context: Context,
        provider: StorageProvider,
        targetFolderPath: String,
        localUri: Uri,
    ) {
        val appContext = context.applicationContext
        val name = displayName(appContext, localUri) ?: "upload"
        val id = start(name, TransferDirection.UPLOAD)
        launchTracked(id) {
            var tempFile: File? = null
            try {
                val resolver = appContext.contentResolver
                val mime = resolver.getType(localUri)

                var size = fileSize(appContext, localUri)
                val streamProvider: () -> java.io.InputStream
                if (size < 0) {
                    // The content provider didn't report a size. Buffer to a temp file so backends
                    // that need a definite length (e.g. WebDAV servers rejecting chunked uploads)
                    // can still send Content-Length.
                    val temp = File.createTempFile("upload", null, appContext.cacheDir)
                    (resolver.openInputStream(localUri)
                        ?: throw IOException("Cannot open selected file")).use { input ->
                        FileOutputStream(temp).use { input.copyTo(it) }
                    }
                    tempFile = temp
                    size = temp.length()
                    streamProvider = { FileInputStream(temp) }
                } else {
                    streamProvider = {
                        resolver.openInputStream(localUri)
                            ?: throw IOException("Cannot open selected file")
                    }
                }

                provider.upload(targetFolderPath, name, mime, size, streamProvider)
                patch(id) { it.copy(state = TransferState.SUCCESS) }
            } catch (e: CancellationException) {
                patch(id) { it.copy(state = TransferState.CANCELED) }
                throw e
            } catch (e: Exception) {
                patch(id) { it.copy(state = TransferState.FAILED, error = e.message) }
            } finally {
                tempFile?.delete()
            }
        }
    }

    /** Cancel an in-progress transfer. Finished transfers are ignored. */
    fun cancel(id: Long) {
        jobs[id]?.cancel()
    }

    /** Remove finished (succeeded, failed or cancelled) transfers from the list. */
    fun clearFinished() {
        _transfers.update { list -> list.filter { it.state == TransferState.RUNNING } }
    }

    private fun start(name: String, direction: TransferDirection): Long {
        val id = counter.incrementAndGet()
        _transfers.update { it + Transfer(id, name, direction) }
        return id
    }

    /** Launch [block] on the transfer scope, tracking its [Job] so it can be cancelled by [id]. */
    private fun launchTracked(id: Long, block: suspend CoroutineScope.() -> Unit) {
        val job = scope.launch(block = block)
        jobs[id] = job
        job.invokeOnCompletion { jobs.remove(id) }
    }

    private fun patch(id: Long, transform: (Transfer) -> Transfer) {
        _transfers.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    /**
     * Open an output destination under the shared Downloads directory and invoke [write] with its
     * stream. On API 29+ this uses MediaStore (no storage permission required); on older versions
     * it falls back to the app-specific external Downloads directory.
     */
    private suspend fun saveDownload(
        context: Context,
        relativeDir: String,
        name: String,
        write: suspend (OutputStream) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val relPath = "${Environment.DIRECTORY_DOWNLOADS}/$relativeDir"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Cannot create download entry")
            try {
                (resolver.openOutputStream(uri) ?: throw IOException("Cannot open output"))
                    .use { write(it) }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                relativeDir,
            )
            if (!dir.exists()) {
                dir.mkdirs()
            }
            if (!dir.isDirectory) {
                throw IOException("Cannot create directory ${dir.path}")
            }
            FileOutputStream(File(dir, name)).use { write(it) }
        }
    }

    private fun displayName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun fileSize(context: Context, uri: Uri): Long {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) return cursor.getLong(idx)
                }
            }
        return -1L
    }
}
