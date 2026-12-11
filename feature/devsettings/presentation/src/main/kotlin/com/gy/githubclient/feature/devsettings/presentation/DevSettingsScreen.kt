/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import com.gy.githubclient.feature.devsettings.domain.model.AppInstallation
import com.gy.githubclient.feature.devsettings.domain.model.GpgKey
import com.gy.githubclient.feature.devsettings.domain.model.SshKey
import org.koin.androidx.compose.koinViewModel

/** 待确认的删除目标：id + 是否为 SSH 公钥。 */
private data class PendingDelete(
    val keyId: Long,
    val isSsh: Boolean,
)

/**
 * 开发者设置页：SSH 公钥、GPG 公钥、已安装 GitHub App。三类都走 REST，无网页跳转。
 */
@Composable
fun DevSettingsScreen(
    onBack: () -> Unit,
    onOpenPatTemplates: () -> Unit,
    onOpenInstallation: (Long, String) -> Unit,
    onOpenManifestFlow: () -> Unit,
    viewModel: DevSettingsViewModel = koinViewModel(),
) {
    // 无 API 的那部分（细粒度 PAT、OAuth App）只能交给网页端，这里统一开浏览器。
    val uriHandler = LocalUriHandler.current
    val openWebSettings = { uriHandler.openUri("https://github.com/settings/keys") }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }
    var showAddSsh by remember { mutableStateOf(false) }
    var showAddGpg by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<DevSettingsMessage?>(null) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message = it }
    }

    val messageText = message?.asText()
    LaunchedEffect(messageText) {
        val text = messageText ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        message = null
    }

    FrostPageBackground {
        Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
            DevSettingsHeader(
                onBack = onBack,
                onRefresh = viewModel::refresh,
                refreshing = uiState.isLoading,
            )
            Spacer(Modifier.height(FrostDimens.SectionGap))
            when {
                uiState.isLoading -> LoadingBlock()
                uiState.loadFailed ->
                    FailedBlock(
                        onRetry = viewModel::refresh,
                        onOpenWebSettings = openWebSettings,
                    )
                else ->
                    DevSettingsList(
                        state = uiState,
                        onRequestDelete = { keyId, isSsh -> pendingDelete = PendingDelete(keyId, isSsh) },
                        onOpenWebSettings = openWebSettings,
                        onAddSshKey = { showAddSsh = true },
                        onAddGpgKey = { showAddGpg = true },
                        onOpenPatTemplates = onOpenPatTemplates,
                        onOpenInstallation = onOpenInstallation,
                        onOpenManifestFlow = onOpenManifestFlow,
                    )
            }
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            SnackbarHost(hostState = snackbarHostState)
        }
    }

    AddSshKeyDialogs(
        showSsh = showAddSsh,
        showGpg = showAddGpg,
        submitting = uiState.isSubmitting,
        onDismissSsh = { showAddSsh = false },
        onDismissGpg = { showAddGpg = false },
        onConfirmSsh = { title, key ->
            viewModel.addSshKey(title, key)
            showAddSsh = false
        },
        onConfirmGpg = { armored ->
            viewModel.addGpgKey(armored)
            showAddGpg = false
        },
    )

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = {
                Text(
                    stringResource(
                        if (target.isSsh) {
                            R.string.devsettings_delete_ssh_title
                        } else {
                            R.string.devsettings_delete_gpg_title
                        },
                    ),
                )
            },
            text = { Text(stringResource(R.string.devsettings_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteKey(target.keyId, target.isSsh)
                        pendingDelete = null
                    },
                ) {
                    Text(stringResource(R.string.devsettings_delete))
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

@Suppress("LongParameterList") // Composable 回调平铺签名，沿用项目既有组件先例
@Composable
private fun AddSshKeyDialogs(
    showSsh: Boolean,
    showGpg: Boolean,
    submitting: Boolean,
    onDismissSsh: () -> Unit,
    onDismissGpg: () -> Unit,
    onConfirmSsh: (String, String) -> Unit,
    onConfirmGpg: (String) -> Unit,
) {
    if (showSsh) {
        AddKeyDialog(
            submitting = submitting,
            title = stringResource(R.string.devsettings_add_ssh_title),
            bodyLabel = stringResource(R.string.devsettings_key_body_label),
            bodyHint = stringResource(R.string.devsettings_ssh_key_hint),
            withTitleField = true,
            isValid = { title, body ->
                title.isNotBlank() && (body.startsWith("ssh-") || body.startsWith("ecdsa-"))
            },
            onDismiss = onDismissSsh,
            onConfirm = onConfirmSsh,
        )
    }
    if (showGpg) {
        AddKeyDialog(
            submitting = submitting,
            title = stringResource(R.string.devsettings_add_gpg_title),
            bodyLabel = stringResource(R.string.devsettings_gpg_key_label),
            bodyHint = stringResource(R.string.devsettings_gpg_key_hint),
            withTitleField = false,
            isValid = { _, body -> body.startsWith("-----BEGIN PGP PUBLIC KEY BLOCK-----") },
            onDismiss = onDismissGpg,
            onConfirm = { _, body -> onConfirmGpg(body) },
        )
    }
}

/**
 * 新增公钥的统一对话框：SSH 需要「标题 + 公钥」，GPG 只需 armored 公钥。
 *
 * 格式只在本地做「明显不像」的前缀判断，真正的合法性由 GitHub 返回 422 兜底——
 * 前后缀规则会随算法演进变，客户端不适合当校验权威。
 */
@Suppress("LongParameterList") // 对话框字段较多，参数对象化收益低于可读性损失
@Composable
private fun AddKeyDialog(
    submitting: Boolean,
    title: String,
    bodyLabel: String,
    bodyHint: String,
    withTitleField: Boolean,
    isValid: (String, String) -> Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var titleText by remember { mutableStateOf("") }
    var bodyText by remember { mutableStateOf("") }
    val trimmedBody = bodyText.trim()
    val ok = isValid(titleText.trim(), trimmedBody)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(FrostDimens.CardGap)) {
                if (withTitleField) {
                    OutlinedTextField(
                        value = titleText,
                        onValueChange = { titleText = it },
                        label = { Text(stringResource(R.string.devsettings_key_title_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = bodyText,
                    onValueChange = { bodyText = it },
                    label = { Text(bodyLabel) },
                    placeholder = { Text(bodyHint) },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (trimmedBody.isNotEmpty() && !ok) {
                    Text(
                        text = stringResource(R.string.devsettings_key_invalid),
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalFrostColors.current.danger,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(titleText.trim(), trimmedBody) },
                enabled = ok && !submitting,
            ) {
                Text(stringResource(R.string.devsettings_add_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.devsettings_cancel))
            }
        },
    )
}

@Composable
private fun DevSettingsHeader(
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    refreshing: Boolean,
) {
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
                text = stringResource(R.string.devsettings_title),
                style = MaterialTheme.typography.titleLarge,
                color = LocalFrostColors.current.textPrimary,
            )
            Text(
                text = stringResource(R.string.devsettings_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = LocalFrostColors.current.textSecondary,
            )
        }
        TextButton(onClick = onRefresh, enabled = !refreshing) {
            Text(stringResource(R.string.devsettings_refresh))
        }
    }
}

@Composable
private fun LoadingBlock() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun FailedBlock(
    onRetry: () -> Unit,
    onOpenWebSettings: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.devsettings_load_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalFrostColors.current.textSecondary,
        )
        Spacer(Modifier.height(FrostDimens.SectionGap))
        Button(onClick = onRetry) {
            Text(stringResource(R.string.devsettings_retry))
        }
        TextButton(onClick = onOpenWebSettings) {
            Text(stringResource(R.string.devsettings_web_only_action))
        }
    }
}

@Suppress("LongParameterList") // Composable 事件回调平铺签名，沿用项目既有组件先例
@Composable
private fun DevSettingsList(
    state: DevSettingsUiState,
    onRequestDelete: (Long, Boolean) -> Unit,
    onOpenWebSettings: () -> Unit,
    onAddSshKey: () -> Unit,
    onAddGpgKey: () -> Unit,
    onOpenPatTemplates: () -> Unit,
    onOpenInstallation: (Long, String) -> Unit,
    onOpenManifestFlow: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(FrostDimens.CardGap),
        contentPadding = PaddingValues(bottom = FrostDimens.PagePadding),
    ) {
        item {
            SectionHeader(
                text = stringResource(R.string.devsettings_ssh_section),
                actionLabel = stringResource(R.string.devsettings_add),
                onAction = onAddSshKey,
            )
        }
        if (state.sshKeys.isEmpty()) {
            item { EmptyHint(stringResource(R.string.devsettings_ssh_empty)) }
        } else {
            items(state.sshKeys, key = { "ssh-${it.id}" }) { key ->
                SshKeyCard(
                    key = key,
                    busy = state.busyKeyId == key.id,
                    onDelete = { onRequestDelete(key.id, true) },
                )
            }
        }

        item {
            SectionHeader(
                text = stringResource(R.string.devsettings_gpg_section),
                actionLabel = stringResource(R.string.devsettings_add),
                onAction = onAddGpgKey,
            )
        }
        if (state.gpgKeys.isEmpty()) {
            item { EmptyHint(stringResource(R.string.devsettings_gpg_empty)) }
        } else {
            items(state.gpgKeys, key = { "gpg-${it.id}" }) { key ->
                GpgKeyCard(
                    key = key,
                    busy = state.busyKeyId == key.id,
                    onDelete = { onRequestDelete(key.id, false) },
                )
            }
        }

        item { SectionHeader(stringResource(R.string.devsettings_apps_section)) }
        if (state.installations.isEmpty()) {
            item { EmptyHint(stringResource(R.string.devsettings_apps_empty)) }
        } else {
            items(state.installations, key = { "app-${it.id}" }) { app ->
                InstallationCard(app = app, onClick = { onOpenInstallation(app.id, app.appSlug) })
            }
        }

        item {
            CardText(
                text = stringResource(R.string.devsettings_web_only_hint),
                modifier = Modifier.padding(top = FrostDimens.SectionGap),
            )
            TextButton(onClick = onOpenWebSettings) {
                Text(stringResource(R.string.devsettings_web_only_action))
            }
        }

        // P2：细粒度 PAT 没有创建 API，但创建页支持链接预填，这里进模板页。
        item {
            FrostCard {
                Text(
                    text = stringResource(R.string.devsettings_pat_entry),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalFrostColors.current.textPrimary,
                )
                Spacer(Modifier.height(4.dp))
                CardText(text = stringResource(R.string.devsettings_pat_entry_hint))
                TextButton(onClick = onOpenPatTemplates) {
                    Text(stringResource(R.string.devsettings_pat_entry))
                }
            }
        }

        // P1 真身：GitHub App Manifest Flow（本机回环回调版）。
        item {
            FrostCard {
                Text(
                    text = stringResource(R.string.devsettings_manifest_entry),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalFrostColors.current.textPrimary,
                )
                Spacer(Modifier.height(4.dp))
                CardText(text = stringResource(R.string.devsettings_manifest_entry_hint))
                TextButton(onClick = onOpenManifestFlow) {
                    Text(stringResource(R.string.devsettings_manifest_entry))
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = FrostDimens.SectionGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            color = LocalFrostColors.current.textSecondary,
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(text = actionLabel, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    FrostCard {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = LocalFrostColors.current.textSecondary,
        )
    }
}

@Composable
private fun CardText(
    text: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = LocalFrostColors.current.textSecondary,
        fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
        maxLines = if (mono) 2 else Int.MAX_VALUE,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun DeleteAction(busy: Boolean, onDelete: () -> Unit) {
    if (busy) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp))
    } else {
        IconButton(onClick = onDelete) {
            Text(
                text = stringResource(R.string.devsettings_delete),
                style = MaterialTheme.typography.labelMedium,
                color = LocalFrostColors.current.danger,
            )
        }
    }
}

@Composable
private fun SshKeyCard(
    key: SshKey,
    busy: Boolean,
    onDelete: () -> Unit,
) {
    FrostCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = key.title.ifBlank { key.publicKey.take(24) },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalFrostColors.current.textPrimary,
            )
            DeleteAction(busy = busy, onDelete = onDelete)
        }
        CardText(text = key.publicKey, mono = true)
        key.createdAt?.let { CardText(text = stringResource(R.string.devsettings_created_at, it)) }
    }
}

