/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostPageBackground
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.devsettings.domain.manifest.CreatedApp
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestFailure
import org.koin.androidx.compose.koinViewModel

/** 页面回调集中成一个对象，避免 Composable 平铺六七个 lambda 触发 LongParameterList。 */
data class ManifestFlowActions(
    val onNameChange: (String) -> Unit,
    val onAllowWriteChange: (Boolean) -> Unit,
    val onStart: () -> Unit,
    val onCancel: () -> Unit,
    val onReset: () -> Unit,
    val onOpenApp: (String) -> Unit,
    val onRequestDelete: (CreatedApp) -> Unit,
)

/**
 * 创建 GitHub App（Manifest Flow）。
 *
 * 流程：本机占一个回环端口 → 浏览器打开静态中转页把 manifest form POST 给 GitHub →
 * 用户在 GitHub 点创建 → GitHub 跳回 `127.0.0.1:<port>/cb?code=…` → 本机换凭据并落盘。
 */
@Composable
fun ManifestFlowScreen(
    onBack: () -> Unit,
    viewModel: ManifestFlowViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    var pendingDelete by remember { mutableStateOf<CreatedApp?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.browserTargets.collect { target -> runCatching { uriHandler.openUri(target) } }
    }

    val actions =
        ManifestFlowActions(
            onNameChange = viewModel::updateName,
            onAllowWriteChange = viewModel::updateAllowWrite,
            onStart = viewModel::start,
            onCancel = viewModel::cancel,
            onReset = viewModel::reset,
            onOpenApp = { url -> runCatching { uriHandler.openUri(url) } },
            onRequestDelete = { app -> pendingDelete = app },
        )

    FrostPageBackground {
        Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
            ManifestFlowHeader(onBack = onBack)
            Spacer(Modifier.height(FrostDimens.SectionGap))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(FrostDimens.CardGap),
                contentPadding = PaddingValues(bottom = FrostDimens.PagePadding),
            ) {
                item { ManifestIntro() }
                item { ManifestFormCard(state = state, actions = actions) }
                item { ManifestStatusCard(state = state, actions = actions) }
                item {
                    Text(
                        text = stringResource(R.string.manifest_created_section),
                        style = MaterialTheme.typography.titleSmall,
                        color = LocalFrostColors.current.textSecondary,
                        modifier = Modifier.padding(top = FrostDimens.SectionGap),
                    )
                }
                if (state.createdApps.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.manifest_created_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalFrostColors.current.textSecondary,
                        )
                    }
                } else {
                    items(state.createdApps, key = { "created-${it.id}" }) { app ->
                        CreatedAppCard(app = app, onOpen = actions.onOpenApp, onDelete = actions.onRequestDelete)
                    }
                }
            }
        }
    }

    pendingDelete?.let { app ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.manifest_delete_title)) },
            text = { Text(stringResource(R.string.manifest_delete_body, app.slug)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteLocal(app.id)
                        pendingDelete = null
                    },
                ) {
                    Text(stringResource(R.string.manifest_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.devsettings_cancel))
                }
            },
        )
    }
}

@Composable
private fun ManifestFlowHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrostDimens.CardGap),
    ) {
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.devsettings_back))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.manifest_title),
                style = MaterialTheme.typography.titleLarge,
                color = LocalFrostColors.current.textPrimary,
            )
            Text(
                text = stringResource(R.string.manifest_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = LocalFrostColors.current.textSecondary,
            )
        }
    }
}

@Composable
private fun ManifestIntro() {
    Text(
        text = stringResource(R.string.manifest_intro),
        style = MaterialTheme.typography.bodySmall,
        color = LocalFrostColors.current.textSecondary,
    )
}

@Composable
private fun ManifestFormCard(
    state: ManifestFlowUiState,
    actions: ManifestFlowActions,
) {
    val frost = LocalFrostColors.current
    FrostCard {
        OutlinedTextField(
            value = state.appName,
            onValueChange = actions.onNameChange,
            label = { Text(stringResource(R.string.manifest_name_label)) },
            singleLine = true,
            enabled = !state.isBusy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(FrostDimens.CardGap))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.manifest_write_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = frost.textPrimary,
                )
                Text(
                    text = stringResource(R.string.manifest_write_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textSecondary,
                )
            }
            Switch(
                checked = state.allowWrite,
                onCheckedChange = actions.onAllowWriteChange,
                enabled = !state.isBusy,
            )
        }
        Spacer(Modifier.height(FrostDimens.CardGap))
        Button(onClick = actions.onStart, enabled = !state.isBusy) {
            Text(stringResource(R.string.manifest_start))
        }
    }
}

