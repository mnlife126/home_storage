package com.mnlife.homestorage.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.mnlife.homestorage.data.storage.nfs.Nfs3Client
import com.mnlife.homestorage.data.storage.nfs.RpcAuth

/**
 * A Media3 [DataSource] that streams an NFSv3 file through the app's [Nfs3Client]. NFS files have
 * no HTTP URL, so the standard OkHttp data source cannot be used; instead this reads arbitrary byte
 * ranges via the NFS READ procedure, which also gives ExoPlayer the seek support it needs.
 */
@UnstableApi
class NfsDataSource(
    private val host: String,
    private val export: String,
    private val path: String,
    private val auth: RpcAuth,
) : BaseDataSource(/* isNetwork = */ true) {

    private var client: Nfs3Client? = null
    private var handle: ByteArray? = null
    private var uri: Uri? = null
    private var position: Long = 0
    private var bytesRemaining: Long = 0
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        uri = dataSpec.uri
        val c = Nfs3Client(host, export, auth).also { it.connect() }
        client = c
        val h = c.lookupPath(path)
        handle = h
        val size = runCatching { c.getAttr(h).size }.getOrDefault(-1L)
        position = dataSpec.position
        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            size >= 0 -> (size - position).coerceAtLeast(0)
            else -> C.LENGTH_UNSET.toLong()
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val c = client ?: return C.RESULT_END_OF_INPUT
        val h = handle ?: return C.RESULT_END_OF_INPUT

        val cap = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(length.toLong(), bytesRemaining).toInt()
        }
        val want = minOf(cap, Nfs3Client.IO_CHUNK)
        val (data, _) = c.read(h, position, want)
        if (data.isEmpty()) return C.RESULT_END_OF_INPUT

        System.arraycopy(data, 0, buffer, offset, data.size)
        position += data.size
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= data.size
        bytesTransferred(data.size)
        return data.size
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        handle = null
        runCatching { client?.close() }
        client = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}

/** [DataSource.Factory] that creates [NfsDataSource]s for a single NFS file. */
@UnstableApi
class NfsDataSourceFactory(
    private val host: String,
    private val export: String,
    private val path: String,
    private val auth: RpcAuth,
) : DataSource.Factory {
    override fun createDataSource(): DataSource = NfsDataSource(host, export, path, auth)
}
