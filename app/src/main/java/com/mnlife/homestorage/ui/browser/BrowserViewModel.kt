package com.mnlife.homestorage.ui.browser

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mnlife.homestorage.data.StorageFile
import com.mnlife.homestorage.data.WebDavAuthException
import com.mnlife.homestorage.data.storage.StorageProvider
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
    val files: List<StorageFile> = emptyList(),
    val error: ErrorKind? = null,
    val errorMessage: String? = null,
    val sortMode: SortMode = SortMode.NAME,
    val query: String = "",
) {
    /** Files after applying the search filter and current sort. */
    val visibleFiles: List<StorageFile>
        get() {
            val filtered = if (query.isBlank()) files else {
                files.filter { it.name.contains(query, ignoreCase = true) }
            }
            val comparator: Comparator<StorageFile> = when (sortMode) {
                SortMode.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                SortMode.SIZE -> compareByDescending { it.size ?: -1L }
                SortMode.MODIFIED -> compareByDescending { it.lastModifiedEpochMillis ?: 0L }
            }
            // Always keep folders first.
            return filtered.sortedWith(
                compareByDescending<StorageFile> { it.isDirectory }.then(comparator)
            )
        }
}

class BrowserViewModel(
    private val provider: StorageProvider,
) : ViewModel() {

    private companion object {
        const val TAG = "BrowserViewModel"
    }

    private val _state = MutableStateFlow(BrowserUiState())
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    fun load(url: String) {
        _state.value = _state.value.copy(loading = true, error = null, errorMessage = null)
        viewModelScope.launch {
            Log.d(TAG, "Loading $url")
            try {
                val files = provider.list(url)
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

    /** Create a folder named [name] in [parentPath], then reload the folder. */
    fun createFolder(parentPath: String, name: String, onResult: (Throwable?) -> Unit) {
        runOp(parentPath, onResult) { provider.makeDirectory(parentPath, name) }
    }

    /** Rename [file] (inside [parentPath]) to [newName], then reload the folder. */
    fun rename(file: StorageFile, parentPath: String, newName: String, onResult: (Throwable?) -> Unit) {
        runOp(parentPath, onResult) { provider.rename(file, parentPath, newName) }
    }

    /** Delete [file] from [parentPath], then reload the folder. */
    fun delete(file: StorageFile, parentPath: String, onResult: (Throwable?) -> Unit) {
        runOp(parentPath, onResult) { provider.delete(file, parentPath) }
    }

    /** Move [file] from [fromPath] into [toPath], then reload the source folder. */
    fun move(
        file: StorageFile,
        fromPath: String,
        toPath: String,
        onResult: (Throwable?) -> Unit,
    ) {
        runOp(fromPath, onResult) { provider.move(file, fromPath, toPath) }
    }

    private fun runOp(
        reloadPath: String,
        onResult: (Throwable?) -> Unit,
        block: suspend () -> Unit,
    ) {
        viewModelScope.launch {
            val error = try {
                block()
                null
            } catch (e: Exception) {
                Log.w(TAG, "File operation failed", e)
                e
            }
            if (error == null) load(reloadPath)
            onResult(error)
        }
    }

    fun isPlayable(file: StorageFile): Boolean = FileTypes.isPlayable(file)
}
