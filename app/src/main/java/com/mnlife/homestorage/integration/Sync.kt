package com.mnlife.homestorage.integration

import android.content.Context

/**
 * Triggers Round Sync. Round Sync (an rclone front-end) does not expose a broadly documented,
 * stable deep-link API for arbitrary folder syncs, so the pragmatic and reliable integration is to
 * launch the app (installing it first if necessary) where the user can pick the remote/task.
 */
object Sync {

    /**
     * Open Round Sync so the user can run a sync task. Returns false if it is not installed
     * (callers should then offer to install it).
     */
    fun openRoundSync(context: Context): Boolean = CompanionApp.ROUND_SYNC.launch(context)

    fun isRoundSyncInstalled(context: Context): Boolean =
        CompanionApp.ROUND_SYNC.isInstalled(context)
}
