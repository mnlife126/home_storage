package com.mnlife.homestorage.ui.companions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mnlife.homestorage.R
import com.mnlife.homestorage.integration.CompanionApp

private data class CompanionInfo(
    val app: CompanionApp,
    val titleRes: Int,
    val descRes: Int,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompanionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val companions = listOf(
        CompanionInfo(CompanionApp.DAVX5, R.string.davx5, R.string.davx5_desc),
        CompanionInfo(CompanionApp.JUST_PLAYER, R.string.justplayer, R.string.justplayer_desc),
        CompanionInfo(CompanionApp.ROUND_SYNC, R.string.roundsync, R.string.roundsync_desc),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.companions)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.companions_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            companions.forEach { info ->
                val installed = info.app.isInstalled(context)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            stringResource(info.titleRes),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            stringResource(info.descRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            stringResource(
                                if (installed) R.string.installed else R.string.not_installed
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (installed) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        if (installed) {
                            Button(
                                onClick = { info.app.launch(context) },
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                Text(stringResource(R.string.open_app))
                            }
                        } else {
                            OutlinedButton(
                                onClick = { info.app.openInstallPage(context) },
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                Text(stringResource(R.string.install_app))
                            }
                        }
                    }
                }
            }
        }
    }
}
