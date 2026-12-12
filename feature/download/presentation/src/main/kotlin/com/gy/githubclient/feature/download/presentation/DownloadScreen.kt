/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.presentation

import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostLevel
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.download.domain.model.DownloadStatus
import com.gy.githubclient.feature.download.domain.model.DownloadTask
import com.gy.githubclient.platform.apkinstall.InstallGuard
import org.koin.androidx.compose.koinViewModel
import java.io.File

/** 下载管理页：任务列表 + 进度 + 取消/重试/打开/删除 + 镜像设置入口。 */
@Composable
fun DownloadScreen(
    onOpenMirrorSettings: () -> Unit = {},
    viewModel: DownloadViewModel = koinViewModel(),
) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val frost = LocalFrostColors.current

    Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
        // 标题由外壳通栏绘制（nav_title_downloads）；页面里只留「镜像设置」入口与统计。
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onOpenMirrorSettings) { Text(stringResource(R.string.mirror_settings)) }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.stats, stats.active, stats.done, stats.failed),
            style = MaterialTheme.typography.labelMedium,
            color = frost.textSecondary,
        )
        if (stats.done + stats.failed > 0) {
            TextButton(onClick = viewModel::onClearCompleted) { Text(stringResource(R.string.clear_completed)) }
        }
        Spacer(Modifier.height(8.dp))

        if (tasks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(R.string.empty_tasks),
                        style = MaterialTheme.typography.bodyMedium,
                        color = frost.textTertiary,
                    )
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = viewModel::onCleanupOrphanNotifications) {
                        Text(stringResource(R.string.cleanup_orphan_notifications))
                    }
                }
            }
            return@Column
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(FrostDimens.CardGap)) {
            items(tasks, key = { it.id }) { task ->
                DownloadTaskCard(
                    task = task,
                    actions =
                        TaskActions(
                            onCancel = { viewModel.onCancel(task.id) },
                            onRetry = { viewModel.onRetry(task.id) },
                            onRemove = { viewModel.onRemove(task.id) },
                            onOpen = { task.filePath?.let { openFile(context, it, task.request.fileName) } },
                            onInstall = { task.filePath?.let { installApk(context, it) } },
                        ),
                )
            }
        }
    }
}

/** 下载卡片上的操作回调（用数据类承载，避免长参数列表）。 */
private data class TaskActions(
    val onCancel: () -> Unit,
    val onRetry: () -> Unit,
    val onRemove: () -> Unit,
    val onOpen: () -> Unit,
    val onInstall: () -> Unit,
)

