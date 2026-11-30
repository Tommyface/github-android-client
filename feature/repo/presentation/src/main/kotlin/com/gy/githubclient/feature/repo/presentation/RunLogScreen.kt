/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import org.koin.androidx.compose.koinViewModel

/**
 * Actions Run 日志页（v0.14.0 A5）：先列该 run 的 jobs（可翻页），
 * 点开某个 job 按需拉取纯文本日志（已在数据层脱敏）。
 * 单个 job 日志失败降级为可重试错误，不影响其它 job 与列表。
 */
@Suppress("LongParameterList")
@Composable
fun RunLogScreen(
    owner: String,
    name: String,
    runId: Long,
    runNumber: Int,
    onBack: () -> Unit = {},
    viewModel: RunLogViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(owner, name, runId) { viewModel.init(owner, name, runId) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
            Text(
                stringResource(R.string.actions_log_title, runNumber),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
        }

        uiState.error?.let { error ->
            FrostCard {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.actions_log_jobs_load_failed, error.cause.asText()),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { viewModel.dismissError() }) {
                        Text(stringResource(R.string.repo_common_close))
                    }
                }
            }
        }

        if (uiState.isLoading) {
            Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!uiState.isLoading && uiState.jobs.isEmpty() && uiState.error == null) {
                item {
                    Text(
                        stringResource(R.string.actions_log_empty_jobs),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalFrostColors.current.textTertiary,
                    )
                }
            }
            items(uiState.jobs, key = { it.id }) { job ->
                val expanded = uiState.expandedJobId == job.id
                // 说明文字先在组合期取好：semantics 的 lambda 不是 composable 上下文。
                val openLogDescription = stringResource(R.string.actions_log_open_desc, job.name)
                val statusText = stringResource(runStatusLabelRes(job.normalizedStatus))
                val conclusionText = stringResource(checkConclusionLabelRes(job.normalizedConclusion))
                FrostCard(
                    onClick = { viewModel.toggleJobLog(job.id) },
                ) {
                    Column(
                        Modifier
                            .padding(12.dp)
                            // 这张卡片的动作是"展开/收起日志"，读屏用户需要被明确告知。
                            .semantics { contentDescription = openLogDescription },
                    ) {
                        Text(job.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "$statusText · $conclusionText",
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalFrostColors.current.textTertiary,
                        )
                        if (expanded) {
                            when {
                                uiState.isLogLoading -> {
                                    Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator()
                                    }
                                }

                                uiState.logError != null -> {
                                    // 降级：只影响这一个 job，提供重试入口。
                                    val logError = uiState.logError ?: return@Column
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            stringResource(
                                                R.string.actions_log_load_failed,
                                                logError.cause.asText(),
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = { viewModel.retryJobLog(job.id) }) {
                                            Text(stringResource(R.string.actions_log_retry))
                                        }
                                    }
                                }

                                uiState.logContent != null -> {
                                    Text(
                                        // 日志内容来自网络层数据，不做截断以外的加工；
                                        // 横向滚动保留原始行，等宽字体保证对齐可读。
                                        uiState.logContent.orEmpty(),
                                        style =
                                            MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                            ),
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (uiState.hasMore) {
                item {
                    TextButton(
                        onClick = { viewModel.loadMoreJobs() },
                        enabled = !uiState.isLoadingMore,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(
                                if (uiState.isLoadingMore) {
                                    R.string.repo_common_loading_more
                                } else {
                                    R.string.repo_common_load_more
                                },
                            ),
                        )
                    }
                }
            }
        }
    }
}
