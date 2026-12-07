/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.readme.rememberRepoIntro
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.discover.domain.model.DiscoverCategory
import com.gy.githubclient.feature.discover.domain.model.DiscoverItem
import com.gy.githubclient.feature.discover.domain.model.RankQueryFactory
import com.gy.githubclient.feature.discover.domain.model.RankWindow
import com.gy.githubclient.feature.search.domain.model.RepoHit
import org.koin.androidx.compose.koinViewModel
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 商店发现页：榜单 tab（精选/趋势/新发布/热门）+ 分类筛选 + 卡片列表 + 分享。
 *
 * M0-18 批次 3 的重构范围：
 * 1. 文案全部迁 `strings.xml`（含原先写在 ViewModel 里的榜单口径中文）；
 * 2. 配色全部走 Frost 令牌，不再出现 `MaterialTheme.colorScheme` / 裸色值；
 * 3. 补齐无障碍：卡片整节点朗读文本、错误与空态 liveRegion；
 * 4. 顺手清掉历史劣质实现（死事件通道、嵌套同义 clickable、刷新失败静默、筛选条溢出）。
 * 不含任何业务能力增减：路由、下载、分享行为与重构前一致。
 */
@Composable
fun DiscoverScreen(
    onOpenRelease: (owner: String, name: String) -> Unit = { _, _ -> },
    viewModel: DiscoverViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // 先取出可空错误：`uiState` 是委托属性，直接对它做智能转换不成立。
    val refreshError = uiState.refreshError

    // 标题由外壳 Frost 通栏统一绘制（本页在 AppScaffold 里已有 title）。
    // 原页面自绘大标题 + 一行「精选源项目 · Release 实时更新 · 支持镜像加速下载」，
    // 既是设计说明文案，也把两行 chip 挤到了通栏下面重叠。
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = FrostDimens.PagePadding)) {
        Spacer(Modifier.height(8.dp))

        // 刷新失败曾经完全静默（事件被消费方忽略），现在以可重试的错误行呈现。
        if (refreshError != null) {
            RefreshErrorRow(error = refreshError, onRetry = viewModel::refresh)
            Spacer(Modifier.height(8.dp))
        }

        // 榜单 tab（v0.11.0 N6 加「趋势」）与刷新同一行：刷新不该独占一整行。
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RankTab.entries.forEach { tab ->
                    FilterChip(
                        selected = uiState.rankTab == tab,
                        onClick = { viewModel.onRankTabSelected(tab) },
                        label = { Text(tab.labelText()) },
                    )
                }
            }
            TextButton(onClick = viewModel::refresh, enabled = !uiState.isRefreshing) {
                Text(stringResource(if (uiState.isRefreshing) R.string.refreshing else R.string.refresh))
            }
        }
        Spacer(Modifier.height(6.dp))

        when (uiState.rankTab) {
            RankTab.FEATURED ->
                FeaturedContent(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenRelease = onOpenRelease,
                )

            RankTab.TRENDING, RankTab.NEW, RankTab.HOT ->
                RankList(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenRelease = onOpenRelease,
                )
        }
    }
}

/** 精选 Tab：分类筛选 + 精选 Release 卡片。 */
@Composable
private fun FeaturedContent(
    uiState: DiscoverUiState,
    viewModel: DiscoverViewModel,
    onOpenRelease: (owner: String, name: String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // 6 个分类在窄屏上会溢出被裁切：改为可横向滚动，避免最后两项永远点不到。
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DiscoverCategory.entries.forEach { category ->
                FilterChip(
                    selected = uiState.category == category,
                    onClick = { viewModel.onCategorySelected(category) },
                    label = { Text(category.labelText()) },
                )
            }
        }
        Spacer(Modifier.height(FrostDimens.SectionGap))

        when {
            uiState.isRefreshing && uiState.items.isEmpty() -> LoadingBlock()

            uiState.items.isEmpty() -> EmptyBlock(text = stringResource(R.string.empty_featured))

            else ->
                LazyColumn(verticalArrangement = Arrangement.spacedBy(FrostDimens.CardGap)) {
                    items(uiState.items, key = { it.featured.fullName }) { item ->
                        DiscoverCard(
                            item = item,
                            onOpen = { onOpenRelease(item.featured.owner, item.featured.name) },
                            onShare = { viewModel.onShare(item) },
                        )
                    }
                }
        }
    }
}

