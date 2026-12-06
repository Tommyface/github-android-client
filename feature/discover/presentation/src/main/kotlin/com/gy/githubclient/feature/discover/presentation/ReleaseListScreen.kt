/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostPageBackground
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.discover.domain.model.MirrorDownloadLink
import com.gy.githubclient.feature.discover.domain.model.ReleaseAsset
import com.gy.githubclient.feature.discover.domain.model.ReleaseInfo
import com.gy.githubclient.feature.discover.domain.model.TagInfo
import com.gy.githubclient.feature.discover.domain.usecase.ReleaseWriteValidator
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

/**
 * 任意仓库的多版本 Release / Tag 列表页（v0.8.0 M15）。
 * 入口：仓库详情页「📦 Releases」按钮。资产下载复用发现页同一条链
 * （镜像加速 + SHA-256 + 断点续传 + APK 签名校验）。
 */
@Composable
fun ReleaseListScreen(
    owner: String,
    name: String,
    onOpenRelease: (tag: String) -> Unit = {},
    viewModel: ReleaseListViewModel = koinViewModel(),
) {
    val frost = LocalFrostColors.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // 文案必须在 composable 上下文里取：语义错误在此映射为 strings.xml 文案。
    val errorText = uiState.error?.let { discoverErrorText(it) }
    // 3.3：创建 Release 的独立 ViewModel 与状态。
    val createViewModel: ReleaseCreateViewModel =
        org.koin.androidx.compose
            .koinViewModel()
    val createState by createViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(owner, name) {
        viewModel.load(owner, name)
        createViewModel.bind(owner, name)
    }

    FrostPageBackground {
        Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
            // 返回键由外壳通栏提供；这里保留 owner/name 作为内容区标识（比通栏的
            // 通用标题「发布版本」更有信息量），刷新仍在右侧。
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$owner/$name",
                    style = MaterialTheme.typography.titleMedium,
                    color = frost.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { viewModel.refresh() }) { Text(stringResource(R.string.refresh), color = frost.textPrimary) }
            }

            ReleaseTabsSection(uiState = uiState, viewModel = viewModel, createViewModel = createViewModel)

            CreateReleaseSection(viewModel = viewModel, createViewModel = createViewModel, createState = createState)

            errorText?.let { message ->
                ErrorBanner(message = message, onDismiss = { viewModel.dismissError() })
            }

            if (uiState.isLoading) {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            when (uiState.tab) {
                ReleaseTab.RELEASES ->
                    ReleaseListContent(
                        uiState = uiState,
                        frost = frost,
                        viewModel = viewModel,
                        onOpenRelease = onOpenRelease,
                    )

                ReleaseTab.TAGS ->
                    TagListContent(uiState = uiState, frost = frost)
            }
        }
    }
}

/** Release / Tag 切换与筛选区：tab chips、预发布开关与创建入口。 */
@Composable
private fun ReleaseTabsSection(
    uiState: ReleaseListUiState,
    viewModel: ReleaseListViewModel,
    createViewModel: ReleaseCreateViewModel,
) {
    val frost = LocalFrostColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = uiState.tab == ReleaseTab.RELEASES,
            onClick = { viewModel.selectTab(ReleaseTab.RELEASES) },
            label = { Text("Releases (${uiState.releases.size})") },
        )
        FilterChip(
            selected = uiState.tab == ReleaseTab.TAGS,
            onClick = { viewModel.selectTab(ReleaseTab.TAGS) },
            label = { Text("Tags (${uiState.tags.size})") },
        )
    }

    if (uiState.tab == ReleaseTab.RELEASES) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = uiState.includePrerelease,
                onClick = { viewModel.setIncludePrerelease(!uiState.includePrerelease) },
                label = { Text(stringResource(R.string.include_prerelease)) },
            )
            Spacer(Modifier.padding(start = 8.dp))
            TextButton(onClick = { createViewModel.showCreateForm() }) {
                Text(stringResource(R.string.release_create_entry), color = frost.textPrimary)
            }
        }
    }
}

