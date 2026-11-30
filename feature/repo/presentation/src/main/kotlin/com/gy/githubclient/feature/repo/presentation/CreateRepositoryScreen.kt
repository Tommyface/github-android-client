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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import org.koin.androidx.compose.koinViewModel

/**
 * 新建仓库页（P-205）。
 *
 * 创建**不可幂等**（失败不自动重试），因此按钮在提交期间禁用，避免重复建库。
 */
@Composable
fun CreateRepositoryScreen(
    onBack: () -> Unit,
    onCreated: (String) -> Unit,
    viewModel: CreateRepositoryViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val frost = LocalFrostColors.current

    LaunchedEffect(uiState.createdFullName) {
        uiState.createdFullName?.let(onCreated)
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
                stringResource(R.string.create_repo_title),
                style = MaterialTheme.typography.titleLarge,
                color = frost.textPrimary,
            )
        }
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = uiState.name,
            onValueChange = viewModel::onNameChange,
            label = { Text(stringResource(R.string.create_repo_name_label)) },
            placeholder = { Text(stringResource(R.string.create_repo_name_hint)) },
            singleLine = true,
            isError = uiState.nameError != null,
            supportingText = {
                uiState.nameError?.let { reason ->
                    Text(
                        reason.asMessage(),
                        // 校验错误加 liveRegion，读屏在出错时主动播报。
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = uiState.description,
            onValueChange = viewModel::onDescriptionChange,
            label = { Text(stringResource(R.string.create_repo_description_label)) },
            isError = uiState.descriptionError != null,
            supportingText = {
                uiState.descriptionError?.let { reason ->
                    Text(
                        reason.asMessage(),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            val privateSwitchDesc = stringResource(R.string.write_private_repo_switch)
            // Switch 自身没有文字，读屏时必须说明它控制什么。
            // stringResource 不能进 semantics lambda（非 composable 上下文，见交接报告 5.2），先在组合期取出。
            Switch(
                checked = uiState.isPrivate,
                onCheckedChange = viewModel::onPrivateChange,
                modifier =
                    Modifier.semantics {
                        contentDescription = privateSwitchDesc
                    },
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.create_repo_private_label),
                style = MaterialTheme.typography.bodyMedium,
                color = frost.textSecondary,
            )
        }
        Spacer(Modifier.height(16.dp))

        Button(
            onClick = viewModel::submit,
            enabled = !uiState.submitting,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.create_repo_submit))
        }

        uiState.error?.let { error ->
            Spacer(Modifier.height(8.dp))
            Text(
                error.asMessage(),
                color = frost.danger,
                // 提交失败是关键状态更新：liveRegion 保证读屏播报。
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            error.detailOrNull()?.let { detail ->
                Text(detail, style = MaterialTheme.typography.labelSmall, color = frost.textSecondary)
            }
        }
        uiState.createdFullName?.let { fullName ->
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.create_repo_created, fullName),
                color = frost.primaryInk,
                // 创建成功也要播报，不能只靠视觉上的主色文字。
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
