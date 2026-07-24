package com.mnlife.homestorage.data

/**
 * A single entry (file or directory) in a storage backend, independent of the backend type.
 *
 * @param path An opaque, backend-specific locator used to list into / open this entry. For WebDAV
 *   it is the absolute URL; for local storage the SAF document id; for NFS the export-relative
 *   path. Treat it as a stable identity, not as something to display.
 * @param name Human readable display name (decoded).
 * @param isDirectory Whether this entry is a collection/folder.
 * @param size Content length in bytes, or null when unknown / for directories.
 * @param lastModifiedEpochMillis Last modified time in epoch millis, or null when unknown.
 * @param contentType MIME type reported by the backend, or null.
 */
data class StorageFile(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long? = null,
    val lastModifiedEpochMillis: Long? = null,
    val contentType: String? = null,
)
