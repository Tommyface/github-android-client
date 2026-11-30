/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostPageBackground
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.discover.domain.model.ReleaseAsset
import com.gy.githubclient.feature.discover.domain.model.ReleaseInfo
import org.koin.androidx.compose.koinViewModel

/**
 * Release 详情页：展示发布说明与资产列表，支持镜像加速下载与分享。
 * 整页单一 LazyColumn（信息区作为普通 item），避免 Column 嵌套导致的滚动截断。
 */
@Composable
fun ReleaseDetailScreen(
    owner: String,
    name: String,
    onBack: () -> Unit = {},
    viewModel: DiscoverViewModel = koinViewModel(),
) {
    val frost = LocalFrostColors.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val item = uiState.allItems.firstOrNull { it.featured.owner == owner && it.featured.name == name }

    FrostPageBackground {
        if (item == null) {
            Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onBack) { Text(stringResource(R.string.back), color = frost.textPrimary) }
                    Text(
                        "$owner/$name",
                        style = MaterialTheme.typography.titleLarge,
                        color = frost.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.app_not_found), color = frost.textSecondary)
                }
            }
            return@FrostPageBackground
        }

        val release = item.latestRelease
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "header") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onBack) { Text(stringResource(R.string.back), color = frost.textPrimary) }
                    Text(
                        "$owner/$name",
                        style = MaterialTheme.typography.titleLarge,
                        color = frost.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (release == null) {
                item(key = "empty_release") {
                    Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.no_release_or_failed),
                            color = frost.textSecondary,
                            // 空态/失败是状态变化，主动朗读。
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                return@LazyColumn
            }

            item(key = "release_info") { ReleaseInfoSection(release) }
            item(key = "assets_title") {
                Text(stringResource(R.string.assets_title), style = MaterialTheme.typography.titleSmall, color = frost.textPrimary)
            }

            if (release.assets.isEmpty()) {
                item(key = "assets_empty") {
                    Text(
                        stringResource(R.string.assets_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textSecondary,
                    )
                }
            } else {
                items(release.assets, key = { "asset_${it.id}" }) { asset ->
                    AssetCard(
                        asset = asset,
                        resolveLink = { viewModel.resolveDownload(it) },
                        onDownload = { viewModel.onDownloadAsset(asset, owner, name, release.tagName) },
                        onShare = { viewModel.onShare(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReleaseInfoSection(release: ReleaseInfo) {
    val frost = LocalFrostColors.current
    Column {
        Text(stringResource(R.string.version, release.tagName), style = MaterialTheme.typography.titleMedium, color = frost.textPrimary)
        if (release.isPrerelease) {
            Text(stringResource(R.string.prerelease_badge), style = MaterialTheme.typography.labelSmall, color = frost.warning)
        }
        Spacer(Modifier.height(6.dp))
        release.publishedAt?.let {
            Text(
                stringResource(R.string.published_at, formatPublishedAt(it)),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
        release.body?.takeIf { it.isNotBlank() }?.let { body ->
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.release_notes), style = MaterialTheme.typography.titleSmall, color = frost.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = frost.textSecondary,
                fontFamily = FontFamily.Default,
            )
        }
    }
}

/** ISO 8601（2023-07-13T11:09:53Z）→「2023-07-13 11:09 UTC」；解析失败原样返回。 */
internal fun formatPublishedAt(iso: String): String {
    val match = Regex("""^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2})""").find(iso) ?: return iso
    val (date, time) = match.destructured
    return "$date $time UTC"
}

@Composable
private fun AssetCard(
    asset: ReleaseAsset,
    resolveLink: (String) -> com.gy.githubclient.feature.discover.domain.model.MirrorDownloadLink,
    onDownload: () -> Unit,
    onShare: () -> Unit,
) {
    val frost = LocalFrostColors.current
    val link = resolveLink(asset.downloadUrl)
    // 文案必须在 composable 上下文里取：stringResource 不能在 semantics 块里调用。
    val downloadDesc = stringResource(R.string.download_asset_desc, asset.name)
    val shareDesc = stringResource(R.string.share_asset_desc, asset.name)
    FrostCard {
        Text(asset.name, style = MaterialTheme.typography.titleSmall, color = frost.textPrimary)
        Spacer(Modifier.height(2.dp))
        Text(
            stringResource(
                R.string.asset_meta_downloads,
                formatSize(asset.size, stringResource(R.string.size_unknown)),
                asset.downloadCount,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (link.isAccelerated) {
                stringResource(R.string.mirror_accel_note, link.mirrorName.orEmpty())
            } else {
                stringResource(R.string.direct_download)
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (link.isAccelerated) frost.primaryInk else frost.textTertiary,
        )
        Spacer(Modifier.height(6.dp))
        Row {
            // 按钮文字不含资产名，读屏需补全上下文。
            TextButton(
                onClick = onDownload,
                modifier = Modifier.semantics { contentDescription = downloadDesc },
            ) { Text(stringResource(R.string.download_to_device), color = frost.textPrimary) }
            TextButton(
                onClick = onShare,
                modifier = Modifier.semantics { contentDescription = shareDesc },
            ) { Text(stringResource(R.string.share), color = frost.textPrimary) }
        }
    }
}

private fun formatSize(
    bytes: Long,
    unknownLabel: String,
): String =
    when {
        bytes <= 0 -> unknownLabel
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> "${bytes / (1024 * 1024)} MB"
    }
