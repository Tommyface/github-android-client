/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.repo.domain.model.RunArtifact
import org.koin.androidx.compose.koinViewModel

/**
 * Actions Run 列表页（v0.14.0 A3）：只读展示 workflow run 列表 + 状态/结论，
 * 点条目跳浏览器打开 run 详情（日志在网页查看，不臆造日志 API）。
 */
@Composable
fun ActionsScreen(
    owner: String,
    name: String,
    onBack: () -> Unit = {},
    onOpenRunLog: (runId: Long, runNumber: Int) -> Unit = { _, _ -> },
    viewModel: ActionsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(owner, name) { viewModel.init(owner, name) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
            Text("$owner/$name · Actions", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        }

        uiState.error?.let { error ->
            FrostCard {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.actions_load_failed, error.cause.asText()),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { viewModel.dismissError() }) { Text(stringResource(R.string.repo_common_close)) }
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
            if (!uiState.isLoading && uiState.runs.isEmpty() && uiState.error == null) {
                item {
                    Text(
                        stringResource(R.string.actions_empty_runs),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalFrostColors.current.textTertiary,
                    )
                }
            }
            items(uiState.runs, key = { it.id }) { run ->
                // 说明文字先在组合期取好：semantics 的 lambda 不是 composable 上下文。
                val openRunDescription = stringResource(R.string.actions_open_run_desc, run.runNumber, run.name)
                val viewLogDescription = stringResource(R.string.actions_view_log_desc, run.runNumber, run.name)
                val statusText = stringResource(runStatusLabelRes(run.normalizedStatus))
                val conclusionText = stringResource(checkConclusionLabelRes(run.normalizedConclusion))
                FrostCard(
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(run.htmlUrl)))
                    },
                ) {
                    Column(
                        Modifier
                            .padding(12.dp)
                            // 这张卡片的动作是"在浏览器打开"，正文里没有这句，
                            // 读屏用户需要被明确告知点了会发生什么。
                            .semantics { contentDescription = openRunDescription },
                    ) {
                        Text("#${run.runNumber} ${run.name}", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "$statusText · $conclusionText · ${run.event}",
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalFrostColors.current.textTertiary,
                        )
                        Text(
                            "${run.headBranch} @ ${run.shortSha}",
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalFrostColors.current.textTertiary,
                        )
                        // 日志入口：进 RunLogScreen，按需拉取已脱敏的 job 日志。
                        TextButton(
                            onClick = { onOpenRunLog(run.id, run.runNumber) },
                            modifier =
                                Modifier.semantics { contentDescription = viewLogDescription },
                        ) {
                            Text(stringResource(R.string.actions_view_log))
                        }
                        // 产物入口：列出这次运行的 artifact，可直接下载解压装 APK（M20）。
                        TextButton(onClick = { viewModel.showArtifacts(run) }) {
                            Text(stringResource(R.string.actions_view_artifacts))
                        }
                    }
                }
            }
            if (uiState.hasMore) {
                item {
                    TextButton(
                        onClick = { viewModel.loadMore() },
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

        // 产物面板（M20）：列表 + 一键下载解压安装。
        uiState.artifactsRunNumber?.let { runNumber ->
            ArtifactsDialog(
                model =
                    ArtifactsPanelModel(
                        runNumber = runNumber,
                        artifacts = uiState.artifacts,
                        loading = uiState.artifactsLoading,
                        installingId = uiState.installingArtifactId,
                        notice = uiState.artifactNotice,
                    ),
                onInstall = viewModel::installArtifact,
                onDismissNotice = viewModel::consumeArtifactNotice,
                onDismiss = viewModel::dismissArtifacts,
            )
        }
    }
}

/**
 * 产物面板的只读快照（M20）。
 *
 * 参数收成一个对象不是为了少写几个关键字：`ArtifactsDialog` 原本 8 个参数，
 * 超过 detekt 的 6 个阈值，也很难一眼看出哪几个是一起变的。
 * 回调单独留在函数签名上——放进 data class 会让每次重组都生成"新状态"，
 * 破坏 Compose 的相等性判断。
 */
private data class ArtifactsPanelModel(
    val runNumber: Int,
    val artifacts: List<RunArtifact>,
    val loading: Boolean,
    val installingId: Long?,
    val notice: ArtifactNotice?,
)

/**
 * 产物面板（M20）。
 *
 * 交互约束：
 * - 过期产物（GitHub 已按保留期清理）下载按钮置灰并说明原因，不让用户点了才报错；
 * - 同一时刻只允许一个产物在下载，避免多个 zip 解出同名 APK 互相覆盖；
 * - 失败原因直接展示服务端/安装守卫给的可读文案，不吞成"未知错误"。
 */
@Composable
private fun ArtifactsDialog(
    model: ArtifactsPanelModel,
    onInstall: (RunArtifact) -> Unit,
    onDismissNotice: () -> Unit,
    onDismiss: () -> Unit,
) {
    val frost = LocalFrostColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.actions_artifacts_title, model.runNumber)) },
        text = {
            Column {
                when {
                    model.loading -> CircularProgressIndicator(modifier = Modifier.height(24.dp))
                    model.artifacts.isEmpty() ->
                        Text(
                            stringResource(R.string.actions_artifacts_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = frost.textTertiary,
                        )

                    else ->
                        model.artifacts.forEach { artifact ->
                            ArtifactRow(
                                artifact = artifact,
                                installing = model.installingId == artifact.id,
                                anyInstalling = model.installingId != null,
                                onInstall = onInstall,
                            )
                        }
                }
                model.notice?.let {
                    val noticeText =
                        when (it) {
                            ArtifactNotice.LoadFailed ->
                                stringResource(R.string.actions_artifact_notice_load_failed)
                            ArtifactNotice.Expired ->
                                stringResource(R.string.actions_artifact_notice_expired)
                            ArtifactNotice.Launched ->
                                stringResource(R.string.actions_artifact_notice_launched)
                            is ArtifactNotice.Failed -> it.message
                        }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        noticeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.danger,
                        modifier = Modifier.clickable(onClick = onDismissNotice),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.actions_artifacts_close)) }
        },
    )
}

@Composable
private fun ArtifactRow(
    artifact: RunArtifact,
    installing: Boolean,
    anyInstalling: Boolean,
    onInstall: (RunArtifact) -> Unit,
) {
    val frost = LocalFrostColors.current
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(artifact.name, style = MaterialTheme.typography.bodySmall)
        Text(
            buildString {
                append(artifact.readableSize)
                if (artifact.expired) append(stringResource(R.string.actions_artifact_expired))
            },
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
        )
        TextButton(
            enabled = !artifact.expired && !anyInstalling,
            onClick = { onInstall(artifact) },
        ) {
            Text(
                stringResource(
                    if (installing) R.string.actions_artifact_installing else R.string.actions_artifact_install,
                ),
            )
        }
    }
}
