/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.update

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.BuildConfig
import com.gy.githubclient.R
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import org.koin.androidx.compose.koinViewModel

/** 检查更新页：手动检查 + 版本/摘要展示 + 应用内下载入口（v0.6.0 M5/M8 · M1-04 状态机可视化）。 */
@Composable
fun UpdateCheckScreen(
    onBack: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    viewModel: UpdateCheckViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.update_back)) }
            Text(
                stringResource(R.string.update_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.update_current_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))

        UpdateStateCapsules(state)

        Spacer(Modifier.height(12.dp))

        PrereleaseSwitch(viewModel.includePrerelease, viewModel::setIncludePrerelease)

        Spacer(Modifier.height(12.dp))

        when (val s = state) {
            UpdateCheckUiState.Idle -> {
                Button(onClick = viewModel::checkNow, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.update_check_now))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.update_auto_check_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            UpdateCheckUiState.Checking -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.padding(8.dp))
                    Spacer(Modifier.height(0.dp).width(8.dp))
                    Text(stringResource(R.string.update_checking))
                }
            }

            is UpdateCheckUiState.UpToDate -> {
                Text(stringResource(R.string.update_up_to_date, s.currentVersion))
                if (s.reason.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        s.reason,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is UpdateCheckUiState.Available -> {
                NewVersionCard(
                    state =
                        NewVersionCardState(
                            tagName = s.info.tagName,
                            sizeBytes = s.info.assetSize,
                            sha256 = s.info.sha256,
                            forced = s.forced,
                            reason = s.reason,
                        ),
                    onDownload = { viewModel.download(s.info) },
                    onSkip = if (s.forced) null else viewModel::skipCurrentVersion,
                )
            }

            is UpdateCheckUiState.Skipped -> {
                Text(stringResource(R.string.update_skipped, s.version))
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = viewModel::checkNow) { Text(stringResource(R.string.update_recheck)) }
            }

            is UpdateCheckUiState.Silent -> {
                Text(
                    stringResource(R.string.update_silent, s.reason),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = viewModel::checkNow) { Text(stringResource(R.string.update_retry)) }
            }

            is UpdateCheckUiState.Queued -> {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.update_queued_title), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.update_queued_body, s.fileName),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = onOpenDownloads) { Text(stringResource(R.string.update_open_downloads)) }
                    }
                }
            }

            is UpdateCheckUiState.Error -> {
                Text(
                    s.detail ?: s.kind.asErrorText(),
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = viewModel::checkNow) { Text(stringResource(R.string.update_retry)) }
            }
        }
    }
}

/** 错误语义分类 → 用户可读文案。 */
@Composable
private fun UpdateErrorKind.asErrorText(): String =
    when (this) {
        UpdateErrorKind.CHECK_FAILED -> stringResource(R.string.update_error_check_failed)
        UpdateErrorKind.NO_APK_ASSET -> stringResource(R.string.update_error_no_apk)
        UpdateErrorKind.ENQUEUE_FAILED -> stringResource(R.string.update_error_enqueue_failed)
    }

/**
 * 更新状态机可视化（P-101 八态胶囊）。
 *
 * 状态色 + 文字双编码（色盲可用），当前态高亮；不可横向滚动截断。
 */
@Composable
internal fun UpdateStateCapsules(state: UpdateCheckUiState) {
    val current = state.stateName()
    // 状态色一律取 Frost 令牌（单一色源，见 konsist 规则 14）
    val frost = LocalFrostColors.current
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(
            "Idle" to frost.stateNeutral,
            "Checking" to frost.stateInfo,
            "NoUpdate" to frost.stateSuccess,
            "OptionalUpdate" to frost.stateWarning,
            "ForcedUpdate" to frost.danger,
            "Unknown" to frost.stateNeutral,
            "Downloading" to frost.stateInfo,
            "ReadyToInstall" to frost.stateSuccess,
        ).forEach { (name, color) ->
            val active = name == current
            Surface(
                color = if (active) color else color.copy(alpha = 0.14f),
                shape = MaterialTheme.shapes.small,
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) frost.onStateFill else color,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** 当前 UI 状态对应的状态机名称。 */
private fun UpdateCheckUiState.stateName(): String =
    when (this) {
        UpdateCheckUiState.Idle -> "Idle"
        UpdateCheckUiState.Checking -> "Checking"
        is UpdateCheckUiState.UpToDate -> "NoUpdate"
        is UpdateCheckUiState.Available -> if (forced) "ForcedUpdate" else "OptionalUpdate"
        is UpdateCheckUiState.Skipped -> "NoUpdate"
        is UpdateCheckUiState.Silent -> "Unknown"
        is UpdateCheckUiState.Queued -> "Downloading"
        is UpdateCheckUiState.Error -> "Unknown"
    }

@Composable
internal fun PrereleaseSwitch(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.update_include_prerelease), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.update_include_prerelease_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** 新版本卡片的数据（用数据类承载，避免长参数列表）。 */
internal data class NewVersionCardState(
    val tagName: String,
    val sizeBytes: Long,
    val sha256: String?,
    val forced: Boolean,
    val reason: String,
)

@Composable
internal fun NewVersionCard(
    state: NewVersionCardState,
    onDownload: () -> Unit,
    onSkip: (() -> Unit)?,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                if (state.forced) {
                    stringResource(R.string.update_forced_title, state.tagName)
                } else {
                    stringResource(R.string.update_available_title, state.tagName)
                },
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.reason.isNotBlank()) {
                Text(state.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            if (state.sizeBytes > 0) {
                Text(
                    stringResource(R.string.update_apk_size, state.sizeBytes / BYTES_PER_MB),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                state.sha256?.let { stringResource(R.string.update_sha256_prefix, it.take(16)) }
                    ?: stringResource(R.string.update_sha256_missing),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.update_download))
            }
            if (onSkip != null) {
                TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.update_skip))
                }
            } else {
                Text(
                    stringResource(R.string.update_forced_no_skip),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private const val BYTES_PER_MB = 1024f * 1024f
