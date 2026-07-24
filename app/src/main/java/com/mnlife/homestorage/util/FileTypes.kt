package com.mnlife.homestorage.util

import com.mnlife.homestorage.data.StorageFile

/** File-type classification helpers used for icons and player selection. */
object FileTypes {

    private val videoExt = setOf(
        "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v", "mpg", "mpeg", "ts", "3gp"
    )
    private val audioExt = setOf(
        "mp3", "flac", "aac", "wav", "ogg", "m4a", "wma", "opus", "aiff"
    )
    private val imageExt = setOf(
        "jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg"
    )
    private val docExt = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "rtf", "odt"
    )
    private val archiveExt = setOf(
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz"
    )

    enum class Kind { FOLDER, VIDEO, AUDIO, IMAGE, DOCUMENT, ARCHIVE, OTHER }

    fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun kindOf(file: StorageFile): Kind {
        if (file.isDirectory) return Kind.FOLDER
        return when (extensionOf(file.name)) {
            in videoExt -> Kind.VIDEO
            in audioExt -> Kind.AUDIO
            in imageExt -> Kind.IMAGE
            in docExt -> Kind.DOCUMENT
            in archiveExt -> Kind.ARCHIVE
            else -> Kind.OTHER
        }
    }

    fun isPlayable(file: StorageFile): Boolean =
        kindOf(file) == Kind.VIDEO || kindOf(file) == Kind.AUDIO

    /** Best-effort MIME type for an Intent, falling back to a wildcard by kind. */
    fun mimeType(file: StorageFile): String {
        file.contentType?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?.let { return it.substringBefore(';').trim() }
        return when (kindOf(file)) {
            Kind.VIDEO -> "video/*"
            Kind.AUDIO -> "audio/*"
            Kind.IMAGE -> "image/*"
            else -> "*/*"
        }
    }
}
