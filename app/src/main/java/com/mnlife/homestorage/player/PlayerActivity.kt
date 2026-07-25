package com.mnlife.homestorage.player

import android.content.ComponentName
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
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
 *
 * The activity is handed the whole folder as a playlist (see [PlaybackRequest.listFromIntent]) and
 * loads it into the player with repeat-all looping, so playback advances through and loops over
 * every audio/video file in the current directory. A track picker (rendered by the UIs) lets the
 * user jump straight to any item.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)
    private var lyrics by mutableStateOf<List<LyricLine>>(emptyList())

    private var requests by mutableStateOf<List<PlaybackRequest>>(emptyList())
    private var startIndex = 0

    /**
     * True when the activity was opened without a playlist (e.g. by tapping the media notification).
     * In this mode we do not start a new playlist; we connect to the running session and mirror
     * whatever it is already playing, rebuilding [requests] from the controller's media items.
     */
    private var reattach = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val playlist = PlaybackRequest.listFromIntent(intent)
            ?: PlaybackRequest.fromIntent(intent)?.let { listOf(it) }
        requests = playlist?.filter { it.toMediaItem() != null }.orEmpty()
        reattach = requests.isEmpty()
        if (!reattach) {
            startIndex = PlaybackRequest.startIndexFromIntent(intent).coerceIn(0, requests.lastIndex)

            // Any video in the playlist wants the screen kept on while it is visible.
            if (requests.any { !it.isAudio }) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        setContent {
            HomeStorageTheme {
                val activeController = controller
                if (activeController == null || requests.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                    return@HomeStorageTheme
                }

                // Follow the currently-playing item so mixed audio/video playlists show the right
                // UI and the track picker highlights the active track.
                var currentIndex by remember {
                    mutableIntStateOf(activeController.currentMediaItemIndex.coerceAtLeast(0))
                }
                DisposableEffect(activeController) {
                    val listener = object : Player.Listener {
                        override fun onMediaItemTransition(
                            mediaItem: androidx.media3.common.MediaItem?,
                            reason: Int,
                        ) {
                            currentIndex =
                                activeController.currentMediaItemIndex.coerceAtLeast(0)
                        }
                    }
                    activeController.addListener(listener)
                    onDispose { activeController.removeListener(listener) }
                }

                val current = requests.getOrElse(currentIndex) { requests.first() }
                val titles = remember { requests.map { it.title } }

                if (current.isAudio) {
                    NowPlayingScreen(
                        player = activeController,
                        fallbackTitle = current.title,
                        lyrics = lyrics,
                        trackTitles = titles,
                        currentIndex = currentIndex,
                        onSelectTrack = { activeController.seekToTrack(it) },
                        onBack = { finish() },
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                PlayerView(context).apply {
                                    keepScreenOn = true
                                    player = activeController
                                }
                            },
                        )
                        if (titles.size > 1) {
                            TrackPickerButton(
                                trackTitles = titles,
                                currentIndex = currentIndex,
                                onSelectTrack = { activeController.seekToTrack(it) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp),
                            )
                        }
                    }
                }
            }
        }

        connectController()
    }

    private fun MediaController.seekToTrack(index: Int) {
        if (index in requests.indices) {
            seekTo(index, 0L)
            playWhenReady = true
        }
    }

    private fun connectController() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val mediaController = future.get()
            if (reattach) {
                // Opened from the notification: adopt whatever the session is already playing.
                val rebuilt = (0 until mediaController.mediaItemCount).mapNotNull { i ->
                    PlaybackRequest.fromBundle(
                        mediaController.getMediaItemAt(i).requestMetadata.extras,
                    )
                }
                if (rebuilt.isEmpty()) {
                    finish()
                    return@addListener
                }
                requests = rebuilt
                if (rebuilt.any { !it.isAudio }) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            } else {
                val items = requests.mapNotNull { it.toMediaItem() }
                if (items.isNotEmpty()) {
                    mediaController.setMediaItems(items, startIndex, 0L)
                    // Loop over the whole directory by default; the user can still toggle the mode.
                    mediaController.repeatMode = Player.REPEAT_MODE_ALL
                    mediaController.playWhenReady = true
                    mediaController.prepare()
                }
            }
            controller = mediaController
            loadLyricsFor(mediaController.currentMediaItemIndex.coerceAtLeast(0))
            mediaController.addListener(object : Player.Listener {
                override fun onMediaItemTransition(
                    mediaItem: androidx.media3.common.MediaItem?,
                    reason: Int,
                ) {
                    loadLyricsFor(mediaController.currentMediaItemIndex.coerceAtLeast(0))
                }
            })
        }, ContextCompat.getMainExecutor(this))
    }

    /** Load the sibling `.lrc` lyrics for the item at [index], if it is audio. */
    private fun loadLyricsFor(index: Int) {
        val request = requests.getOrNull(index)
        if (request == null || !request.isAudio) {
            lyrics = emptyList()
            return
        }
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
