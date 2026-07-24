package com.mnlife.homestorage.player

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.mnlife.homestorage.data.storage.nfs.RpcAuth
import okhttp3.OkHttpClient

/**
 * A single [DataSource.Factory] that can serve any of the app's storage backends. The concrete
 * data source is chosen, at the moment ExoPlayer opens the stream, from the [PlaybackRequest]
 * carried in the current [androidx.media3.common.MediaItem]'s request metadata:
 *  - [PlaybackRequest.SOURCE_HTTP]: OkHttp with an optional `Authorization` header (WebDAV).
 *  - [PlaybackRequest.SOURCE_NFS]: the app's [NfsDataSource].
 *  - anything else (`content://` / `file://`): the platform [DefaultDataSource].
 *
 * The current request is read from [currentRequest], which [PlaybackService] sets on the
 * application thread while resolving media items. [createDataSource] runs on ExoPlayer's playback
 * thread, so it must not touch the [androidx.media3.common.Player] directly (that would throw a
 * "wrong thread" error and silently fail every stream) — hence the [Volatile] hand-off instead.
 */
@UnstableApi
class BackendDataSourceFactory(context: Context) : DataSource.Factory {

    private val appContext = context.applicationContext
    private val defaultFactory = DefaultDataSource.Factory(appContext)
    private val httpClient by lazy { OkHttpClient() }

    /** The request for the item currently being prepared; set on the app thread, read on the
     * playback thread. */
    @Volatile
    var currentRequest: PlaybackRequest? = null

    override fun createDataSource(): DataSource {
        val request = currentRequest
        return when (request?.sourceType) {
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
    }
}
