package com.mnlife.homestorage.player

import android.content.ComponentName
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.google.common.util.concurrent.ListenableFuture
import com.mnlife.homestorage.data.AccountStore
import com.mnlife.homestorage.data.storage.StorageProviders
import com.mnlife.homestorage.ui.theme.HomeStorageTheme
import kotlinx.coroutines.launch

/**
 * Built-in video/audio player (replaces the need for an external player such as Just Player).
 *
 * Playback itself runs in [PlaybackService]; this activity only connects a [MediaController] to
 * drive and mirror it, so audio keeps playing in the background and via the media notification.
 * Audio files get a dedicated, polished "Now Playing" UI ([NowPlayingScreen]) with lyrics, repeat,
 * speed and a sleep timer; video keeps the standard full-screen [PlayerView].
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)
    private var lyrics by mutableStateOf<List<LyricLine>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val request = PlaybackRequest.fromIntent(intent)
        if (request == null || request.toMediaItem() == null) {
            finish()
            return
        }

        if (!request.isAudio) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        setContent {
            HomeStorageTheme {
                val activeController = controller
                when {
                    activeController == null -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }

                    request.isAudio -> NowPlayingScreen(
                        player = activeController,
                        fallbackTitle = request.title,
                        lyrics = lyrics,
                        onBack = { finish() },
                    )

                    else -> AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            PlayerView(context).apply {
                                keepScreenOn = true
                                player = activeController
                            }
                        },
                    )
                }
            }
        }

        connectController(request)
        if (request.isAudio) loadLyrics(request)
    }

    private fun connectController(request: PlaybackRequest) {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val mediaController = future.get()
            request.toMediaItem()?.let { item ->
                mediaController.setMediaItem(item)
                mediaController.playWhenReady = true
                mediaController.prepare()
            }
            controller = mediaController
        }, ContextCompat.getMainExecutor(this))
    }

    private fun loadLyrics(request: PlaybackRequest) {
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID) ?: return
        val folderPath = intent.getStringExtra(EXTRA_FOLDER_PATH) ?: return
        val account = AccountStore.get(this).get(accountId) ?: return
        val provider = StorageProviders.create(this, account)
        lifecycleScope.launch {
            lyrics = LyricsLoader.load(provider, folderPath, request.title)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }

    companion object {
        const val EXTRA_ACCOUNT_ID = "extra_account_id"
        const val EXTRA_FOLDER_PATH = "extra_folder_path"
    }
}
