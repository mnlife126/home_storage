package com.mnlife.homestorage.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Foreground [MediaSessionService] that owns the [ExoPlayer]. Hosting playback in a service (rather
 * than in [PlayerActivity]) is what lets audio keep playing in the background and surfaces a media
 * notification / lock-screen controls; Media3 manages the foreground state automatically while the
 * player is playing.
 *
 * The player is driven by a [MediaController] connected from [PlayerActivity]; each media item
 * carries its [PlaybackRequest] in the request metadata so [BackendDataSourceFactory] can open the
 * right backend (HTTP+auth / content Uri / NFS).
 */
@UnstableApi
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val dataSourceFactory = BackendDataSourceFactory(this)
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(playerActivityPendingIntent())
            .setCallback(MediaItemResolvingCallback(dataSourceFactory))
            .build()
    }

    /**
     * The [PendingIntent] used as the media notification's / lock-screen's content intent, so tapping
     * the playback notification reopens the app's in-app player ([PlayerActivity]). It launches the
     * activity in "reattach" mode (no playlist extras): [PlayerActivity] mirrors whatever this session
     * is currently playing rather than starting a new playlist. `SINGLE_TOP` reuses an existing player
     * instance instead of stacking a new one.
     */
    private fun playerActivityPendingIntent(): PendingIntent {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        // If the user swipes the app away while nothing is playing, tear the service down.
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    /**
     * When a [androidx.media3.session.MediaController] hands a [MediaItem] to this session across the
     * Binder, Media3 strips the item's `localConfiguration` (its URI); only [MediaItem.requestMetadata]
     * survives the trip. Without a URI, [DefaultMediaSourceFactory] cannot build a source and playback
     * silently fails. This callback rebuilds each item's URI from the [PlaybackRequest] carried in its
     * request metadata before the player receives it. It also registers each resolved
     * [PlaybackRequest] with [BackendDataSourceFactory.register] (on this application thread), keyed
     * by its playback Uri, so the data source factory can later pick the right backend for every
     * item in a playlist without touching the player off-thread.
     */
    private class MediaItemResolvingCallback(
        private val dataSourceFactory: BackendDataSourceFactory,
    ) : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val resolved = mediaItems.mapTo(ArrayList(mediaItems.size)) { item ->
                val request = PlaybackRequest.fromBundle(item.requestMetadata.extras)
                if (request != null) {
                    dataSourceFactory.register(request)
                }
                if (item.localConfiguration != null) {
                    item
                } else {
                    request?.toMediaItem() ?: item
                }
            }
            return Futures.immediateFuture(resolved)
        }
    }
}
