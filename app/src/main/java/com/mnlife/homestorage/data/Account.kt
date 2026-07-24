package com.mnlife.homestorage.data

import java.util.UUID

/**
 * A configured storage connection. Passwords are stored (with the rest of the metadata) in an
 * encrypted store (see [AccountStore]).
 *
 * A single model carries the fields for every [StorageType]; only the subset relevant to [type] is
 * used:
 *  - [StorageType.WEBDAV]: [baseUrl] (server URL) + [username]/[password].
 *  - [StorageType.LOCAL]: [baseUrl] holds the persisted SAF tree URI.
 *  - [StorageType.NFS]: [host] + [exportPath] (+ optional [uid]/[gid]).
 */
data class Account(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val type: StorageType = StorageType.WEBDAV,
    val baseUrl: String = "",
    val username: String = "",
    val password: String = "",
    val host: String = "",
    val exportPath: String = "",
    val uid: Int = 0,
    val gid: Int = 0,
) {
    /** The base URL guaranteed to end with a single trailing slash (WebDAV). */
    val normalizedBaseUrl: String
        get() = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
}
