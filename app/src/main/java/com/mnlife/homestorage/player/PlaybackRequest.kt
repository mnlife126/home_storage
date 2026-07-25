package com.mnlife.homestorage.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

/**
 * Everything needed to start playback of a single media item, independent of the storage backend.
 * Travels from the browser to [PlayerActivity] as [Intent] extras, and from the activity to
 * [PlaybackService] embedded in the [MediaItem]'s request metadata (which, unlike a plain tag, is
 * marshalled across the service Binder).
 */
data class PlaybackRequest(
    val sourceType: String,
    val title: String,
    val isAudio: Boolean,
    val url: String? = null,
    val authHeader: String? = null,
    val nfsHost: String? = null,
    val nfsExport: String? = null,
    val nfsPath: String? = null,
    val uid: Int = 0,
    val gid: Int = 0,
) {
    fun writeTo(intent: Intent): Intent = intent.apply { putExtras(toBundle()) }

    fun toBundle(): Bundle = Bundle().apply {
        putString(KEY_SOURCE_TYPE, sourceType)
        putString(KEY_TITLE, title)
        putBoolean(KEY_IS_AUDIO, isAudio)
        putString(KEY_URL, url)
        putString(KEY_AUTH_HEADER, authHeader)
        putString(KEY_NFS_HOST, nfsHost)
        putString(KEY_NFS_EXPORT, nfsExport)
        putString(KEY_NFS_PATH, nfsPath)
        putInt(KEY_UID, uid)
        putInt(KEY_GID, gid)
    }

    /** The Uri handed to the [MediaItem]; for NFS it is only an identifier the data source ignores. */
    fun playbackUri(): Uri? = when (sourceType) {
        SOURCE_HTTP, SOURCE_URI -> url?.let { Uri.parse(it) }
        SOURCE_NFS -> if (nfsHost != null && nfsPath != null) {
            Uri.parse("nfs://$nfsHost$nfsPath")
        } else {
            null
        }
        else -> null
    }

    /** Build the [MediaItem], carrying this request in its request-metadata extras. */
    fun toMediaItem(): MediaItem? {
        val uri = playbackUri() ?: return null
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder().setExtras(toBundle()).build()
            )
            .build()
    }

    companion object {
        const val SOURCE_HTTP = "http"
        const val SOURCE_URI = "uri"
        const val SOURCE_NFS = "nfs"

        private const val KEY_SOURCE_TYPE = "req_source_type"
        private const val KEY_TITLE = "req_title"
        private const val KEY_IS_AUDIO = "req_is_audio"
        private const val KEY_URL = "req_url"
        private const val KEY_AUTH_HEADER = "req_auth_header"
        private const val KEY_NFS_HOST = "req_nfs_host"
        private const val KEY_NFS_EXPORT = "req_nfs_export"
        private const val KEY_NFS_PATH = "req_nfs_path"
        private const val KEY_UID = "req_uid"
        private const val KEY_GID = "req_gid"

        private const val KEY_REQUEST_LIST = "req_list"
        private const val KEY_START_INDEX = "req_start_index"

        fun fromIntent(intent: Intent): PlaybackRequest? = fromBundle(intent.extras)

        fun fromBundle(bundle: Bundle?): PlaybackRequest? {
            val sourceType = bundle?.getString(KEY_SOURCE_TYPE) ?: return null
            return PlaybackRequest(
                sourceType = sourceType,
                title = bundle.getString(KEY_TITLE).orEmpty(),
                isAudio = bundle.getBoolean(KEY_IS_AUDIO, false),
                url = bundle.getString(KEY_URL),
                authHeader = bundle.getString(KEY_AUTH_HEADER),
                nfsHost = bundle.getString(KEY_NFS_HOST),
                nfsExport = bundle.getString(KEY_NFS_EXPORT),
                nfsPath = bundle.getString(KEY_NFS_PATH),
                uid = bundle.getInt(KEY_UID, 0),
                gid = bundle.getInt(KEY_GID, 0),
            )
        }

        /** Build an [Intent] targeting [cls] carrying this request. */
        fun intentFor(context: Context, cls: Class<*>, request: PlaybackRequest): Intent =
            request.writeTo(Intent(context, cls))

        /**
         * Build an [Intent] targeting [cls] carrying a whole [requests] playlist and the
         * [startIndex] to begin from. The item at [startIndex] is also written flat into the intent
         * extras so consumers that only read a single request (via [fromIntent]) still work.
         */
        fun intentForPlaylist(
            context: Context,
            cls: Class<*>,
            requests: List<PlaybackRequest>,
            startIndex: Int,
        ): Intent {
            val intent = Intent(context, cls)
            requests.getOrNull(startIndex)?.writeTo(intent)
            val list = ArrayList<Bundle>(requests.size)
            requests.forEach { list.add(it.toBundle()) }
            intent.putParcelableArrayListExtra(KEY_REQUEST_LIST, list)
            intent.putExtra(KEY_START_INDEX, startIndex)
            return intent
        }

        /** The playlist carried by [intent], or `null` if it only carries a single request. */
        fun listFromIntent(intent: Intent): List<PlaybackRequest>? {
            val bundles = intent.getParcelableArrayListExtra<Bundle>(KEY_REQUEST_LIST) ?: return null
            val requests = bundles.mapNotNull { fromBundle(it) }
            return requests.ifEmpty { null }
        }

        /** The index in the playlist to start playback from (defaults to 0). */
        fun startIndexFromIntent(intent: Intent): Int = intent.getIntExtra(KEY_START_INDEX, 0)
    }
}