@Composable
@Suppress("CyclomaticComplexMethod")
private fun DownloadTaskCard(
    task: DownloadTask,
    actions: TaskActions,
) {
    val frost = LocalFrostColors.current
    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            Text(task.request.fileName, style = MaterialTheme.typography.titleSmall, color = frost.textPrimary)
            Spacer(Modifier.height(2.dp))
            Text(
                task.request.repoOwner?.let { "$it/${task.request.repoName} · ${task.request.releaseTag}" }
                    ?: task.request.url,
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
                maxLines = 1,
            )
            Spacer(Modifier.height(8.dp))

            when (task.status) {
                DownloadStatus.DOWNLOADING,
                DownloadStatus.QUEUED,
                -> {
                    LinearProgressIndicator(
                        progress = { (task.safePercent ?: 0) / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = frost.primary,
                        trackColor = frost.fill(FrostLevel.L2),
                    )
                    Spacer(Modifier.height(4.dp))
                    val statusText =
                        stringResource(
                            when (task.status) {
                                DownloadStatus.QUEUED -> R.string.status_queued
                                DownloadStatus.DOWNLOADING -> R.string.status_downloading
                                DownloadStatus.PAUSED -> R.string.status_paused
                                DownloadStatus.DONE -> R.string.status_done
                                DownloadStatus.FAILED -> R.string.status_failed
                                DownloadStatus.CANCELLED -> R.string.status_cancelled
                            },
                        )
                    Text(
                        task.mirrorName?.let {
                            stringResource(R.string.status_line_mirror, statusText, task.safePercent ?: 0, it)
                        } ?: stringResource(R.string.status_line, statusText, task.safePercent ?: 0),
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.textSecondary,
                    )
                }

                DownloadStatus.DONE -> {
                    Text(
                        stringResource(R.string.done_line, formatSize(task.bytesDownloaded)),
                        style = MaterialTheme.typography.labelMedium,
                        color = frost.stateSuccess,
                        // 完成同样是关键状态变化，主动朗读。
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }

                DownloadStatus.FAILED -> {
                    Text(
                        stringResource(R.string.failed_line, task.error ?: stringResource(R.string.unknown_error)),
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.danger,
                        // 下载失败是关键状态变化，需主动朗读。
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }

                DownloadStatus.CANCELLED -> {
                    Text(
                        stringResource(R.string.status_cancelled_state),
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.textTertiary,
                    )
                }

                DownloadStatus.PAUSED -> {
                    Text(
                        stringResource(R.string.status_paused_state),
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.textSecondary,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            Row {
                when (task.status) {
                    DownloadStatus.DOWNLOADING,
                    DownloadStatus.QUEUED,
                    -> TextButton(onClick = actions.onCancel) { Text(stringResource(R.string.cancel)) }

                    DownloadStatus.FAILED,
                    DownloadStatus.CANCELLED,
                    -> {
                        TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.retry)) }
                        TextButton(onClick = actions.onRemove) { Text(stringResource(R.string.delete)) }
                    }

                    DownloadStatus.DONE -> {
                        TextButton(onClick = actions.onOpen) { Text(stringResource(R.string.open)) }
                        if (task.request.fileName.endsWith(".apk", ignoreCase = true)) {
                            TextButton(onClick = actions.onInstall) { Text(stringResource(R.string.install)) }
                        }
                        TextButton(onClick = actions.onRemove) { Text(stringResource(R.string.delete_record)) }
                    }

                    DownloadStatus.PAUSED -> TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.resume)) }
                }
            }
        }
    }
}

/**
 * 安装已下载的 APK（闭合"发现 → 下载 → 校验 → 安装"回路）。
 *
 * 安装前先过 [InstallGuard]：包名一致 + 签名一致 + versionCode 不降级 + 未知来源权限，
 * 任一不满足都给出**可行动**的提示，而不是把用户丢给一个必然失败的系统安装器。
 */
private fun installApk(
    context: Context,
    apkPath: String,
) {
    val guard = InstallGuard(context)
    when (val result = guard.check(apkPath)) {
        is InstallGuard.Result.Allowed -> {
            val intent = guard.installIntent(apkPath)
            runCatching { context.startActivity(intent) }
                .onFailure {
                    Toast
                        .makeText(
                            context,
                            context.getString(R.string.install_launcher_failure, it.message),
                            Toast.LENGTH_LONG,
                        ).show()
                }
        }

        is InstallGuard.Result.Rejected -> {
            val message =
                when (result.action) {
                    InstallGuard.Result.Action.GRANT_UNKNOWN_APPS ->
                        context.getString(
                            R.string.install_grant_unknown_suffix,
                            result.message,
                        )
                    else -> result.message
                }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            if (result.action == InstallGuard.Result.Action.GRANT_UNKNOWN_APPS) {
                guard.unknownAppsSettingsIntent()?.let { intent ->
                    runCatching { context.startActivity(intent) }
                }
            }
        }
    }
}

private fun openFile(
    context: Context,
    path: String,
    fileName: String,
) {
    runCatching {
        val file = File(path)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime =
            when (fileName.substringAfterLast('.', "").lowercase()) {
                "apk" -> "application/vnd.android.package-archive"
                "zip" -> "application/zip"
                "txt", "md" -> "text/plain"
                else -> "*/*"
            }
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun formatSize(bytes: Long): String =
    when {
        bytes <= 0 -> "0 B"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> "${bytes / (1024 * 1024)} MB"
    }
