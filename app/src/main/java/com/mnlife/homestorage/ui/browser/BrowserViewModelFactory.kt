package com.mnlife.homestorage.ui.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.mnlife.homestorage.data.Account

/** Creates a [BrowserViewModel] bound to a specific [Account]. */
class BrowserViewModelFactory(private val account: Account) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return BrowserViewModel(account) as T
    }
}