@Composable
private fun DiscoverCard(
    item: DiscoverItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
) {
    val frost = LocalFrostColors.current
    val release = item.latestRelease
    // 简介优先用 README 首段，取不到才回退到内置 tagline（编辑文案通常只有一句话）。
    val intro = rememberRepoIntro(item.featured.fullName, item.featured.tagline)
    val cardDescription =
        stringResource(
            R.string.card_desc_featured,
            item.featured.fullName,
            intro,
        )

    FrostCard(
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = cardDescription },
        onClick = onOpen,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = item.featured.fullName,
                style = MaterialTheme.typography.titleMedium,
                color = frost.textPrimary,
                modifier = Modifier.weight(1f),
            )
            // 分享从卡片底部的 TextButton 挪到标题右侧：TextButton 自带 48dp 高度，
            // 放在底部等于每张卡凭空多出一整行，一屏少半张卡。
            Text(
                text = stringResource(R.string.share),
                style = MaterialTheme.typography.labelMedium,
                color = frost.primaryInk,
                modifier =
                    Modifier
                        .clickable(onClick = onShare)
                        .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = intro,
            style = MaterialTheme.typography.bodySmall,
            color = frost.textSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.featured.topics.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item.featured.topics.take(3).forEach { topic ->
                    Text(
                        text = "#$topic",
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.primaryInk,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text =
                if (release != null) {
                    stringResource(R.string.latest_release, release.tagName, release.assets.size)
                } else {
                    stringResource(R.string.no_release)
                },
            style = MaterialTheme.typography.labelMedium,
            color = if (release != null) frost.primaryInk else frost.textSecondary,
        )
        // v0.11.0 N7：仅 Release 资产下载数有公开字段；明示口径，不冒充仓库总下载数。
        val totalDownloads = release?.assets?.sumOf { it.downloadCount } ?: 0
        if (totalDownloads > 0) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.asset_downloads, totalDownloads),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
    }
}

