package com.mnlife.homestorage.ui.accounts

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mnlife.homestorage.R
import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.AccountStore
import com.mnlife.homestorage.data.StorageType

private fun isValidUrl(url: String): Boolean {
    val trimmed = url.trim()
    return (trimmed.startsWith("http://") || trimmed.startsWith("https://")) &&
        trimmed.length > "https://".length
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountEditScreen(
    store: AccountStore,
    accountId: String?,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val existing = remember(accountId) { accountId?.let { store.get(it) } }

    var type by remember { mutableStateOf(existing?.type ?: StorageType.WEBDAV) }
    var label by remember { mutableStateOf(existing?.label ?: "") }
    var url by remember { mutableStateOf(existing?.baseUrl ?: "") }
    var username by remember { mutableStateOf(existing?.username ?: "") }
    var password by remember { mutableStateOf(existing?.password ?: "") }
    var host by remember { mutableStateOf(existing?.host ?: "") }
    var exportPath by remember { mutableStateOf(existing?.exportPath ?: "") }
    var uid by remember { mutableStateOf((existing?.uid ?: 0).toString()) }
    var gid by remember { mutableStateOf((existing?.gid ?: 0).toString()) }
    var error by remember { mutableStateOf<Int?>(null) }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            // Persist the permission so the tree remains readable/writable across restarts.
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            url = uri.toString()
            error = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (existing == null) R.string.add_account else R.string.edit_account
                        )
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(stringResource(R.string.storage_type))
            Row(modifier = Modifier.padding(top = 4.dp)) {
                StorageType.entries.forEach { option ->
                    FilterChip(
                        selected = type == option,
                        onClick = { type = option; error = null },
                        label = { Text(stringResource(storageTypeLabel(option))) },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }

            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text(stringResource(R.string.account_label)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )

            when (type) {
                StorageType.WEBDAV -> WebDavFields(
                    url = url,
                    onUrlChange = { url = it; error = null },
                    username = username,
                    onUsernameChange = { username = it },
                    password = password,
                    onPasswordChange = { password = it },
                    urlError = error == R.string.invalid_url,
                )

                StorageType.LOCAL -> LocalFields(
                    treeUri = url,
                    folderError = error == R.string.invalid_folder,
                    onPick = { folderPicker.launch(null) },
                )

                StorageType.NFS -> NfsFields(
                    host = host,
                    onHostChange = { host = it; error = null },
                    exportPath = exportPath,
                    onExportChange = { exportPath = it; error = null },
                    uid = uid,
                    onUidChange = { uid = it.filter(Char::isDigit) },
                    gid = gid,
                    onGidChange = { gid = it.filter(Char::isDigit) },
                    hostError = error == R.string.invalid_host,
                    exportError = error == R.string.invalid_export,
                )
            }

            Button(
                onClick = {
                    val validationError = validate(type, url, host, exportPath)
                    if (validationError != null) {
                        error = validationError
                        return@Button
                    }
                    store.upsert(
                        buildAccount(
                            existing = existing,
                            type = type,
                            label = label,
                            url = url,
                            username = username,
                            password = password,
                            host = host,
                            exportPath = exportPath,
                            uid = uid.toIntOrNull() ?: 0,
                            gid = gid.toIntOrNull() ?: 0,
                        )
                    )
                    onDone()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
            ) {
                Text(stringResource(R.string.save))
            }
        }
    }
}

@Composable
private fun WebDavFields(
    url: String,
    onUrlChange: (String) -> Unit,
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    urlError: Boolean,
) {
    OutlinedTextField(
        value = url,
        onValueChange = onUrlChange,
        label = { Text(stringResource(R.string.account_url)) },
        placeholder = { Text(stringResource(R.string.account_url_hint)) },
        singleLine = true,
        isError = urlError,
        supportingText = if (urlError) {
            { Text(stringResource(R.string.invalid_url)) }
        } else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
    OutlinedTextField(
        value = username,
        onValueChange = onUsernameChange,
        label = { Text(stringResource(R.string.account_username)) },
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
    OutlinedTextField(
        value = password,
        onValueChange = onPasswordChange,
        label = { Text(stringResource(R.string.account_password)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
}

@Composable
private fun LocalFields(
    treeUri: String,
    folderError: Boolean,
    onPick: () -> Unit,
) {
    val summary = if (treeUri.isBlank()) {
        stringResource(R.string.no_folder_selected)
    } else {
        Uri.decode(treeUri)
    }
    Text(
        text = stringResource(R.string.account_folder) + ": " + summary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    )
    if (folderError) {
        Text(stringResource(R.string.invalid_folder))
    }
    OutlinedButton(
        onClick = onPick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Text(
            stringResource(
                if (treeUri.isBlank()) R.string.choose_folder else R.string.change_folder
            )
        )
    }
}

@Composable
private fun NfsFields(
    host: String,
    onHostChange: (String) -> Unit,
    exportPath: String,
    onExportChange: (String) -> Unit,
    uid: String,
    onUidChange: (String) -> Unit,
    gid: String,
    onGidChange: (String) -> Unit,
    hostError: Boolean,
    exportError: Boolean,
) {
    OutlinedTextField(
        value = host,
        onValueChange = onHostChange,
        label = { Text(stringResource(R.string.account_host)) },
        placeholder = { Text(stringResource(R.string.account_host_hint)) },
        singleLine = true,
        isError = hostError,
        supportingText = if (hostError) {
            { Text(stringResource(R.string.invalid_host)) }
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
    OutlinedTextField(
        value = exportPath,
        onValueChange = onExportChange,
        label = { Text(stringResource(R.string.account_export)) },
        placeholder = { Text(stringResource(R.string.account_export_hint)) },
        singleLine = true,
        isError = exportError,
        supportingText = if (exportError) {
            { Text(stringResource(R.string.invalid_export)) }
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        OutlinedTextField(
            value = uid,
            onValueChange = onUidChange,
            label = { Text(stringResource(R.string.account_uid)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
                .weight(1f)
                .padding(end = 4.dp),
        )
        OutlinedTextField(
            value = gid,
            onValueChange = onGidChange,
            label = { Text(stringResource(R.string.account_gid)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
        )
    }
}

private fun storageTypeLabel(type: StorageType): Int = when (type) {
    StorageType.WEBDAV -> R.string.storage_type_webdav
    StorageType.LOCAL -> R.string.storage_type_local
    StorageType.NFS -> R.string.storage_type_nfs
}

/** Returns the string resource of the first validation error, or null when the input is valid. */
private fun validate(
    type: StorageType,
    url: String,
    host: String,
    exportPath: String,
): Int? = when (type) {
    StorageType.WEBDAV -> if (isValidUrl(url)) null else R.string.invalid_url
    StorageType.LOCAL -> if (url.isNotBlank()) null else R.string.invalid_folder
    StorageType.NFS -> when {
        host.isBlank() -> R.string.invalid_host
        exportPath.isBlank() -> R.string.invalid_export
        else -> null
    }
}

private fun buildAccount(
    existing: Account?,
    type: StorageType,
    label: String,
    url: String,
    username: String,
    password: String,
    host: String,
    exportPath: String,
    uid: Int,
    gid: Int,
): Account {
    val defaultLabel = when (type) {
        StorageType.WEBDAV -> url.trim()
        StorageType.LOCAL -> Uri.decode(url).substringAfterLast('/').ifBlank { url }
        StorageType.NFS -> "$host:$exportPath"
    }
    val base = existing ?: Account(label = label)
    return base.copy(
        label = label.ifBlank { defaultLabel },
        type = type,
        baseUrl = if (type == StorageType.NFS) base.baseUrl else url.trim(),
        username = username,
        password = password,
        host = host.trim(),
        exportPath = exportPath.trim(),
        uid = uid,
        gid = gid,
    )
}
