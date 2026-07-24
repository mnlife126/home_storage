package com.mnlife.homestorage.integration

import android.content.Context
import android.content.Intent
import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.StorageFile
import com.mnlife.homestorage.data.storage.PlaybackSource
import com.mnlife.homestorage.data.storage.StorageProviders
import com.mnlife.homestorage.player.PlayerActivity
import com.mnlife.homestorage.util.FileTypes

/**
 * Plays media with the app's own built-in player ([PlayerActivity]), so no external player such as
 * Just Player needs to be installed. The [PlaybackSource] for the file (resolved from the account's
 * storage backend) is serialized into intent extras; the player rebuilds the matching Media3 data
 * source. Credentials are never embedded in the media URL.
 */
object Playback {

    /**
     * Play [file] from [account] inside the app.
     *
     * @return true if the player was launched.
     */
    fun play(context: Context, account: Account, file: StorageFile): Boolean {
        val source = StorageProviders.create(context, account).playbackSource(file)
        val intent = Intent(context, PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_TITLE, file.name)
            putExtra(
                PlayerActivity.EXTRA_IS_AUDIO,
                FileTypes.kindOf(file) == FileTypes.Kind.AUDIO,
            )
            when (source) {
                is PlaybackSource.Http -> {
                    putExtra(PlayerActivity.EXTRA_SOURCE_TYPE, PlayerActivity.SOURCE_HTTP)
                    putExtra(PlayerActivity.EXTRA_URL, source.url)
                    putExtra(PlayerActivity.EXTRA_AUTH_HEADER, source.authHeader)
                }
                is PlaybackSource.ContentUri -> {
                    putExtra(PlayerActivity.EXTRA_SOURCE_TYPE, PlayerActivity.SOURCE_URI)
                    putExtra(PlayerActivity.EXTRA_URL, source.uri)
                }
                is PlaybackSource.Nfs -> {
                    putExtra(PlayerActivity.EXTRA_SOURCE_TYPE, PlayerActivity.SOURCE_NFS)
                    putExtra(PlayerActivity.EXTRA_NFS_HOST, source.host)
                    putExtra(PlayerActivity.EXTRA_NFS_EXPORT, source.export)
                    putExtra(PlayerActivity.EXTRA_NFS_PATH, source.path)
                    putExtra(PlayerActivity.EXTRA_NFS_UID, source.uid)
                    putExtra(PlayerActivity.EXTRA_NFS_GID, source.gid)
                }
            }
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
