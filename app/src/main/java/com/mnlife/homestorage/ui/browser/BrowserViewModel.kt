package com.mnlife.homestorage.ui.browser

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.WebDavAuthException
import com.mnlife.homestorage.data.WebDavClient
import com.mnlife.homestorage.data.WebDavFile
import com.mnlife.homestorage.util.FileTypes
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class SortMode { NAME, SIZE, MODIFIED }

enum class ErrorKind { NETWORK, AUTH, GENERIC }

data class BrowserUiState(
    val loading: Boolean = false,
    val files: List<WebDavFile> = emptyList(),
    val error: ErrorKind? = null,
    val errorMessage: String? = null,
    val sortMode: SortMode = SortMode.NAME,
    val query: String = "",
) {
    /** Files after applying the search filter and current sort. */
    val visibleFiles: List<WebDavFile>
        get() {
            val filtered = if (query.isBlank()) files else {
                files.filter { it.name.contains(query, ignoreCase = true) }
            }
            val comparator: Comparator<WebDavFile> = when (sortMode) {
                SortMode.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                SortMode.SIZE -> compareByDescending { it.size ?: -1L }
                SortMode.MODIFIED -> compareByDescending { it.lastModifiedEpochMillis ?: 0L }
            }
            // Always keep folders first.
            return filtered.sortedWith(
                compareByDescending<WebDavFile> { it.isDirectory }.then(comparator)
            )
        }
}

class BrowserViewModel(
    private val account: Account,
    private val client: WebDavClient = WebDavClient(),
) : ViewModel() {

    private companion object {
        const val TAG = "BrowserViewModel"
    }

    private val _state = MutableStateFlow(BrowserUiState())
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    fun load(url: String) {
        _state.value = _state.value.copy(loading = true, error = null, errorMessage = null)
        viewModelScope.launch {
            Log.d(TAG, "Loading $url (user='${account.username}')")
            try {
                val files = client.list(url, account.username, account.password)
                _state.value = _state.value.copy(loading = false, files = files)
            } catch (e: WebDavAuthException) {
                Log.w(TAG, "Auth error loading $url", e)
                _state.value = _state.value.copy(
                    loading = false, error = ErrorKind.AUTH, errorMessage = e.message
                )
            } catch (e: IOException) {
                Log.w(TAG, "Network error loading $url", e)
                _state.value = _state.value.copy(
                    loading = false,
                    error = ErrorKind.NETWORK,
                    errorMessage = e.message ?: e.javaClass.simpleName,
                )
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error loading $url", e)
                _state.value = _state.value.copy(
                    loading = false, error = ErrorKind.GENERIC, errorMessage = e.message
                )
            }
        }
    }

    fun setSort(mode: SortMode) {
        _state.value = _state.value.copy(sortMode = mode)
    }

    fun setQuery(query: String) {
        _state.value = _state.value.copy(query = query)
    }

    fun isPlayable(file: WebDavFile): Boolean = FileTypes.isPlayable(file)
}
