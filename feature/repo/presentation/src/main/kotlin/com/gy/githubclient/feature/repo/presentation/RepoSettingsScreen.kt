/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.components.DangerConfirmRequest
import com.gy.githubclient.core.presentation.components.DangerConfirmSheet
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import org.koin.androidx.compose.koinViewModel

/**
 * 仓库设置页（P-205）：简介 / 可见性 / 归档 / 删除。
 *
 * 危险操作纪律：
 *  - 可见性与归档是**方向性变更**，确认弹窗写清"会变成什么"；
 *  - 删除仓库**不可撤销**，要求用户逐字输入仓库名才允许继续。
 */
@Composable
fun RepoSettingsScreen(
    owner: String,
    name: String,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    viewModel: RepoSettingsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val frost = LocalFrostColors.current
    var confirmDelete by remember { mutableStateOf(false) }
    var typedInput by remember { mutableStateOf("") }

    LaunchedEffect(owner, name) { viewModel.load(owner, name) }

    LaunchedEffect(uiState.success) {
        if (uiState.success == WriteSuccessKind.REPOSITORY_DELETED) {
            viewModel.consumeSuccess()
            onDeleted()
        }
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(FrostDimens.PagePadding),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
            Text(
                stringResource(R.string.repo_settings_title),
                style = MaterialTheme.typography.titleLarge,
                color = frost.textPrimary,
            )
        }
        Spacer(Modifier.height(8.dp))

        if (uiState.loading) {
            CircularProgressIndicator()
        }
        if (uiState.loadFailed) {
            Text(
                stringResource(R.string.repo_settings_load_failed),
                color = frost.danger,
                // 加载失败加 liveRegion，读屏主动播报。
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        OutlinedTextField(
            value = uiState.description,
            onValueChange = viewModel::onDescriptionChange,
            label = { Text(stringResource(R.string.repo_settings_description_label)) },
            placeholder = { Text(stringResource(R.string.repo_settings_description_hint)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            val visibilitySwitchDesc = stringResource(R.string.write_visibility_switch)
            Switch(
                checked = uiState.isPrivate,
                onCheckedChange = viewModel::onPrivateChange,
                // Switch 无自带文字，读屏必须知道它控制可见性（旁边 label 含当前状态）。
                // stringResource 先在组合期取出再进 semantics（见交接报告 5.2 的教训）。
                modifier = Modifier.semantics { contentDescription = visibilitySwitchDesc },
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.repo_settings_visibility_label) + "：" + visibilityLabel(uiState.isPrivate),
                style = MaterialTheme.typography.bodyMedium,
                color = frost.textSecondary,
            )
        }
        Spacer(Modifier.height(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            val archiveSwitchDesc = stringResource(R.string.write_archive_switch)
            Switch(
                checked = uiState.isArchived,
                onCheckedChange = viewModel::onArchivedChange,
                modifier = Modifier.semantics { contentDescription = archiveSwitchDesc },
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.repo_settings_archived_label),
                style = MaterialTheme.typography.bodyMedium,
                color = frost.textSecondary,
            )
        }
        Text(
            stringResource(R.string.repo_settings_archived_hint),
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
        )
        Spacer(Modifier.height(16.dp))

        Button(
            // 危险变更（可见性 / 归档）由 VM 拦成 pendingConfirm，界面只按状态弹确认。
            onClick = { viewModel.save(owner, name) },
            enabled = !uiState.saving && !uiState.deleting,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.repo_settings_save))
        }
        Spacer(Modifier.height(8.dp))

        OutlinedButton(
            onClick = { confirmDelete = true },
            enabled = !uiState.saving && !uiState.deleting,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.repo_settings_delete), color = frost.danger)
        }

        if (uiState.saving || uiState.deleting) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.write_working),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
                // 进行中状态也播报，避免提交期间读屏沉默。
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        uiState.error?.let { error ->
            Spacer(Modifier.height(8.dp))
            Text(
                error.asMessage(),
                color = frost.danger,
                // 保存/删除失败是关键状态更新：liveRegion 保证读屏播报。
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            error.detailOrNull()?.let { detail ->
                Text(detail, style = MaterialTheme.typography.labelSmall, color = frost.textSecondary)
            }
        }
        if (uiState.success == WriteSuccessKind.SETTINGS_SAVED) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.repo_settings_saved),
                color = frost.primaryInk,
                // 保存成功也要播报。
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }

    if (uiState.pendingConfirm) {
        DangerConfirmSheet(
            request =
                DangerConfirmRequest(
                    title = stringResource(R.string.repo_settings_confirm_title),
                    consequences = saveConsequences(uiState),
                    confirmLabel = stringResource(R.string.repo_settings_confirm_action),
                ),
            onConfirm = { viewModel.confirmSave(owner, name) },
            onDismiss = { viewModel.dismissConfirm() },
        )
    }

    if (confirmDelete) {
        DangerConfirmSheet(
            request =
                DangerConfirmRequest(
                    title = stringResource(R.string.repo_settings_delete_title),
                    consequences = stringResource(R.string.repo_settings_delete_consequences),
                    confirmLabel = stringResource(R.string.repo_settings_delete_confirm),
                    requireTypedConfirmation = name,
                ),
            typedInput = typedInput,
            onConfirm = {
                confirmDelete = false
                typedInput = ""
                viewModel.delete(owner, name)
            },
            onDismiss = {
                confirmDelete = false
                typedInput = ""
            },
        )
    }
}

/** 方向性变更的"会发生什么 + 是否可撤销"正文，按当前状态即时生成。 */
@Composable
private fun saveConsequences(state: RepoSettingsUiState): String {
    val lines =
        buildList {
            if (state.visibilityChanged) {
                add(
                    stringResource(
                        R.string.repo_settings_confirm_visibility,
                        visibilityLabel(state.savedIsPrivate),
                        visibilityLabel(state.isPrivate),
                    ),
                )
            }
            if (state.archivedChanged) {
                add(
                    stringResource(
                        if (state.isArchived) {
                            R.string.repo_settings_confirm_archive
                        } else {
                            R.string.repo_settings_confirm_unarchive
                        },
                    ),
                )
            }
            add(stringResource(R.string.repo_settings_confirm_reversible))
        }
    return lines.joinToString("\n")
}

/** 可见性状态 → 文案（公开 / 私有）。 */
@Composable
private fun visibilityLabel(isPrivate: Boolean): String =
    stringResource(
        if (isPrivate) R.string.repo_settings_visibility_private else R.string.repo_settings_visibility_public,
    )
