package com.mnlife.homestorage.ui.browser

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mnlife.homestorage.R
import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.StorageFile
import com.mnlife.homestorage.data.storage.StorageProvider
import com.mnlife.homestorage.data.storage.StorageProviders
import com.mnlife.homestorage.document.DocumentActivity
import com.mnlife.homestorage.integration.Playback
import com.mnlife.homestorage.transfer.Transfer
import com.mnlife.homestorage.transfer.TransferDirection
import com.mnlife.homestorage.transfer.TransferManager
import com.mnlife.homestorage.transfer.TransferState
import com.mnlife.homestorage.ui.components.iconFor
import com.mnlife.homestorage.util.FileTypes
import com.mnlife.homestorage.util.Formatters
import android.widget.Toast

/** A single navigation step. [url] is the backend-neutral path/locator of the folder. */
private data class Crumb(val name: String, val url: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    account: Account,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val provider = remember(account.id) {
        StorageProviders.create(context.applicationContext, account)
    }
    val viewModel: BrowserViewModel = viewModel(
        key = "browser_${account.id}",
        factory = BrowserViewModelFactory(provider),
    )
    val state by viewModel.state.collectAsState()

    val crumbs = remember(account.id) {
        val root = provider.root()
        mutableStateListOf(Crumb(account.label.ifBlank { root.name }, root.path))
    }
    val currentUrl = crumbs.last().url

    var showSort by remember { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    var detailsFor by remember { mutableStateOf<StorageFile?>(null) }
    var showNewFolder by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<StorageFile?>(null) }
    var deleteTarget by remember { mutableStateOf<StorageFile?>(null) }
    var moveTarget by remember { mutableStateOf<StorageFile?>(null) }

    // Multi-select state: the set of selected file paths and whether selection mode is active.
    val selectedPaths = remember(account.id) { mutableStateListOf<String>() }
    var selectionMode by remember { mutableStateOf(false) }

    fun clearSelection() {
        selectedPaths.clear()
        selectionMode = false
    }

    fun toggleSelect(file: StorageFile) {
        if (selectedPaths.contains(file.path)) {
            selectedPaths.remove(file.path)
        } else {
            selectedPaths.add(file.path)
        }
        if (selectedPaths.isEmpty()) selectionMode = false
    }

    // Report the result of a file operation as a toast (success message or the error detail).
    fun report(successMessage: Int, error: Throwable?) {
        val text = if (error == null) {
            context.getString(successMessage)
        } else {
            context.getString(R.string.op_failed, error.message ?: error.javaClass.simpleName)
        }
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    val transfers by TransferManager.transfers.collectAsState()

    val uploadPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            TransferManager.uploadFile(context, provider, currentUrl, uri)
            Toast.makeText(context, R.string.upload_started, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(currentUrl) { viewModel.load(currentUrl) }

    // Intercept back to exit selection mode, then pop folder navigation, before leaving the screen.
    BackHandler(enabled = selectionMode || crumbs.size > 1) {
        if (selectionMode) clearSelection() else crumbs.removeAt(crumbs.lastIndex)
    }

    fun openFolder(file: StorageFile) {
        clearSelection()
        crumbs.add(Crumb(file.name, file.path))
    }

    // Download every selected entry: folders recurse, files download directly.
    fun downloadSelected() {
        val chosen = state.visibleFiles.filter { selectedPaths.contains(it.path) }
        for (item in chosen) {
            if (item.isDirectory) {
                TransferManager.downloadFolder(context, provider, item.path, item.name)
            } else {
                TransferManager.downloadFile(context, provider, item)
            }
        }
        Toast.makeText(context, R.string.download_started, Toast.LENGTH_SHORT).show()
        clearSelection()
    }

    fun openImageOrExternal(file: StorageFile) {
        if (FileTypes.isViewableImage(file)) {
            DocumentActivity.start(context, account, file)
        } else if (!Playback.openExternal(context, provider, file)) {
            Toast.makeText(context, R.string.no_external_player, Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = {
                        Text(stringResource(R.string.selected_count, selectedPaths.size))
                    },
                    navigationIcon = {
                        IconButton(onClick = { clearSelection() }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.clear_selection),
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            val all = state.visibleFiles.map { it.path }
                            if (selectedPaths.size == all.size) {
                                selectedPaths.clear()
                                selectionMode = false
                            } else {
                                selectedPaths.clear()
                                selectedPaths.addAll(all)
                            }
                        }) {
                            Icon(
                                Icons.Filled.SelectAll,
                                contentDescription = stringResource(R.string.select_all),
                            )
                        }
                        IconButton(
                            enabled = selectedPaths.isNotEmpty(),
                            onClick = { downloadSelected() },
                        ) {
                            Icon(
                                Icons.Filled.Download,
                                contentDescription = stringResource(R.string.download_selected),
                            )
                        }
                    },
                )
            } else {
            TopAppBar(
                title = { Text(crumbs.last().name) },
                navigationIcon = {
                    IconButton(onClick = {
                        if (crumbs.size > 1) crumbs.removeAt(crumbs.lastIndex) else onBack()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { searchActive = !searchActive }) {
                        Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.search))
                    }
                    IconButton(onClick = { showSort = true }) {
                        Icon(Icons.Filled.Sort, contentDescription = stringResource(R.string.sort))
                    }
                    IconButton(onClick = { selectionMode = true }) {
                        Icon(Icons.Filled.Checklist, contentDescription = stringResource(R.string.select))
                    }
                    IconButton(onClick = { showNewFolder = true }) {
                        Icon(Icons.Filled.CreateNewFolder, contentDescription = stringResource(R.string.new_folder))
                    }
                    IconButton(onClick = { uploadPicker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Filled.Upload, contentDescription = stringResource(R.string.upload_file))
                    }
                    IconButton(onClick = {
                        TransferManager.downloadFolder(
                            context, provider, currentUrl, crumbs.last().name
                        )
                        Toast.makeText(context, R.string.download_started, Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.download_folder))
                    }
                    DropdownMenu(expanded = showSort, onDismissRequest = { showSort = false }) {
                        SortMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(sortLabel(mode)) },
                                onClick = { viewModel.setSort(mode); showSort = false },
                            )
                        }
                    }
                },
            )
            }
        },
    ) { padding ->
        Column(modifier = Modifier
            .fillMaxSize()
            .padding(padding)) {

            Breadcrumbs(crumbs = crumbs, onNavigate = { index ->
                while (crumbs.lastIndex > index) crumbs.removeAt(crumbs.lastIndex)
            })

            if (transfers.isNotEmpty()) {
                TransfersBar(
                    transfers = transfers,
                    onClear = { TransferManager.clearFinished() },
                )
            }

            if (searchActive) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::setQuery,
                    label = { Text(stringResource(R.string.search)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }

            when {
                state.loading -> CenterBox { CircularProgressIndicator() }
                state.error != null -> CenterBox {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = errorText(state.error!!, state.errorMessage),
                            textAlign = TextAlign.Center,
                        )
                        TextButton(onClick = { viewModel.load(currentUrl) }) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                }
                state.visibleFiles.isEmpty() -> CenterBox {
                    Text(stringResource(R.string.empty_folder))
                }
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.visibleFiles, key = { it.path }) { file ->
                        FileRow(
                            file = file,
                            selectionMode = selectionMode,
                            selected = selectedPaths.contains(file.path),
                            onClick = {
                                if (selectionMode) {
                                    toggleSelect(file)
                                    return@FileRow
                                }
                                when {
                                    file.isDirectory -> openFolder(file)
                                    FileTypes.isPlayable(file) ->
                                        playOrToast(context, account, file, currentUrl, state.visibleFiles)
                                    FileTypes.isViewableImage(file) ->
                                        DocumentActivity.start(context, account, file)
                                    FileTypes.isOpenableDocument(file) ->
                                        DocumentActivity.start(context, account, file)
                                    else -> detailsFor = file
                                }
                            },
                            onLongClick = {
                                selectionMode = true
                                toggleSelect(file)
                            },
                            onPlay = { playOrToast(context, account, file, currentUrl, state.visibleFiles) },
                            onPlayExternal = { playExternalOrToast(context, account, file) },
                            onOpenWith = { openImageOrExternal(file) },
                            onRename = { renameTarget = file },
                            onMove = { moveTarget = file },
                            onDelete = { deleteTarget = file },
                            onDownload = {
                                TransferManager.downloadFile(context, provider, file)
                                Toast.makeText(context, R.string.download_started, Toast.LENGTH_SHORT).show()
                            },
                            onDetails = { detailsFor = file },
                        )
                    }
                }
            }
        }
    }

    detailsFor?.let { file ->
        FileDetailsSheet(
            file = file,
            onDownload = {
                TransferManager.downloadFile(context, provider, file)
                Toast.makeText(context, R.string.download_started, Toast.LENGTH_SHORT).show()
                detailsFor = null
            },
            onDismiss = { detailsFor = null },
        )
    }

    if (showNewFolder) {
        TextInputDialog(
            title = stringResource(R.string.new_folder),
            label = stringResource(R.string.folder_name),
            confirmLabel = stringResource(R.string.create),
            onConfirm = { name ->
                showNewFolder = false
                viewModel.createFolder(currentUrl, name) { report(R.string.folder_created, it) }
            },
            onDismiss = { showNewFolder = false },
        )
    }

    renameTarget?.let { file ->
        TextInputDialog(
            title = stringResource(R.string.rename),
            label = stringResource(R.string.new_name),
            confirmLabel = stringResource(R.string.rename),
            initial = file.name,
            onConfirm = { name ->
                renameTarget = null
                viewModel.rename(file, currentUrl, name) { report(R.string.renamed, it) }
            },
            onDismiss = { renameTarget = null },
        )
    }

    deleteTarget?.let { file ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = { Text(stringResource(R.string.delete_confirm_message, file.name)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    viewModel.delete(file, currentUrl) { report(R.string.deleted, it) }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    moveTarget?.let { file ->
        MovePickerDialog(
            provider = provider,
            startPath = provider.root().path,
            startName = crumbs.first().name,
            onConfirm = { destPath ->
                moveTarget = null
                viewModel.move(file, currentUrl, destPath) { report(R.string.moved, it) }
            },
            onDismiss = { moveTarget = null },
        )
    }
}

@Composable
private fun TransfersBar(transfers: List<Transfer>, onClear: () -> Unit) {
    val hasFinished = transfers.any { it.state != TransferState.RUNNING }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.transfers), style = MaterialTheme.typography.labelLarge)
            if (hasFinished) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.clear_finished))
                }
            }
        }
        transfers.forEach { transfer -> TransferRow(transfer) }
    }
}

