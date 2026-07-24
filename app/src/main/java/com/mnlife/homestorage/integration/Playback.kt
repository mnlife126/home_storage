package com.mnlife.homestorage.integration

import android.content.Context
import android.content.Intent
import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.StorageFile
import com.mnlife.homestorage.data.storage.PlaybackSource
import com.mnlife.homestorage.data.storage.StorageProviders
import com.mnlife.homestorage.player.PlaybackRequest
import com.mnlife.homestorage.player.PlayerActivity
import com.mnlife.homestorage.util.FileTypes

/**
 * Plays media with the app's own built-in player ([PlayerActivity]), so no external player such as
 * Just Player needs to be installed. The [PlaybackSource] for the file (resolved from the account's
 * storage backend) is turned into a backend-neutral [PlaybackRequest] and passed to the player,
 * which streams it through a background service. Credentials are never embedded in the media URL.
 */
object Playback {

    /**
     * Play [file] from [account] inside the app.
     *
     * @param folderPath the backend path of the folder [file] lives in, used to locate a sibling
     *   `.lrc` lyrics file (optional).
     * @return true if the player was launched.
     */
    fun play(
        context: Context,
        account: Account,
        file: StorageFile,
        folderPath: String? = null,
    ): Boolean {
        val source = StorageProviders.create(context, account).playbackSource(file)
        val isAudio = FileTypes.kindOf(file) == FileTypes.Kind.AUDIO
        val request = when (source) {
            is PlaybackSource.Http -> PlaybackRequest(
                sourceType = PlaybackRequest.SOURCE_HTTP,
                title = file.name,
                isAudio = isAudio,
                url = source.url,
                authHeader = source.authHeader,
            )

            is PlaybackSource.ContentUri -> PlaybackRequest(
                sourceType = PlaybackRequest.SOURCE_URI,
                title = file.name,
                isAudio = isAudio,
                url = source.uri,
            )

            is PlaybackSource.Nfs -> PlaybackRequest(
                sourceType = PlaybackRequest.SOURCE_NFS,
                title = file.name,
                isAudio = isAudio,
                nfsHost = source.host,
                nfsExport = source.export,
                nfsPath = source.path,
                uid = source.uid,
                gid = source.gid,
            )
        }

        val intent = PlaybackRequest.intentFor(context, PlayerActivity::class.java, request).apply {
            putExtra(PlayerActivity.EXTRA_ACCOUNT_ID, account.id)
            putExtra(PlayerActivity.EXTRA_FOLDER_PATH, folderPath)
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
