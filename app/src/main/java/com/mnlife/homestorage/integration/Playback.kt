package com.mnlife.homestorage.integration

import android.content.Context
import android.content.Intent
import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.WebDavFile
import com.mnlife.homestorage.player.PlayerActivity
import com.mnlife.homestorage.util.FileTypes

/**
 * Plays media with the app's own built-in player ([PlayerActivity]), so no external player such as
 * Just Player needs to be installed. Credentials are passed as intent extras to the (non-exported)
 * player, which attaches them as an HTTP basic-auth header — they are never embedded in the URL.
 */
object Playback {

    /**
     * Play [file] from [account] inside the app.
     *
     * @return true if the player was launched.
     */
    fun play(context: Context, account: Account, file: WebDavFile): Boolean {
        val intent = Intent(context, PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_URL, file.href)
            putExtra(PlayerActivity.EXTRA_TITLE, file.name)
            putExtra(PlayerActivity.EXTRA_USERNAME, account.username)
            putExtra(PlayerActivity.EXTRA_PASSWORD, account.password)
            putExtra(PlayerActivity.EXTRA_IS_AUDIO, FileTypes.kindOf(file) == FileTypes.Kind.AUDIO)
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
