package com.mnlife.homestorage

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.mnlife.homestorage.data.AccountStore
import com.mnlife.homestorage.ui.HomeStorageNavHost
import com.mnlife.homestorage.ui.theme.HomeStorageTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = AccountStore.get(applicationContext)
        setContent {
            HomeStorageTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeStorageNavHost(store = store)
                }
            }
        }
    }
}