@Composable
private fun TransferRow(transfer: Transfer) {
    val directionLabel = when (transfer.direction) {
        TransferDirection.DOWNLOAD -> stringResource(R.string.direction_download)
        TransferDirection.UPLOAD -> stringResource(R.string.direction_upload)
    }
    val statusLabel = when (transfer.state) {
        TransferState.RUNNING -> directionLabel
        TransferState.SUCCESS -> stringResource(R.string.transfer_done)
        TransferState.FAILED -> stringResource(R.string.transfer_failed)
        TransferState.CANCELED -> stringResource(R.string.transfer_canceled)
    }
    Column(modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val progress = if (transfer.total > 0) {
                " · ${Formatters.humanSize(transfer.bytes)} / ${Formatters.humanSize(transfer.total)}"
            } else if (transfer.bytes > 0) {
                " · ${Formatters.humanSize(transfer.bytes)}"
            } else {
                ""
            }
            Text(
                "${transfer.name} · $statusLabel$progress",
                style = MaterialTheme.typography.bodySmall,
                color = when (transfer.state) {
                    TransferState.FAILED -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.weight(1f),
            )
            if (transfer.state == TransferState.RUNNING) {
                IconButton(onClick = { TransferManager.cancel(transfer.id) }) {
                    Icon(
                        Icons.Filled.Stop,
                        contentDescription = stringResource(R.string.cancel_transfer),
                    )
                }
            }
        }
        if (transfer.state == TransferState.RUNNING) {
            val fraction = transfer.fraction
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private fun playExternalOrToast(
    context: android.content.Context,
    account: Account,
    file: StorageFile,
) {
    if (!Playback.playExternal(context, account, file)) {
        Toast.makeText(context, R.string.no_external_player, Toast.LENGTH_SHORT).show()
    }
}

private fun playOrToast(
    context: android.content.Context,
    account: Account,
    file: StorageFile,
    folderPath: String,
    siblings: List<StorageFile>,
) {
    if (!Playback.play(context, account, file, folderPath, siblings)) {
        Toast.makeText(context, R.string.no_player, Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    file: StorageFile,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlay: () -> Unit,
    onPlayExternal: () -> Unit,
    onOpenWith: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onDownload: () -> Unit,
    onDetails: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        leadingContent = {
            if (selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { onClick() })
            } else {
                Icon(iconFor(file), contentDescription = null)
            }
        },
        headlineContent = { Text(file.name) },
        supportingContent = {
            if (!file.isDirectory) {
                Text("${Formatters.humanSize(file.size)} · ${Formatters.formatDate(file.lastModifiedEpochMillis)}")
            } else {
                Text(stringResource(R.string.folder))
            }
        },
        trailingContent = {
            if (!selectionMode) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (FileTypes.isPlayable(file)) {
                    IconButton(onClick = onPlay) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.play))
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.more_actions),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (FileTypes.isPlayable(file)) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.play_with)) },
                                onClick = { menuOpen = false; onPlayExternal() },
                            )
                        }
                        if (FileTypes.isViewableImage(file)) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.open_with)) },
                                onClick = { menuOpen = false; onOpenWith() },
                            )
                        }
                        if (!file.isDirectory) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.download_file)) },
                                onClick = { menuOpen = false; onDownload() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rename)) },
                            onClick = { menuOpen = false; onRename() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.move)) },
                            onClick = { menuOpen = false; onMove() },
                        )
                        if (!file.isDirectory) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.details)) },
                                onClick = { menuOpen = false; onDetails() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete)) },
                            onClick = { menuOpen = false; onDelete() },
                        )
                    }
                }
            }
            }
        },
    )
}

