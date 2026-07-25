package com.mnlife.homestorage.ui.browser

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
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

    // Intercept back to pop folder navigation before leaving the screen.
    BackHandler(enabled = crumbs.size > 1) { crumbs.removeAt(crumbs.lastIndex) }

    fun openFolder(file: StorageFile) {
        crumbs.add(Crumb(file.name, file.path))
    }

    Scaffold(
        topBar = {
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
                            onClick = {
                                when {
                                    file.isDirectory -> openFolder(file)
                                    FileTypes.isPlayable(file) ->
                                        playOrToast(context, account, file, currentUrl, state.visibleFiles)
                                    FileTypes.isOpenableDocument(file) ->
                                        DocumentActivity.start(context, account, file)
                                    else -> detailsFor = file
                                }
                            },
                            onPlay = { playOrToast(context, account, file, currentUrl, state.visibleFiles) },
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
    }
    Column(modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 2.dp)) {
        Text(
            "${transfer.name} · $statusLabel",
            style = MaterialTheme.typography.bodySmall,
            color = when (transfer.state) {
                TransferState.FAILED -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileRow(
    file: StorageFile,
    onClick: () -> Unit,
    onPlay: () -> Unit,
) {
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        leadingContent = { Icon(iconFor(file), contentDescription = null) },
        headlineContent = { Text(file.name) },
        supportingContent = {
            if (!file.isDirectory) {
                Text("${Formatters.humanSize(file.size)} · ${Formatters.formatDate(file.lastModifiedEpochMillis)}")
            } else {
                Text(stringResource(R.string.folder))
            }
        },
        trailingContent = {
            if (FileTypes.isPlayable(file)) {
                IconButton(onClick = onPlay) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.play))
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