/** 3.3：创建 Release 区：成功/失败反馈、创建表单与刷新联动。 */
@Composable
private fun CreateReleaseSection(
    viewModel: ReleaseListViewModel,
    createViewModel: ReleaseCreateViewModel,
    createState: ReleaseCreateUiState,
) {
    val frost = LocalFrostColors.current
    // 3.3：创建 Release 成功提示与刷新。
    // 只刷新、不立刻清空：附件可能部分失败，提示要留在屏幕上让用户看清"建好了但没传全"。
    LaunchedEffect(createState.lastCreatedTag) {
        if (createState.lastCreatedTag != null) viewModel.refresh()
    }
    LaunchedEffect(createState.createError) {
        if (createState.createError != null) createViewModel.consumeCreateError()
    }

    // B4：附件选择器注册在 section 层而不是 Dialog 内——Dialog 随开关销毁重建，
    // launcher 跟着一起没了就会吞掉用户选完文件返回的结果。
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isEmpty()) return@rememberLauncherForActivityResult
            scope.launch {
                val picked =
                    readPickedAttachments(
                        context = context,
                        uris = uris,
                        maxBytes = ReleaseCreateViewModel.MAX_ATTACHMENT_BYTES,
                    )
                createViewModel.onAttachmentsPicked(
                    accepted = picked.accepted,
                    rejectedTooLarge = picked.rejectedTooLarge,
                    rejectedUnreadable = picked.rejectedUnreadable,
                )
            }
        }

    // 3.3：创建 Release 表单。
    if (createState.showCreateForm) {
        CreateReleaseDialog(
            createState = createState,
            createViewModel = createViewModel,
            onPickFiles = { filePicker.launch(arrayOf("*/*")) },
        )
    }

    // 3.3：创建成功提示（tag）；B4：附件有失败时同一处补一行，避免"创建成功"掩盖了上传失败。
    createState.lastCreatedTag?.let { tag ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.release_created, tag),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.primaryInk,
                )
                if (createState.lastFailedAttachmentCount > 0) {
                    Text(
                        stringResource(R.string.release_created_attachment_failed, createState.lastFailedAttachmentCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.danger,
                    )
                }
            }
            TextButton(onClick = createViewModel::consumeCreated) {
                Text(stringResource(R.string.close), color = frost.textPrimary)
            }
        }
    }

    // 3.3：创建失败的可行动提示（错误分类 → strings.xml 文案）。
    createState.createError?.let { error ->
        ErrorBanner(message = error.asReleaseCreateMessage(), onDismiss = { createViewModel.consumeCreateError() })
    }

    // B4：附件选择阶段的提示（超限 / 读取失败）。
    createState.attachmentError?.let { error ->
        ErrorBanner(
            message = error.asReleaseAttachmentMessage(),
            onDismiss = { createViewModel.consumeAttachmentError() },
        )
    }
}

/** 可行动错误提示条（liveRegion 主动朗读），创建失败与列表加载错误共用。 */
@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    val frost = LocalFrostColors.current
    FrostCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = frost.danger,
                modifier =
                    Modifier
                        .weight(1f)
                        // 错误信息是状态更新：设为 liveRegion 主动朗读（同 LoginScreen）。
                        .semantics { liveRegion = LiveRegionMode.Polite },
            )
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = frost.textPrimary) }
        }
    }
}

/** Releases 列表：空态文案 + Release 卡片。 */
@Composable
private fun ReleaseListContent(
    uiState: ReleaseListUiState,
    frost: com.gy.githubclient.core.presentation.theme.FrostColors,
    viewModel: ReleaseListViewModel,
    onOpenRelease: (tag: String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!uiState.isLoading && uiState.releases.isEmpty() && uiState.error == null) {
            item {
                Text(
                    stringResource(R.string.empty_releases),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textSecondary,
                )
            }
        }
        items(uiState.releases, key = { "rel_${it.tagName}" }) { release ->
            ReleaseCard(
                release = release,
                resolveLink = { viewModel.resolveDownload(it) },
                onDownload = { asset -> viewModel.onDownloadAsset(asset, release.tagName) },
                onClick = { onOpenRelease(release.tagName) },
            )
        }
    }
}

/** Tags 列表：空态文案 + Tag 卡片。 */
@Composable
private fun TagListContent(
    uiState: ReleaseListUiState,
    frost: com.gy.githubclient.core.presentation.theme.FrostColors,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!uiState.isLoading && uiState.tags.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.empty_tags),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textSecondary,
                )
            }
        }
        items(uiState.tags, key = { "tag_${it.name}" }) { tag -> TagCard(tag) }
    }
}

