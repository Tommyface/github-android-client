/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.domain.readme.ReadmeSummary
import com.gy.githubclient.core.presentation.readme.rememberRepoReadme
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostPageBackground
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.discover.domain.model.ReleaseAsset
import com.gy.githubclient.feature.discover.domain.model.ReleaseInfo
import org.koin.androidx.compose.koinViewModel

/** 版本详情里的"项目介绍"卡片：README 纯文本，默认 5 行，可展开。 */
@Composable
private fun RepoReadmeSection(
    owner: String,
    name: String,
) {
    val frost = LocalFrostColors.current
    val readme = rememberRepoReadme(owner, name)
    val body = readme?.let { ReadmeSummary.summarize(it, README_PREVIEW_CHARS) }
    if (body.isNullOrBlank()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    FrostCard {
        Text(
            stringResource(R.string.readme_title),
            style = MaterialTheme.typography.titleSmall,
            color = frost.textPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodySmall,
            color = frost.textSecondary,
            maxLines = if (expanded) Int.MAX_VALUE else README_COLLAPSED_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = { expanded = !expanded }) {
            Text(
                stringResource(if (expanded) R.string.readme_collapse else R.string.readme_expand),
                style = MaterialTheme.typography.labelMedium,
                color = frost.primaryInk,
            )
        }
    }
}

private const val README_PREVIEW_CHARS = 1200
private const val README_COLLAPSED_LINES = 5

/** 在浏览器打开仓库主页；无浏览器可用时静默忽略（不抛出 ActivityNotFoundException 崩页）。 */
private fun openRepoInBrowser(
    context: Context,
    owner: String,
    name: String,
) {
    val intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/$owner/$name"))
    runCatching { context.startActivity(intent) }
}

/**
 * Release 详情页：展示发布说明与资产列表，支持镜像加速下载与分享。
 * 整页单一 LazyColumn（信息区作为普通 item），避免 Column 嵌套导致的滚动截断。
 */
@Composable
fun ReleaseDetailScreen(
    owner: String,
    name: String,
    tag: String? = null,
    viewModel: ReleaseListViewModel = koinViewModel(),
) {
    val frost = LocalFrostColors.current
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // 本页按 owner/name 自己拉 releases，不再依赖发现页榜单缓存 ——
    // 从仓库详情、搜索结果进入时缓存里根本没有这个仓库，原来会永远停在「未找到该应用」。
    LaunchedEffect(owner, name) { viewModel.load(owner, name) }
    // 指定 tag 时定位到那一个版本；未指定（发现页入口）回落到最新版本。
    val release =
        if (tag.isNullOrBlank()) {
            uiState.releases.firstOrNull()
        } else {
            uiState.releases.firstOrNull { it.tagName == tag }
        }

    FrostPageBackground {
        if (release == null) {
            Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
                // 返回键由外壳通栏提供，页面只保留 owner/name 标识。
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (tag.isNullOrBlank()) "$owner/$name" else "$owner/$name · $tag",
                        style = MaterialTheme.typography.titleLarge,
                        color = frost.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(top = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text =
                                when {
                                    uiState.isLoading -> stringResource(R.string.loading_release)
                                    // 404 与"仓库确实没有 Release"必须分开说：精选清单里的仓库
                                    // 可能已经改名/迁移，笼统写"暂无 Release 或拉取失败"会误导排查。
                                    uiState.error == DiscoverError.NotFound ->
                                        stringResource(R.string.release_repo_not_found, "$owner/$name")
                                    uiState.error != null -> stringResource(R.string.no_release_or_failed)
                                    !tag.isNullOrBlank() -> stringResource(R.string.no_release_matched)
                                    else -> stringResource(R.string.no_release_published)
                                },
                            color = frost.textSecondary,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        if (!uiState.isLoading) {
                            Spacer(Modifier.height(8.dp))
                            TextButton(
                                onClick = { openRepoInBrowser(context, owner, name) },
                            ) {
                                Text(stringResource(R.string.open_repo_in_browser))
                            }
                            // 没有 Release 不代表没有内容：build-your-own-x 这类仓库的 README
                            // 才是主体，只给一句"暂无 Release"等于把页面做成死胡同。
                            if (uiState.error != DiscoverError.NotFound) {
                                Spacer(Modifier.height(8.dp))
                                RepoReadmeSection(owner = owner, name = name)
                            }
                        }
                    }
                }
            }
            return@FrostPageBackground
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "header") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (tag.isNullOrBlank()) "$owner/$name" else "$owner/$name · $tag",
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
            // 项目介绍：发现页/搜索页点进来的人往往第一眼想知道"这个仓库是做什么的"，
            // 只给 Release 说明是不够的。README 折叠 5 行，需要时展开全文。
            item(key = "readme") { RepoReadmeSection(owner = owner, name = name) }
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
                        onDownload = { viewModel.onDownloadAsset(asset, release.tagName) },
                        onShare = {
                            // 分享该版本的网页地址：本页不再持有 DiscoverItem，
                            // 走系统分享面板即可，不需要额外的 ShareManager 依赖。
                            val url = "https://github.com/$owner/$name/releases/tag/${release.tagName}"
                            val send =
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, url)
                                }
                            context.startActivity(Intent.createChooser(send, null))
                        },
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