/** 榜单列表（v0.11.0 N6）：语言筛选 + 趋势/新发布/热门仓库卡片，复用 Search API 结果。 */
@Composable
private fun RankList(
    uiState: DiscoverUiState,
    viewModel: DiscoverViewModel,
    onOpenRelease: (owner: String, name: String) -> Unit,
) {
    val frost = LocalFrostColors.current
    Column(modifier = Modifier.fillMaxSize()) {
        // 涨势榜先选时间段，再筛语言：今日/本周/本月是这一屏的主口径，放在语言之上。
        if (uiState.rankTab == RankTab.TRENDING) {
            RankWindowTabs(selected = uiState.rankWindow, onSelect = viewModel::onRankWindowSelected)
            Spacer(Modifier.height(8.dp))
        }
        // 10 个语言选项在手机宽度下必然溢出：可横向滚动，而不是把后几个裁掉。
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RankQueryFactory.LANGUAGES.forEach { language ->
                FilterChip(
                    selected = uiState.rankLanguage == language,
                    onClick = { viewModel.onRankLanguageSelected(language) },
                    label = { Text(language) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        uiState.rankNote?.let { note ->
            Text(
                text = note.asText(uiState.rankWindow),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textSecondary,
            )
            Spacer(Modifier.height(6.dp))
        }
        when {
            uiState.isRankLoading && uiState.rankItems.isEmpty() -> LoadingBlock()

            uiState.rankItems.isEmpty() ->
                EmptyBlock(
                    text =
                        if (uiState.rankTab == RankTab.TRENDING) {
                            stringResource(
                                R.string.empty_rank_window,
                                uiState.rankWindow.days,
                                uiState.rankWindow.starThreshold,
                            )
                        } else {
                            stringResource(R.string.empty_rank)
                        },
                )

            else ->
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(uiState.rankItems, key = { _, hit -> hit.id }) { index, hit ->
                        RankCard(
                            index = index + 1,
                            hit = hit,
                            onOpen = onOpenRelease,
                            delta = uiState.rankDeltas[hit.fullName],
                            windowDays = uiState.rankWindow.days,
                        )
                    }
                    // 榜单口径说明保留一次，不再每张卡片重复一遍。
                    item(key = "rank_disclaimer") {
                        Text(
                            text = stringResource(R.string.rank_disclaimer),
                            style = MaterialTheme.typography.labelSmall,
                            color = frost.textTertiary,
                        )
                    }
                }
        }
    }
}

/**
 * 时间段分段控件（0.21.0）：灰底容器内三段，选中项白底浮起。
 *
 * 不用 FilterChip 是因为三种口径是互斥的单选语义，分段控件一眼能看出"只能选一个"；
 * 用 `selectableGroup` + `Role.Tab` 让 TalkBack 报出"已选中"而不是"按钮"。
 */
@Composable
private fun RankWindowTabs(
    selected: RankWindow,
    onSelect: (RankWindow) -> Unit,
) {
    val frost = LocalFrostColors.current
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(frost.edgeL1)
                .padding(3.dp)
                .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        RankWindow.entries.forEach { window ->
            val active = window == selected
            Surface(
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelect(window) }),
                shape = RoundedCornerShape(10.dp),
                color = if (active) frost.glassL1 else Color.Transparent,
                shadowElevation = if (active) 2.dp else 0.dp,
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = window.labelText(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) frost.textPrimary else frost.textSecondary,
                    )
                }
            }
        }
    }
}

/**
 * 星标行（C3）：有真实增量时显示「★ 12,345 · 近 7 天 +123」，
 * 快照还没攒够就只显示总数——不编造增量。
 */
@Composable
private fun StarLine(
    hit: RepoHit,
    delta: Int?,
    windowDays: Int,
) {
    val frost = LocalFrostColors.current
    val hasDelta = delta != null && delta > 0
    Text(
        text =
            if (hasDelta) {
                stringResource(R.string.stars_with_delta, hit.stargazersCount, windowDays, delta ?: 0)
            } else {
                stringResource(R.string.stars, hit.stargazersCount)
            },
        style = MaterialTheme.typography.labelSmall,
        color = if (hasDelta) frost.primaryInk else frost.textSecondary,
    )
}

