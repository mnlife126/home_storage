package com.mnlife.homestorage.data

/**
 * The kind of storage backend an [Account] talks to. New account types can be added here; the
 * matching [com.mnlife.homestorage.data.storage.StorageProvider] is resolved from this value.
 */
enum class StorageType {
    /** Remote WebDAV server (URL + optional basic-auth credentials). */
    WEBDAV,

    /** On-device storage picked through the Storage Access Framework (a persisted tree URI). */
    LOCAL,

    /** An NFSv3 export reached over the network (host + export path, optional uid/gid). */
    NFS;

    companion object {
        /** Parse a persisted name, defaulting to [WEBDAV] for unknown/missing values (migration). */
        fun fromName(name: String?): StorageType =
            entries.firstOrNull { it.name == name } ?: WEBDAV
    }
}
