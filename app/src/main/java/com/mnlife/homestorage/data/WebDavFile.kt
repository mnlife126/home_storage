package com.mnlife.homestorage.data

/**
 * A single entry (file or directory) returned by a WebDAV PROPFIND response.
 *
 * @param href The raw href from the server (may be absolute or server-relative, URL-encoded).
 * @param name Human readable display name (decoded).
 * @param isDirectory Whether this entry is a collection.
 * @param size Content length in bytes, or null when unknown / for directories.
 * @param lastModifiedEpochMillis Last modified time in epoch millis, or null when unknown.
 * @param contentType MIME type reported by the server, or null.
 */
data class WebDavFile(
    val href: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long? = null,
    val lastModifiedEpochMillis: Long? = null,
    val contentType: String? = null,
)