@Composable
private fun Breadcrumbs(crumbs: List<Crumb>, onNavigate: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        crumbs.forEachIndexed { index, crumb ->
            if (index > 0) Text("/", style = MaterialTheme.typography.bodyMedium)
            Text(
                text = crumb.name,
                style = MaterialTheme.typography.bodyMedium,
                color = if (index == crumbs.lastIndex) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.clickable { onNavigate(index) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileDetailsSheet(file: StorageFile, onDownload: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp)) {
            Text(file.name, style = MaterialTheme.typography.titleMedium)
            DetailRow(stringResource(R.string.file_type), if (file.isDirectory) {
                stringResource(R.string.folder)
            } else {
                FileTypes.extensionOf(file.name).uppercase().ifEmpty { file.contentType ?: "—" }
            })
            if (!file.isDirectory) {
                DetailRow(stringResource(R.string.file_size), Formatters.humanSize(file.size))
            }
            DetailRow(stringResource(R.string.file_modified), Formatters.formatDate(file.lastModifiedEpochMillis))
            if (!file.isDirectory) {
                Button(
                    onClick = onDownload,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Text(
                        stringResource(R.string.download_file),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value)
    }
}

@Composable
private fun CenterBox(content: @Composable () -> Unit) {
    Box(modifier = Modifier
        .fillMaxSize()
        .padding(24.dp), contentAlignment = Alignment.Center) {
        content()
    }
}

/** A simple single-field dialog used for creating a folder and renaming a file. */
@Composable
private fun TextInputDialog(
    title: String,
    label: String,
    confirmLabel: String,
    initial: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                enabled = value.isNotBlank(),
                onClick = { onConfirm(value.trim()) },
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/**
 * A folder picker for the move action. It browses the backend's folders (starting at the root),
 * letting the user drill into subfolders and confirm the currently shown folder as the destination.
 */
@Composable
private fun MovePickerDialog(
    provider: StorageProvider,
    startPath: String,
    startName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val stack = remember { mutableStateListOf(Crumb(startName, startPath)) }
    val current = stack.last()
    var folders by remember { mutableStateOf<List<StorageFile>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(current.url) {
        loading = true
        folders = try {
            provider.list(current.url).filter { it.isDirectory }
        } catch (_: Exception) {
            emptyList()
        }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_pick_destination)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(current.name, style = MaterialTheme.typography.labelLarge)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 280.dp),
                ) {
                    when {
                        loading -> CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                        )
                        folders.isEmpty() -> Text(
                            stringResource(R.string.empty_folder),
                            modifier = Modifier.align(Alignment.Center),
                        )
                        else -> LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            if (stack.size > 1) {
                                item {
                                    ListItem(
                                        modifier = Modifier.clickable { stack.removeAt(stack.lastIndex) },
                                        headlineContent = { Text("..") },
                                    )
                                }
                            }
                            items(folders, key = { it.path }) { folder ->
                                ListItem(
                                    modifier = Modifier.clickable {
                                        stack.add(Crumb(folder.name, folder.path))
                                    },
                                    leadingContent = { Icon(iconFor(folder), contentDescription = null) },
                                    headlineContent = { Text(folder.name) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(current.url) }) {
                Text(stringResource(R.string.move_here))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun sortLabel(mode: SortMode): String = when (mode) {
    SortMode.NAME -> stringResource(R.string.sort_name)
    SortMode.SIZE -> stringResource(R.string.sort_size)
    SortMode.MODIFIED -> stringResource(R.string.sort_modified)
}

@Composable
private fun errorText(kind: ErrorKind, message: String?): String = when (kind) {
    ErrorKind.NETWORK -> if (message.isNullOrBlank()) {
        stringResource(R.string.error_network)
    } else {
        stringResource(R.string.error_network_detail, message)
    }
    ErrorKind.AUTH -> stringResource(R.string.error_auth)
    ErrorKind.GENERIC -> stringResource(R.string.error_generic, message ?: "")
}
