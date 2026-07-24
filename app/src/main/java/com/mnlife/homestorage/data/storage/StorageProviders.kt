package com.mnlife.homestorage.data.storage

import android.content.Context
import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.StorageType

/** Resolves the [StorageProvider] implementation for an [Account] based on its [StorageType]. */
object StorageProviders {
    fun create(context: Context, account: Account): StorageProvider = when (account.type) {
        StorageType.WEBDAV -> WebDavStorageProvider(account)
        StorageType.LOCAL -> LocalStorageProvider(
            context = context,
            treeUriString = account.baseUrl,
            label = account.label,
        )
        StorageType.NFS -> NfsStorageProvider(account)
    }
}