/** 语义错误 → strings.xml 文案（多版本列表页与发现页共用同一组字符串）。 */
@Composable
private fun discoverErrorText(error: DiscoverError): String =
    when (error) {
        DiscoverError.Unauthorized -> stringResource(R.string.error_unauthorized)
        DiscoverError.RateLimited -> stringResource(R.string.error_rate_limited)
        DiscoverError.NotFound -> stringResource(R.string.error_not_found)
        is DiscoverError.Network -> stringResource(R.string.error_network, error.cause)
        is DiscoverError.Http -> stringResource(R.string.error_http, error.code)
        DiscoverError.Unknown -> stringResource(R.string.error_unknown)
    }

/** 创建 Release 的失败语义 → 可行动文案（3.3）。 */
@Composable
internal fun ReleaseWriteError.asReleaseCreateMessage(): String =
    when (this) {
        ReleaseWriteError.TAG_EMPTY -> stringResource(R.string.release_invalid_tag_empty)
        ReleaseWriteError.TAG_HAS_WHITESPACE -> stringResource(R.string.release_invalid_tag_whitespace)
        ReleaseWriteError.TAG_TOO_LONG ->
            stringResource(R.string.release_invalid_tag_too_long, ReleaseWriteValidator.TAG_MAX_LENGTH)
        ReleaseWriteError.UNAUTHORIZED -> stringResource(R.string.error_unauthorized)
        ReleaseWriteError.FORBIDDEN -> stringResource(R.string.release_create_error_forbidden)
        ReleaseWriteError.CONFLICT -> stringResource(R.string.release_create_error_conflict)
        ReleaseWriteError.VALIDATION -> stringResource(R.string.release_create_error_validation)
        ReleaseWriteError.RATE_LIMITED -> stringResource(R.string.error_rate_limited)
        ReleaseWriteError.SERVER -> stringResource(R.string.release_create_error_server)
        ReleaseWriteError.NETWORK -> stringResource(R.string.error_network, "")
        ReleaseWriteError.UNKNOWN -> stringResource(R.string.error_unknown)
    }

/** 附件选择阶段的失败语义 → 可行动文案（B4）。 */
@Composable
internal fun ReleaseAttachmentError.asReleaseAttachmentMessage(): String =
    when (this) {
        ReleaseAttachmentError.TOO_LARGE ->
            stringResource(
                R.string.release_attachment_too_large,
                ReleaseCreateViewModel.MAX_ATTACHMENT_BYTES / (1024 * 1024),
            )
        ReleaseAttachmentError.TOO_MANY ->
            stringResource(R.string.release_attachment_too_many, ReleaseCreateViewModel.MAX_ATTACHMENTS)
        ReleaseAttachmentError.READ_FAILED -> stringResource(R.string.release_attachment_read_failed)
    }

/** 附件大小的短格式（B4）：与资产行同量级即可，不追求精确到小数点。 */
private fun formatAttachmentSize(bytes: Long): String =
    when {
        bytes <= 0 -> "0 KB"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> "${bytes / (1024 * 1024)} MB"
    }

