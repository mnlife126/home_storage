package com.mnlife.homestorage.player

import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.mnlife.homestorage.data.storage.nfs.RpcAuth
import com.mnlife.homestorage.ui.theme.HomeStorageTheme
import okhttp3.OkHttpClient

/**
 * Built-in video/audio player (replaces the need for an external player such as Just Player).
 *
 * Plays media streamed from any storage backend. The kind of Media3 data source is chosen from the
 * `EXTRA_SOURCE_TYPE` extra: HTTP with an optional `Authorization` header (WebDAV), the platform
 * data source for a `content://` URI (local files), or the app's [NfsDataSource] (NFS).
 *
 * Audio files get a dedicated, polished "Now Playing" UI ([NowPlayingScreen]); video keeps the
 * standard full-screen [PlayerView].
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val isAudio = intent.getBooleanExtra(EXTRA_IS_AUDIO, false)

        val playbackUri = resolveUri()
        if (playbackUri == null) {
            finish()
            return
        }
        val factory = resolveDataSourceFactory()

        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            .build()
            .also { player = it }

        val mediaItem = MediaItem.Builder()
            .setUri(playbackUri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.playWhenReady = true
        exoPlayer.prepare()

        if (isAudio) {
            setContent {
                HomeStorageTheme {
                    NowPlayingScreen(
                        player = exoPlayer,
                        fallbackTitle = title,
                        onBack = { finish() },
                    )
                }
            }
        } else {
            setContent {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        PlayerView(context).apply {
                            keepScreenOn = true
                            this.player = exoPlayer
                        }
                    },
                )
            }
        }
    }

    /** The URI handed to the [MediaItem]; for NFS it is only an identifier the data source ignores. */
    private fun resolveUri(): Uri? = when (intent.getStringExtra(EXTRA_SOURCE_TYPE)) {
        SOURCE_HTTP, SOURCE_URI -> intent.getStringExtra(EXTRA_URL)?.let { Uri.parse(it) }
        SOURCE_NFS -> {
            val host = intent.getStringExtra(EXTRA_NFS_HOST)
            val path = intent.getStringExtra(EXTRA_NFS_PATH)
            if (host != null && path != null) Uri.parse("nfs://$host$path") else null
        }
        else -> null
    }

    private fun resolveDataSourceFactory(): DataSource.Factory =
        when (intent.getStringExtra(EXTRA_SOURCE_TYPE)) {
            SOURCE_HTTP -> {
                val httpFactory = OkHttpDataSource.Factory(OkHttpClient())
                intent.getStringExtra(EXTRA_AUTH_HEADER)?.let { header ->
                    httpFactory.setDefaultRequestProperties(mapOf("Authorization" to header))
                }
                httpFactory
            }
            SOURCE_NFS -> NfsDataSourceFactory(
                host = intent.getStringExtra(EXTRA_NFS_HOST).orEmpty(),
                export = intent.getStringExtra(EXTRA_NFS_EXPORT).orEmpty(),
                path = intent.getStringExtra(EXTRA_NFS_PATH).orEmpty(),
                auth = RpcAuth(
                    uid = intent.getIntExtra(EXTRA_NFS_UID, 0),
                    gid = intent.getIntExtra(EXTRA_NFS_GID, 0),
                ),
            )
            // SOURCE_URI and any fallback: the platform data source handles content:// and file://.
            else -> DefaultDataSource.Factory(this)
        }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        player?.release()
        player = null
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_IS_AUDIO = "extra_is_audio"
        const val EXTRA_SOURCE_TYPE = "extra_source_type"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_AUTH_HEADER = "extra_auth_header"
        const val EXTRA_NFS_HOST = "extra_nfs_host"
        const val EXTRA_NFS_EXPORT = "extra_nfs_export"
        const val EXTRA_NFS_PATH = "extra_nfs_path"
        const val EXTRA_NFS_UID = "extra_nfs_uid"
        const val EXTRA_NFS_GID = "extra_nfs_gid"

        const val SOURCE_HTTP = "http"
        const val SOURCE_URI = "uri"
        const val SOURCE_NFS = "nfs"
    }
}
