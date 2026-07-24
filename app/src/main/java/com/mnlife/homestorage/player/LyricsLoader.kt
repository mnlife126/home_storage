package com.mnlife.homestorage.player

import com.mnlife.homestorage.data.storage.StorageProvider
import java.io.ByteArrayOutputStream

/**
 * Loads timed lyrics for a media file by looking for a sibling `.lrc` file in the same folder (the
 * common convention, e.g. `song.mp3` -> `song.lrc`). Works for any storage backend because it goes
 * through the [StorageProvider] listing/download API.
 */
object LyricsLoader {

    /** The expected lyrics file name for [mediaName] (`clip.mp3` -> `clip.lrc`). */
    fun siblingLrcName(mediaName: String): String {
        val base = mediaName.substringBeforeLast('.', mediaName)
        return "$base.lrc"
    }

    /** Load and parse lyrics, or return an empty list when none are found or on any error. */
    suspend fun load(
        provider: StorageProvider,
        folderPath: String,
        mediaName: String,
    ): List<LyricLine> {
        val wanted = siblingLrcName(mediaName)
        return try {
            val entry = provider.list(folderPath).firstOrNull {
                !it.isDirectory && it.name.equals(wanted, ignoreCase = true)
            } ?: return emptyList()
            val buffer = ByteArrayOutputStream()
            provider.download(entry.path, buffer)
            Lrc.parse(buffer.toString(Charsets.UTF_8.name()))
        } catch (_: Exception) {
            emptyList()
        }
    }
}
