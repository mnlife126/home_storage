package com.mnlife.homestorage.player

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
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.mnlife.homestorage.ui.theme.HomeStorageTheme
import okhttp3.Credentials
import okhttp3.OkHttpClient

/**
 * Built-in video/audio player (replaces the need for an external player such as Just Player).
 *
 * Plays media streamed straight from WebDAV. Because the media lives behind HTTP basic-auth, the
 * credentials are attached as an `Authorization` request header on every request instead of being
 * embedded in the URL, so they never leak into logs or the media notification.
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

        val url = intent.getStringExtra(EXTRA_URL)
        if (url.isNullOrBlank()) {
            finish()
            return
        }
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val username = intent.getStringExtra(EXTRA_USERNAME).orEmpty()
        val password = intent.getStringExtra(EXTRA_PASSWORD).orEmpty()
        val isAudio = intent.getBooleanExtra(EXTRA_IS_AUDIO, false)

        val httpFactory = OkHttpDataSource.Factory(OkHttpClient())
        if (username.isNotEmpty()) {
            httpFactory.setDefaultRequestProperties(
                mapOf("Authorization" to Credentials.basic(username, password))
            )
        }

        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
            .also { player = it }

        val mediaItem = MediaItem.Builder()
            .setUri(url)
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
        const val EXTRA_URL = "extra_url"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_USERNAME = "extra_username"
        const val EXTRA_PASSWORD = "extra_password"
        const val EXTRA_IS_AUDIO = "extra_is_audio"
    }
}
