package com.mnlife.homestorage.ui.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mnlife.homestorage.R
import com.mnlife.homestorage.data.AccountStore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    store: AccountStore,
    onOpenAccount: (String) -> Unit,
    onEditAccount: (String?) -> Unit,
    onOpenCompanions: () -> Unit,
) {
    val accounts by store.accounts.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onOpenCompanions) {
                        Icon(Icons.Filled.Apps, contentDescription = stringResource(R.string.companions))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { onEditAccount(null) }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_account))
            }
        },
    ) { padding ->
        if (accounts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.no_accounts),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(accounts, key = { it.id }) { account ->
                    ListItem(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenAccount(account.id) },
                        leadingContent = {
                            Icon(Icons.Filled.Cloud, contentDescription = null)
                        },
                        headlineContent = { Text(account.label.ifBlank { account.baseUrl }) },
                        supportingContent = { Text(account.baseUrl) },
                        trailingContent = {
                            IconButton(onClick = { store.remove(account.id) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.delete),
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}
