/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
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
import com.gy.githubclient.core.domain.translate.TranslationFailure
import com.gy.githubclient.core.presentation.readme.rememberRepoReadme
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostPageBackground
import com.gy.githubclient.core.presentation.theme.FrostTopBar
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.core.presentation.theme.LocalFrostContentInsets
import com.gy.githubclient.feature.discover.domain.model.ReleaseAsset
import com.gy.githubclient.feature.discover.domain.model.ReleaseInfo
import org.koin.androidx.compose.koinViewModel

/** 版本详情里的"项目介绍"卡片：README 纯文本，默认 5 行，可展开全文；译成中文时整块替换。 */
@Composable
private fun RepoReadmeSection(
    readme: String,
    translation: ReadmeTranslation = ReadmeTranslation.Idle,
) {
    val frost = LocalFrostColors.current
    val context = LocalContext.current
    if (readme.isBlank()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    // 折叠态用摘要（首段 + 截断，适合一瞥），展开态必须换成**全文纯文本**。
    // 原来两态都用 summarize()，而它只返回第一个像正文的段落并截到 1200 字——
    // 首段本就短的仓库（多数 README 第一句只有几十字）展开后长度一模一样，
    // 点"展开"看起来就是完全没反应。这里改用 toPlainText()，保留全部段落。
    val collapsed = ReadmeSummary.summarize(readme, README_PREVIEW_CHARS).orEmpty()
    val ready = translation as? ReadmeTranslation.Done
    val body = ready?.text ?: if (expanded) readme else collapsed
    // 译文是整块替换，没有"再展开"的概念；原文态才判断有没有更多内容。
    val hasMore = ready == null && readme.length > collapsed.length
    FrostCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.readme_title),
                style = MaterialTheme.typography.titleSmall,
                color = frost.textPrimary,
                modifier = Modifier.weight(1f),
            )
            if (ready != null) {
                Text(
                    stringResource(R.string.readme_translated),
                    style = MaterialTheme.typography.labelSmall,
                    color = frost.textTertiary,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodySmall,
            color = frost.textSecondary,
            // 译文由机器一次性给出，不参与折叠：再截成 5 行等于翻了个寂寞。
            maxLines = if (ready != null || expanded) Int.MAX_VALUE else README_COLLAPSED_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        // 没有更多内容就不给按钮：给一个点了没变化的按钮比不给更糟。
        if (hasMore) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(
                    stringResource(if (expanded) R.string.readme_collapse else R.string.readme_expand),
                    style = MaterialTheme.typography.labelMedium,
                    color = frost.primaryInk,
                )
            }
        }
        if (ready?.truncated == true) {
            Spacer(Modifier.height(2.dp))
            // 原文超长时只译了前一段，必须说出来：否则用户会以为译文丢了后半截。
            Text(
                stringResource(R.string.readme_translate_partial, TRANSLATE_MAX_CHARS),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
        if (translation is ReadmeTranslation.Failed) {
            Spacer(Modifier.height(4.dp))
            // 失败不能只靠按钮从「译」变成「重试」暗示——上一版就是这么"静默"的。
            Text(
                stringResource(R.string.readme_translate_failed_prefix) + stringResource(translateFailureLabelRes(translation.failure)),
                style = MaterialTheme.typography.labelMedium,
                color = frost.danger,
            )
            // 本机模型下不来时别把用户堵死：交给系统里已装的翻译应用，一步就能用。
            if (translation.failure.isRecoverableByExternalApp()) {
                TextButton(onClick = { shareForTranslation(context, readme) }) {
                    Text(
                        stringResource(R.string.readme_translate_external),
                        style = MaterialTheme.typography.labelMedium,
                        color = frost.primaryInk,
                    )
                }
            }
        }
    }
}

private const val README_PREVIEW_CHARS = 1200
private const val README_COLLAPSED_LINES = 5

/** 与 ReadmeTranslateViewModel.MAX_TOTAL_CHARS 对齐：只有极端长文才会被截断。 */
private const val TRANSLATE_MAX_CHARS = 20_000

/**
 * 把整篇介绍交给系统里已装的翻译应用。
 *
 * 本机模型下不来（无 GMS / 访问不了 Google 服务器）时，这条路径一定可用：
 * 用户可以在自己的翻译 App 里贴这段文字，不需要本包联网。
 */