@Composable
private fun GpgKeyCard(
    key: GpgKey,
    busy: Boolean,
    onDelete: () -> Unit,
) {
    FrostCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = key.name ?: key.keyId,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalFrostColors.current.textPrimary,
            )
            DeleteAction(busy = busy, onDelete = onDelete)
        }
        CardText(
            text = if (key.emails.isEmpty()) key.keyId else "${key.keyId} · ${key.emails.joinToString()}",
        )
        key.createdAt?.let { CardText(text = stringResource(R.string.devsettings_created_at, it)) }
    }
}

@Composable
private fun InstallationCard(
    app: AppInstallation,
    onClick: () -> Unit,
) {
    FrostCard(onClick = onClick) {
        Text(
            text = app.appSlug,
            style = MaterialTheme.typography.bodyMedium,
            color = LocalFrostColors.current.textPrimary,
        )
        CardText(
            text =
                app.accountLogin + " · " +
                    stringResource(
                        if (app.repositorySelection == "all") {
                            R.string.devsettings_repo_scope_all
                        } else {
                            R.string.devsettings_repo_scope_selected
                        },
                    ),
        )
    }
}

@Composable
private fun DevSettingsMessage.asText(): String =
    when (this) {
        DevSettingsMessage.ADDED -> stringResource(R.string.devsettings_added)
        DevSettingsMessage.ADD_FAILED -> stringResource(R.string.devsettings_add_failed)
        DevSettingsMessage.DELETED -> stringResource(R.string.devsettings_deleted)
        DevSettingsMessage.DELETE_FAILED -> stringResource(R.string.devsettings_delete_failed)
        DevSettingsMessage.LOAD_FAILED -> stringResource(R.string.devsettings_load_failed)
    }
