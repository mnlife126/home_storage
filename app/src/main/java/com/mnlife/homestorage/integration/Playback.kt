package com.mnlife.homestorage.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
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
     * @param siblings the files shown in the same folder; the playable ones (audio/video) become a
     *   playlist so playback can advance through and loop over the whole directory. When omitted or
     *   empty, only [file] is played.
     * @return true if the player was launched.
     */
    fun play(
        context: Context,
        account: Account,
        file: StorageFile,
        folderPath: String? = null,
        siblings: List<StorageFile> = emptyList(),
    ): Boolean {
        val provider = StorageProviders.create(context, account)

        // Playlist = every playable file in the folder, keeping the displayed order; fall back to
        // just the tapped file when no sibling list is provided.
        val playable = siblings.filter { FileTypes.isPlayable(it) }
        val playlistFiles = if (playable.any { it.path == file.path }) playable else listOf(file)
        val startIndex = playlistFiles.indexOfFirst { it.path == file.path }.coerceAtLeast(0)

        val requests = playlistFiles.map { requestFor(provider, it) }

        val intent = PlaybackRequest
            .intentForPlaylist(context, PlayerActivity::class.java, requests, startIndex)
            .apply {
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

    /**
     * Play [file] from [account] with an external app of the user's choice, handing the media over
     * through an `ACTION_VIEW` chooser. This lets a dedicated player handle formats or features the
     * built-in player does not. Returns false when no external URI is available (e.g. NFS) or no app
     * accepted the intent.
     */
    fun playExternal(context: Context, account: Account, file: StorageFile): Boolean {
        val provider = StorageProviders.create(context, account)
        return openExternal(context, provider, file)
    }

    /**
     * Open [file] (resolved through [provider]) with an external app of the user's choice via an
     * `ACTION_VIEW` chooser. Works for any file type (media, photos, documents…). Returns false when
     * no external URI is available (e.g. NFS) or no app accepted the intent.
     */
    fun openExternal(
        context: Context,
        provider: com.mnlife.homestorage.data.storage.StorageProvider,
        file: StorageFile,
    ): Boolean {
        val uriString = provider.externalPlaybackUri(file) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(uriString), FileTypes.mimeType(file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, file.name).apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Turn a single [file] into a backend-neutral [PlaybackRequest]. */
    private fun requestFor(
        provider: com.mnlife.homestorage.data.storage.StorageProvider,
        file: StorageFile,
    ): PlaybackRequest {
        val source = provider.playbackSource(file)
        val isAudio = FileTypes.kindOf(file) == FileTypes.Kind.AUDIO
        return when (source) {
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
    }
}