/** 创建 Release 表单（3.3）：tag 必填；标题 / 说明 / 预发布可选。直接持有 VM 引用，避免回调参数超限。 */
@Composable
private fun CreateReleaseDialog(
    createState: ReleaseCreateUiState,
    createViewModel: ReleaseCreateViewModel,
    onPickFiles: () -> Unit,
) {
    val frost = LocalFrostColors.current
    AlertDialog(
        onDismissRequest = createViewModel::dismissCreateForm,
        title = { Text(stringResource(R.string.release_create_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = createState.tag,
                    onValueChange = createViewModel::onTagChange,
                    label = { Text(stringResource(R.string.release_create_tag_label)) },
                    isError = createState.tagError != null,
                    supportingText = {
                        createState.tagError?.let {
                            Text(it.asReleaseCreateMessage(), color = MaterialTheme.colorScheme.error)
                        }
                    },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = createState.title,
                    onValueChange = createViewModel::onTitleChange,
                    label = { Text(stringResource(R.string.release_create_title_label)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = createState.body,
                    onValueChange = createViewModel::onBodyChange,
                    label = { Text(stringResource(R.string.release_create_body_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = createState.prerelease, onCheckedChange = createViewModel::onPrereleaseChange)
                    Text(
                        stringResource(R.string.release_create_prerelease_label),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                // B4：附件（可选）——建 Release 时一并上传，省去建完再回网页传包。
                Text(
                    stringResource(R.string.release_create_attachments_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = frost.textSecondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                createState.attachments.forEach { attachment ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(
                                R.string.release_create_attachment_item,
                                attachment.fileName,
                                formatAttachmentSize(attachment.sizeBytes),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = frost.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            enabled = !createState.submitting,
                            onClick = { createViewModel.removeAttachment(attachment.fileName) },
                        ) {
                            Text(stringResource(R.string.release_create_attachment_remove))
                        }
                    }
                }
                TextButton(enabled = !createState.submitting, onClick = onPickFiles) {
                    Text(stringResource(R.string.release_create_add_attachment), color = frost.primaryInk)
                }
                if (createState.submitting) {
                    Text(
                        stringResource(
                            if (createState.attachments.isEmpty()) {
                                R.string.release_create_submitting
                            } else {
                                R.string.release_create_uploading
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(enabled = !createState.submitting, onClick = createViewModel::submit) {
                Text(stringResource(R.string.release_create_submit))
            }
        },
        dismissButton = {
            TextButton(onClick = createViewModel::dismissCreateForm) { Text(stringResource(R.string.close)) }
        },
    )
}

@Composable
private fun ReleaseCard(
    release: ReleaseInfo,
    resolveLink: (String) -> MirrorDownloadLink,
    onDownload: (ReleaseAsset) -> Unit,
    onClick: () -> Unit,
) {
    val frost = LocalFrostColors.current
    FrostCard(onClick = onClick) {
        Text(stringResource(R.string.version, release.tagName), style = MaterialTheme.typography.titleSmall, color = frost.textPrimary)
        if (release.isPrerelease) {
            Text(stringResource(R.string.prerelease), style = MaterialTheme.typography.labelSmall, color = frost.warning)
        }
        release.publishedAt?.let {
            Text(
                stringResource(R.string.published_at, formatPublishedAt(it)),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
        if (release.assets.isEmpty()) {
            SpacerHeight()
            Text(
                stringResource(R.string.no_assets),
                style = MaterialTheme.typography.bodySmall,
                color = frost.textSecondary,
            )
        } else {
            SpacerHeight()
            Text(
                stringResource(R.string.assets_count, release.assets.size),
                style = MaterialTheme.typography.labelMedium,
                color = frost.textPrimary,
            )
            release.assets.forEach { asset ->
                AssetRow(asset = asset, link = resolveLink(asset.downloadUrl), onDownload = { onDownload(asset) })
            }
        }
    }
}

@Composable
private fun AssetRow(
    asset: ReleaseAsset,
    link: MirrorDownloadLink,
    onDownload: () -> Unit,
) {
    val frost = LocalFrostColors.current
    // 文案必须在 composable 上下文里取：stringResource 不能在 semantics 块里调用。
    val unknownSize = stringResource(R.string.size_unknown)
    val route =
        if (link.isAccelerated) {
            stringResource(R.string.accel_short, link.mirrorName.orEmpty())
        } else {
            stringResource(R.string.direct_short)
        }
    val downloadDesc = stringResource(R.string.download_asset_desc_short, asset.name, route)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(asset.name, style = MaterialTheme.typography.bodySmall, color = frost.textPrimary)
            Text(
                if (link.isAccelerated) {
                    stringResource(R.string.asset_meta_accel, formatAssetSize(asset.size, unknownSize), link.mirrorName.orEmpty())
                } else {
                    stringResource(R.string.asset_meta_direct, formatAssetSize(asset.size, unknownSize))
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (link.isAccelerated) frost.primaryInk else frost.textTertiary,
            )
        }
        Button(
            onClick = onDownload,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = frost.primaryFill,
                    contentColor = frost.onPrimary,
                ),
            // 仅文字「下载」不足以说明目标；读屏时朗读具体资产名与线路。
            modifier =
                Modifier.semantics {
                    contentDescription = downloadDesc
                },
        ) { Text(stringResource(R.string.download)) }
    }
}

@Composable
private fun TagCard(tag: TagInfo) {
    val frost = LocalFrostColors.current
    FrostCard {
        Text(tag.name, style = MaterialTheme.typography.titleSmall, color = frost.textPrimary)
        Text(
            "commit ${tag.commitSha.take(8)}",
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
        )
    }
}

@Composable
private fun SpacerHeight() {
    Spacer(Modifier.height(6.dp))
}

private fun formatAssetSize(
    bytes: Long,
    unknownLabel: String,
): String =
    when {
        bytes <= 0 -> unknownLabel
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> "${bytes / (1024 * 1024)} MB"
    }
