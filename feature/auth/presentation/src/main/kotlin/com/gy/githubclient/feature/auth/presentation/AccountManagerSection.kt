/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.presentation

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostLevel
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import org.koin.androidx.compose.koinViewModel

/**
 * 设置页「账号管理」卡片：账号列表 / 当前活跃标识 / 切换 / 移除 / 添加账号入口。
 * 活跃标识与切换动作由数据层广播（AuthState 变化驱动全 app 数据层跟随）。
 *
 * @param onAddAccount 进入「添加账号」登录页（已登录时仍可追加）。
 */
@Composable
fun AccountManagerSection(
    onAddAccount: () -> Unit,
    viewModel: AccountManagerViewModel = koinViewModel(),
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val frost = LocalFrostColors.current
    val context = LocalContext.current
    var toastMessage by remember { mutableStateOf<AccountMessage?>(null) }

    LaunchedEffect(Unit) {
        // 实际生效由 AuthState 广播驱动全 app；这里只把一次性回执送入 Toast。
        viewModel.messages.collect { toastMessage = it }
    }

    toastMessage?.let { message ->
        val text = message.asText()
        LaunchedEffect(message) {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            toastMessage = null
        }
    }

    FrostCard {
        Text(
            text = stringResource(R.string.settings_section_accounts),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = frost.textPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_accounts_hint),
            style = MaterialTheme.typography.labelSmall,
            color = frost.textSecondary,
        )
        Spacer(Modifier.height(8.dp))

        val others = accounts.filterNot { it.isActive }
        if (others.isEmpty() && accounts.none { it.isActive }) {
            Text(
                text = stringResource(R.string.settings_accounts_empty),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                accounts.forEach { account ->
                    AccountRow(
                        login = account.login,
                        isActive = account.isActive,
                        onSwitch = { viewModel.switch(account.login) },
                        onRemove = { viewModel.remove(account.login) },
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        SettingsActionChip(
            label = stringResource(R.string.settings_accounts_add),
            onClick = onAddAccount,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.settings_accounts_added_hint),
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
        )
    }
}

/** 单条账号行：login + 当前标识 + 切换/移除按钮。 */
@Composable
private fun AccountRow(
    login: String,
    isActive: Boolean,
    onSwitch: () -> Unit,
    onRemove: () -> Unit,
) {
    val frost = LocalFrostColors.current
    Row(
        modifier = Modifier.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = login,
            style = MaterialTheme.typography.bodyMedium,
            color = frost.textPrimary,
            modifier = Modifier.weight(1f),
        )
        if (isActive) {
            Text(
                text = stringResource(R.string.settings_accounts_active),
                style = MaterialTheme.typography.labelSmall,
                color = frost.primaryInk,
            )
        } else {
            SettingsActionChip(
                label = stringResource(R.string.settings_accounts_switch),
                onClick = onSwitch,
            )
            SettingsActionChip(
                label = stringResource(R.string.settings_accounts_remove),
                onClick = onRemove,
                destructive = true,
            )
        }
    }
}

/** 复用设置页的胶囊样式；destructive 变体用警示色文字。 */
@Composable
internal fun SettingsActionChip(
    label: String,
    onClick: () -> Unit,
    destructive: Boolean = false,
) {
    val frost = LocalFrostColors.current
    androidx.compose.material3.FilterChip(
        selected = false,
        onClick = onClick,
        label = {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (destructive) frost.danger else frost.textSecondary,
            )
        },
        colors =
            androidx.compose.material3.FilterChipDefaults.filterChipColors(
                containerColor = frost.fill(FrostLevel.L2),
                labelColor = frost.textSecondary,
            ),
    )
}