@Composable
private fun RankCard(
    index: Int,
    hit: RepoHit,
    delta: Int?,
    windowDays: Int,
    onOpen: (owner: String, name: String) -> Unit,
) {
    val frost = LocalFrostColors.current
    // 原实现用 fullName.split("/") 现拆现用，owner/name 缺失时静默失联；模型本就有 ownerLogin。
    val owner = hit.ownerLogin.ifBlank { hit.fullName.substringBefore("/") }
    val name = hit.fullName.removePrefix("$owner/")
    val canOpen = owner.isNotBlank() && name.isNotBlank() && name != hit.fullName
    val cardDescription =
        stringResource(
            R.string.card_desc_rank,
            hit.fullName,
            hit.stargazersCount,
            hit.forksCount,
        )
    // 更新时间按「N 分钟/小时/天前」显示：ISO 字符串直接铺在卡片里没人看得懂。
    val updatedLabel =
        hit.updatedAt?.let { iso ->
            minutesAgo(iso)?.let { minutes ->
                when {
                    minutes < 60L -> stringResource(R.string.updated_minutes, minutes.coerceAtLeast(1).toInt())
                    minutes < 1440L -> stringResource(R.string.updated_hours, (minutes / 60).toInt())
                    minutes < 43_200L -> stringResource(R.string.updated_days, (minutes / 1440).toInt())
                    else -> stringResource(R.string.updated_months, (minutes / 43_200).toInt())
                }
            }
        }

    FrostCard(
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = cardDescription },
        onClick = if (canOpen) ({ onOpen(owner, name) }) else null,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row {
            // 序号列固定 22dp：参考稿的榜单感来自这一列，宽度不固定会让名称起点参差。
            Text(
                text = index.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = frost.textTertiary,
                modifier = Modifier.width(22.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = hit.fullName,
                    style = MaterialTheme.typography.titleSmall,
                    color = frost.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                hit.description?.takeIf { it.isNotBlank() }?.let { desc ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    hit.language?.let { language ->
                        Text(
                            text = "● $language",
                            style = MaterialTheme.typography.labelSmall,
                            color = frost.textSecondary,
                        )
                    }
                    StarLine(hit = hit, delta = delta, windowDays = windowDays)
                    Text(
                        text = stringResource(R.string.forks, hit.forksCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.textSecondary,
                    )
                    updatedLabel?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = frost.textTertiary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** ISO 8601 → 距今分钟数；解析失败返回 null（不猜、不显示假时间）。 */
private fun minutesAgo(iso: String): Long? {
    val parsed =
        runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }
                .parse(iso)
        }.getOrNull() ?: return null
    return (System.currentTimeMillis() - parsed.time) / 60_000L
}

@Composable
private fun LoadingBlock() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun EmptyBlock(text: String) {
    val frost = LocalFrostColors.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = frost.textSecondary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** 刷新失败：文案由语义错误类型映射，礼貌级 liveRegion 保证出错时读屏会播报。 */
@Composable
private fun RefreshErrorRow(
    error: DiscoverError,
    onRetry: () -> Unit,
) {
    val frost = LocalFrostColors.current
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            text = error.asText(),
            style = MaterialTheme.typography.bodyMedium,
            color = frost.danger,
        )
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}

/** 语义错误类型 → 界面文案（"怎么说"归界面层，ViewModel 不产出字符串）。 */
@Composable
private fun DiscoverError.asText(): String =
    when (this) {
        DiscoverError.Unauthorized -> stringResource(R.string.error_unauthorized)
        DiscoverError.RateLimited -> stringResource(R.string.error_rate_limited)
        DiscoverError.NotFound -> stringResource(R.string.error_not_found)
        is DiscoverError.Network -> stringResource(R.string.error_network, cause)
        is DiscoverError.Http -> stringResource(R.string.error_http, code)
        DiscoverError.Unknown -> stringResource(R.string.error_unknown)
    }

/** 榜单口径 → 文案；趋势口径带窗口天数（今日/本周/本月三种窗口共用一句模板）。 */
@Composable
private fun RankNoteKind.asText(window: RankWindow): String =
    when (this) {
        RankNoteKind.TRENDING -> stringResource(R.string.rank_note_trending, window.days)
        RankNoteKind.NEW -> stringResource(R.string.rank_note_new)
        RankNoteKind.HOT -> stringResource(R.string.rank_note_hot)
    }

@Composable
private fun RankWindow.labelText(): String =
    stringResource(
        when (this) {
            RankWindow.TODAY -> R.string.rank_window_today
            RankWindow.WEEK -> R.string.rank_window_week
            RankWindow.MONTH -> R.string.rank_window_month
        },
    )

@Composable
private fun RankTab.labelText(): String =
    stringResource(
        when (this) {
            RankTab.FEATURED -> R.string.tab_featured
            RankTab.TRENDING -> R.string.tab_trending
            RankTab.NEW -> R.string.tab_new
            RankTab.HOT -> R.string.tab_hot
        },
    )

@Composable
private fun DiscoverCategory.labelText(): String =
    stringResource(
        when (this) {
            DiscoverCategory.ALL -> R.string.category_all
            DiscoverCategory.ANDROID -> R.string.category_android
            DiscoverCategory.DEVELOPER -> R.string.category_developer
            DiscoverCategory.MEDIA -> R.string.category_media
            DiscoverCategory.UTILITY -> R.string.category_utility
            DiscoverCategory.GAMES -> R.string.category_games
        },
    )
