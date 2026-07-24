package com.mnlife.homestorage.ui.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.mnlife.homestorage.data.storage.StorageProvider

/** Creates a [BrowserViewModel] bound to a specific [StorageProvider]. */
class BrowserViewModelFactory(private val provider: StorageProvider) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return BrowserViewModel(provider) as T
    }
}