@Composable
private fun ManifestStatusCard(
    state: ManifestFlowUiState,
    actions: ManifestFlowActions,
) {
    val frost = LocalFrostColors.current
    val phase = state.phase
    if (phase is ManifestPhase.Idle && state.createdApps.isEmpty()) return
    FrostCard {
        when (phase) {
            is ManifestPhase.Idle ->
                Text(
                    text = stringResource(R.string.manifest_idle_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textSecondary,
                )
            is ManifestPhase.Preparing -> BusyRow(text = stringResource(R.string.manifest_preparing))
            is ManifestPhase.Waiting ->
                Column {
                    BusyRow(text = stringResource(R.string.manifest_waiting))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.manifest_waiting_port, phase.port),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textSecondary,
                    )
                    Text(
                        text = stringResource(R.string.manifest_waiting_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textTertiary,
                    )
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = actions.onCancel) {
                        Text(stringResource(R.string.devsettings_cancel))
                    }
                }
            is ManifestPhase.Exchanging -> BusyRow(text = stringResource(R.string.manifest_exchanging))
            is ManifestPhase.Succeeded ->
                Column {
                    Text(
                        text = stringResource(R.string.manifest_success),
                        style = MaterialTheme.typography.titleSmall,
                        color = frost.textPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = phase.app.slug,
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textSecondary,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.manifest_success_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(FrostDimens.CardGap)) {
                        TextButton(onClick = { actions.onOpenApp(phase.app.htmlUrl) }) {
                            Text(stringResource(R.string.manifest_open_app))
                        }
                        TextButton(onClick = actions.onReset) {
                            Text(stringResource(R.string.manifest_again))
                        }
                    }
                }
            is ManifestPhase.Failed ->
                Column {
                    Text(
                        text = failureText(phase.failure),
                        style = MaterialTheme.typography.bodyMedium,
                        color = frost.textPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.manifest_failed_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(FrostDimens.CardGap)) {
                        TextButton(onClick = actions.onReset) {
                            Text(stringResource(R.string.manifest_retry))
                        }
                    }
                }
        }
    }
}

@Composable
private fun BusyRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.size(FrostDimens.CardGap))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = LocalFrostColors.current.textPrimary,
        )
    }
}

@Composable
private fun CreatedAppCard(
    app: CreatedApp,
    onOpen: (String) -> Unit,
    onDelete: (CreatedApp) -> Unit,
) {
    val frost = LocalFrostColors.current
    FrostCard {
        Text(
            text = app.slug,
            style = MaterialTheme.typography.titleSmall,
            color = frost.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.manifest_created_id, app.id),
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
            fontFamily = FontFamily.Monospace,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(FrostDimens.CardGap)) {
            TextButton(onClick = { onOpen(app.htmlUrl) }) {
                Text(stringResource(R.string.manifest_open_app))
            }
            TextButton(onClick = { onDelete(app) }) {
                Text(stringResource(R.string.manifest_delete_local))
            }
        }
    }
}

@Composable
private fun failureText(failure: ManifestFailure): String =
    when (failure) {
        ManifestFailure.PORT_UNAVAILABLE -> stringResource(R.string.manifest_fail_port)
        ManifestFailure.CALLBACK_TIMEOUT -> stringResource(R.string.manifest_fail_timeout)
        ManifestFailure.STATE_MISMATCH -> stringResource(R.string.manifest_fail_state)
        ManifestFailure.AUTHORIZATION_DENIED -> stringResource(R.string.manifest_fail_denied)
        ManifestFailure.NETWORK -> stringResource(R.string.manifest_fail_network)
        ManifestFailure.EXCHANGE_REJECTED -> stringResource(R.string.manifest_fail_exchange)
        ManifestFailure.STORAGE -> stringResource(R.string.manifest_fail_storage)
        ManifestFailure.CANCELLED -> stringResource(R.string.manifest_fail_cancelled)
    }
