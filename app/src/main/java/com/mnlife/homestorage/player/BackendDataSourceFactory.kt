package com.mnlife.homestorage.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.mnlife.homestorage.data.storage.nfs.RpcAuth
import java.util.concurrent.ConcurrentHashMap
import okhttp3.OkHttpClient

/**
 * A single [DataSource.Factory] that can serve any of the app's storage backends. The concrete
 * data source is chosen, at the moment ExoPlayer opens the stream, from the [PlaybackRequest]
 * registered for the [android.net.Uri] being opened:
 *  - [PlaybackRequest.SOURCE_HTTP]: OkHttp with an optional `Authorization` header (WebDAV).
 *  - [PlaybackRequest.SOURCE_NFS]: the app's [NfsDataSource].
 *  - anything else (`content://` / `file://`): the platform [DefaultDataSource].
 *
 * Requests are keyed by their playback [android.net.Uri] (via [register]) so that a whole playlist
 * can be resolved item-by-item: ExoPlayer may open (and pre-buffer) several items, each with its
 * own backend, so a single shared "current request" is not enough. Resolution happens per stream in
 * [ResolvingDataSource.open], which runs on ExoPlayer's playback thread and therefore never touches
 * the [androidx.media3.common.Player] directly.
 */
@UnstableApi
class BackendDataSourceFactory(context: Context) : DataSource.Factory {

    private val appContext = context.applicationContext
    private val defaultFactory = DefaultDataSource.Factory(appContext)
    private val httpClient by lazy { OkHttpClient() }

    /** Playback requests keyed by their playback Uri; written on the app thread, read on the
     * playback thread. */
    private val requests = ConcurrentHashMap<String, PlaybackRequest>()

    /** Remember how to open [request]'s stream, keyed by its playback Uri. */
    fun register(request: PlaybackRequest) {
        request.playbackUri()?.let { requests[it.toString()] = request }
    }

    override fun createDataSource(): DataSource = ResolvingDataSource()

    private fun createDelegate(request: PlaybackRequest?): DataSource = when (request?.sourceType) {
        PlaybackRequest.SOURCE_HTTP -> {
            val factory = OkHttpDataSource.Factory(httpClient)
            request.authHeader?.let {
                factory.setDefaultRequestProperties(mapOf("Authorization" to it))
            }
            factory.createDataSource()
        }

        PlaybackRequest.SOURCE_NFS -> NfsDataSource(
            host = request.nfsHost.orEmpty(),
            export = request.nfsExport.orEmpty(),
            path = request.nfsPath.orEmpty(),
            auth = RpcAuth(uid = request.uid, gid = request.gid),
        )

        else -> defaultFactory.createDataSource()
    }

    /**
     * A [DataSource] that defers picking a backend until [open], when the target [android.net.Uri]
     * is known, so each item in a playlist streams from the right backend.
     */
    private inner class ResolvingDataSource : DataSource {
        private val transferListeners = mutableListOf<TransferListener>()
        private var delegate: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            transferListeners.add(transferListener)
            delegate?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val request = requests[dataSpec.uri.toString()]
            val d = createDelegate(request)
            transferListeners.forEach { d.addTransferListener(it) }
            delegate = d
            return d.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            delegate?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

        override fun getUri(): Uri? = delegate?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            delegate?.responseHeaders ?: emptyMap()

        override fun close() {
            try {
                delegate?.close()
            } finally {
                delegate = null
            }
        }
    }
}
