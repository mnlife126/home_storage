package com.mnlife.homestorage

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.mnlife.homestorage.data.AccountStore
import com.mnlife.homestorage.ui.HomeStorageNavHost
import com.mnlife.homestorage.ui.theme.HomeStorageTheme

class MainActivity : ComponentActivity() {
    // Launcher for the runtime notification-permission dialog (Android 13+).
    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* result ignored: playback still works */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureNotificationPermission()
        val store = AccountStore.get(applicationContext)
        setContent {
            HomeStorageTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeStorageNavHost(store = store)
                }
            }
        }
    }

    /**
     * On Android 13+ POST_NOTIFICATIONS is a runtime permission required for the media-playback
     * notification. Check first and only show the request dialog if it has not been granted.
     */
    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
