/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.profile.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import org.koin.androidx.compose.koinViewModel

/** 个人动态页（v0.10.0 N4）：公开事件流，含 PushEvent 的分支与 head 摘要。 */
@Composable
fun ActivityScreen(
    onBack: () -> Unit = {},
    viewModel: ActivityViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val frost = LocalFrostColors.current

    Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            Text(
                stringResource(R.string.activity_title),
                style = MaterialTheme.typography.headlineSmall,
                color = frost.textPrimary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = viewModel::load) { Text(stringResource(R.string.refresh)) }
        }
        Spacer(Modifier.height(FrostDimens.SectionGap))

        when {
            state.isLoading && state.events.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }

            state.message != null && state.events.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        state.message.asText(),
                        color = frost.danger,
                        // 错误是状态更新：加 liveRegion 让读屏主动播报（同 LoginScreen 做法）。
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }

            state.events.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.activity_empty),
                        color = frost.textSecondary,
                        // 空态也要让读屏知道"没有内容"，不能沉默。
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }

            else -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.events, key = { it.id }) { event ->
                        FrostCard {
                            Text(
                                event.displayText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = frost.textPrimary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                event.createdAt,
                                style = MaterialTheme.typography.labelSmall,
                                color = frost.textTertiary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 语义消息 → 文案（界面层负责"怎么说"）。
 */
@Composable
private fun ActivityMessage?.asText(): String =
    when (this) {
        null -> ""
        is ActivityMessage.NoProfile -> stringResource(R.string.no_profile)
        is ActivityMessage.Error ->
            when (kind) {
                ActivityErrorKind.UNAUTHORIZED -> stringResource(R.string.error_unauthorized)
                ActivityErrorKind.RATE_LIMITED -> stringResource(R.string.error_rate_limited)
                ActivityErrorKind.NOT_FOUND -> stringResource(R.string.error_not_found)
                ActivityErrorKind.NETWORK -> stringResource(R.string.error_network, detail.orEmpty())
                ActivityErrorKind.HTTP -> stringResource(R.string.error_http, code ?: 0)
                ActivityErrorKind.UNKNOWN -> stringResource(R.string.error_unknown_detail, detail.orEmpty())
            }
    }
