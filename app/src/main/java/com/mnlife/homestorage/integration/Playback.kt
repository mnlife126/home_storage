package com.mnlife.homestorage.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.WebDavFile
import com.mnlife.homestorage.data.WebDavUrls
import com.mnlife.homestorage.util.FileTypes

/**
 * Builds intents to play media in an external player, preferring Just Player when installed and
 * falling back to a system chooser.
 */
object Playback {

    /**
     * Play [file] from [account]. Because the media lives behind WebDAV basic-auth and external
     * players cannot see our credentials, the URL is handed over with embedded credentials.
     *
     * @return true if a player was launched.
     */
    fun play(context: Context, account: Account, file: WebDavFile): Boolean {
        val authedUrl = WebDavUrls.withEmbeddedCredentials(
            url = file.href,
            username = account.username,
            password = account.password,
        )
        val uri = Uri.parse(authedUrl)
        val mime = FileTypes.mimeType(file)

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            putExtra("title", file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        // Prefer Just Player if available.
        val justPlayerPkg = CompanionApp.JUST_PLAYER.resolveInstalledPackage(context)
        if (justPlayerPkg != null) {
            val direct = Intent(viewIntent).setPackage(justPlayerPkg)
            if (tryStart(context, direct)) return true
        }

        // Fall back to a chooser across all capable players.
        val chooser = Intent.createChooser(viewIntent, null)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return tryStart(context, chooser)
    }

    private fun tryStart(context: Context, intent: Intent): Boolean = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}