private fun shareForTranslation(
    context: Context,
    text: String,
) {
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

/** 这些失败换条路（外部翻译应用）就能解决；"已是目标语言"之类则不必给出口。 */
private fun TranslationFailure.isRecoverableByExternalApp(): Boolean =
    this == TranslationFailure.MODEL_DOWNLOAD_FAILED ||
        this == TranslationFailure.NETWORK ||
        this == TranslationFailure.UNAVAILABLE ||
        this == TranslationFailure.FAILED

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
 * 版本详情的空态：仓库不存在 / 没有 Release / 请求失败 三种原因分开说，
 * 并给出「在浏览器打开仓库主页」与 README 介绍 —— 否则没有 Release 的仓库整页是死胡同。
 */
@Composable
private fun EmptyReleaseState(
    owner: String,
    name: String,
    tag: String?,
    isLoading: Boolean,
    error: DiscoverError?,
) {
    val frost = LocalFrostColors.current
    val context = LocalContext.current
    // 本页自绘通栏，占位由 insets 给出；空态同样要有 README 可读（build-your-own-x 这类无 Release 的仓库）。
    val insets = LocalFrostContentInsets.current
    val readme = rememberRepoReadme(owner, name)
    val readmePlain = readme?.let { ReadmeSummary.toPlainText(it) }.orEmpty()
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(
                    start = FrostDimens.PagePadding,
                    end = FrostDimens.PagePadding,
                    top = insets.top,
                    bottom = insets.bottom,
                ),
    ) {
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
                    text = EmptyStateMessage(owner, name, tag, isLoading, error),
                    color = frost.textSecondary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (!isLoading) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { openRepoInBrowser(context, owner, name) }) {
                        Text(stringResource(R.string.open_repo_in_browser))
                    }
                    if (error != DiscoverError.NotFound) {
                        Spacer(Modifier.height(8.dp))
                        RepoReadmeSection(readme = readmePlain)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateMessage(
    owner: String,
    name: String,
    tag: String?,
    isLoading: Boolean,
    error: DiscoverError?,
): String =
    when {
        isLoading -> stringResource(R.string.loading_release)
        // 404 与"仓库确实没有 Release"必须分开说：清单里的仓库可能已经改名/迁移，
        // 笼统写「暂无 Release 或拉取失败」会让用户无法判断该刷新还是该换仓库。
        error == DiscoverError.NotFound -> stringResource(R.string.release_repo_not_found, "$owner/$name")
        error != null -> stringResource(R.string.no_release_or_failed)
        !tag.isNullOrBlank() -> stringResource(R.string.no_release_matched)
        else -> stringResource(R.string.no_release_published)
    }

/**
 * Release 详情页：展示发布说明与资产列表，支持镜像加速下载与分享。
 * 整页单一 LazyColumn（信息区作为普通 item），避免 Column 嵌套导致的滚动截断。
 *
 * 参数 = owner/name/tag（路由）+ onBack + 两个 ViewModel：入口 composable 的常态形态，
 * 拆成配置对象反而要在这里多造一层仅供转发的类型，故放行 LongParameterList。
 */
@Suppress("LongParameterList")
@Composable
fun ReleaseDetailScreen(
    owner: String,
    name: String,
    tag: String? = null,
    onBack: () -> Unit = {},
    viewModel: ReleaseListViewModel = koinViewModel(),
    translateViewModel: ReadmeTranslateViewModel = koinViewModel(),
) {
    val frost = LocalFrostColors.current
    val context = LocalContext.current
    // 本页登记在 AppScaffold 的 selfChromeRoutes 里：通栏由页面自己画，
    // 外壳既不画通栏也不补 padding，所以占位高度必须自己消费。
    val insets = LocalFrostContentInsets.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val translation by translateViewModel.state.collectAsStateWithLifecycle()
    // 翻译按钮要用到 README 全文，同时卡片也要显示它：只在这里取一次，
    // RepoReadmeSection 拿到的就是同一份文本，不会再发一次请求（repository 有内存缓存，但没必要赌）。
    val readme = rememberRepoReadme(owner, name)
    val readmePlain = readme?.let { ReadmeSummary.toPlainText(it) }.orEmpty()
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

    Box(modifier = Modifier.fillMaxSize()) {
        FrostPageBackground {
            if (release == null) {
                EmptyReleaseState(
                    owner = owner,
                    name = name,
                    tag = tag,
                    isLoading = uiState.isLoading,
                    error = uiState.error,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        PaddingValues(
                            start = FrostDimens.PagePadding,
                            end = FrostDimens.PagePadding,
                            top = insets.top,
                            bottom = insets.bottom,
                        ),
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

                    item(key = "release_info") { ReleaseInfoSection(release) }
                    // 项目介绍：发现页/搜索页点进来的人往往第一眼想知道"这个仓库是做什么的"，
                    // 只给 Release 说明是不够的。README 折叠 5 行，需要时展开全文。
                    item(key = "readme") {
                        RepoReadmeSection(
                            readme = readmePlain,
                            translation = translation,
                        )
                    }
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

        FrostTopBar(
            title = stringResource(R.string.release_detail_title),
            onBack = onBack,
            largeTitle = false,
        ) {
            // 右上角翻译：翻的是上面那张「项目介绍」卡片，不是整页。
            TranslateAction(
                state = translation,
                canTranslate = readmePlain.isNotBlank(),
                onTranslate = { translateViewModel.translate("$owner/$name", readmePlain) },
                onShowOriginal = { translateViewModel.reset() },
            )
        }
    }

    // 模型没下载时先问一句：下载是联网的大流量操作，翻译本身完全在本机完成。
    (translation as? ReadmeTranslation.NeedsModel)?.let { pending ->
        ModelDownloadConfirmDialog(
            languageCode = pending.languageCode,
            onConfirm = { translateViewModel.confirmDownload("$owner/$name", readmePlain) },
            onDismiss = { translateViewModel.dismissDownload() },
        )
    }
}

/**
 * 通栏右上角的「译 / 原文」按钮。
 *
 * 只在有译文时显示「原文」，翻译中禁用点击（避免重复入队），失败时可再点一次重试。
 * 文案跟着状态走而不是用图标：这个动作对用户是陌生的，图标传达不了"翻译"。
 */
@Composable
private fun TranslateAction(
    state: ReadmeTranslation,
    canTranslate: Boolean,
    onTranslate: () -> Unit,
    onShowOriginal: () -> Unit,
) {
    val frost = LocalFrostColors.current
    val (label, enabled, action) =
        when (state) {
            ReadmeTranslation.Idle ->
                Triple(stringResource(R.string.readme_translate_button), canTranslate, onTranslate)
            is ReadmeTranslation.Translating ->
                Triple(
                    if (state.total > 0) {
                        stringResource(R.string.readme_translate_progress, state.completed + 1, state.total)
                    } else {
                        stringResource(R.string.readme_translate_translating)
                    },
                    false,
                    onTranslate,
                )
            ReadmeTranslation.DownloadingModel ->
                Triple(stringResource(R.string.readme_translate_downloading), false, onTranslate)
            is ReadmeTranslation.NeedsModel ->
                Triple(stringResource(R.string.readme_translate_button), canTranslate, onTranslate)
            is ReadmeTranslation.Done ->
                Triple(stringResource(R.string.readme_translate_show_original), true, onShowOriginal)
            is ReadmeTranslation.Failed ->
                Triple(stringResource(R.string.readme_translate_retry), canTranslate, onTranslate)
        }
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (enabled) frost.primaryInk else frost.textTertiary,
        modifier =
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = enabled, onClick = action)
                .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

/** 翻译失败类别 → 文案资源。 */
private fun translateFailureLabelRes(failure: TranslationFailure): Int =
    when (failure) {
        TranslationFailure.MODEL_DOWNLOAD_FAILED -> R.string.readme_translate_error_download
        TranslationFailure.NETWORK -> R.string.readme_translate_error_network
        TranslationFailure.UNDETECTED -> R.string.readme_translate_error_undetected
        TranslationFailure.SAME_LANGUAGE -> R.string.readme_translate_error_same
        TranslationFailure.FAILED -> R.string.readme_translate_error_failed
        TranslationFailure.UNAVAILABLE -> R.string.readme_translate_error_unavailable
        TranslationFailure.EMPTY_SOURCE -> R.string.readme_translate_error_empty
    }

/** 离线模型下载二次确认：下载是联网大流量操作，翻译本身仍在本机完成。 */
@Composable
private fun ModelDownloadConfirmDialog(
    languageCode: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.readme_translate_download_title)) },
        text = { Text(stringResource(R.string.readme_translate_download_body, languageCode)) },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(stringResource(R.string.readme_translate_download_confirm))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.readme_translate_download_cancel))
            }
        },
    )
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
