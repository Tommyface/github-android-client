/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.download.DownloadEnqueuer
import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.domain.share.ShareManager
import com.gy.githubclient.feature.discover.domain.model.DiscoverCategory
import com.gy.githubclient.feature.discover.domain.model.DiscoverItem
import com.gy.githubclient.feature.discover.domain.model.MirrorDownloadLink
import com.gy.githubclient.feature.discover.domain.model.RankQueryFactory
import com.gy.githubclient.feature.discover.domain.model.RankWindow
import com.gy.githubclient.feature.discover.domain.model.ReleaseAsset
import com.gy.githubclient.feature.discover.domain.usecase.BuildShareTextUseCase
import com.gy.githubclient.feature.discover.domain.usecase.ObserveDiscoverUseCase
import com.gy.githubclient.feature.discover.domain.usecase.RankStarDeltasUseCase
import com.gy.githubclient.feature.discover.domain.usecase.RecordRankSnapshotsUseCase
import com.gy.githubclient.feature.discover.domain.usecase.RefreshDiscoverUseCase
import com.gy.githubclient.feature.discover.domain.usecase.ResolveDownloadLinkUseCase
import com.gy.githubclient.feature.search.domain.model.RepoHit
import com.gy.githubclient.feature.search.domain.model.SearchOrder
import com.gy.githubclient.feature.search.domain.model.SearchQuery
import com.gy.githubclient.feature.search.domain.model.SearchType
import com.gy.githubclient.feature.search.domain.usecase.SearchUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 榜单类型：精选 / 趋势（v0.11.0 N6）/ 新发布 / 热门。 */
enum class RankTab {
    FEATURED,
    TRENDING,
    NEW,
    HOT,
}

/**
 * 榜单口径说明的分类。
 *
 * 只表达"哪种口径"，文案留在界面层（`RankNoteKind.asText()`）——
 * 原先 ViewModel 直接返回中文句子，属于「ViewModel 输出界面文案」的历史缺陷。
 */
enum class RankNoteKind {
    TRENDING,
    NEW,
    HOT,
}

/**
 * 刷新失败的原因分类。
 *
 * 同样只给分类不给文案；保留原始 `cause` / `code` 供界面层带参数展示，
 * 避免为了"不出现字符串"而把可用信息（如 HTTP 状态码）丢掉。
 */
sealed interface DiscoverError {
    data object Unauthorized : DiscoverError

    data object RateLimited : DiscoverError

    data object NotFound : DiscoverError

    data class Network(
        val cause: String,
    ) : DiscoverError

    data class Http(
        val code: Int,
    ) : DiscoverError

    data object Unknown : DiscoverError
}

/** 发现页 UI 状态。 */
data class DiscoverUiState(
    val allItems: List<DiscoverItem> = emptyList(),
    val category: DiscoverCategory = DiscoverCategory.ALL,
    val isRefreshing: Boolean = false,
    /** 刷新失败原因；null 表示无错误。 */
    val refreshError: DiscoverError? = null,
    val rankTab: RankTab = RankTab.FEATURED,
    val rankItems: List<RepoHit> = emptyList(),
    val isRankLoading: Boolean = false,
    /** v0.11.0 N6：语言筛选，取值为 RankQueryFactory.LANGUAGES 之一。 */
    val rankLanguage: String = RankQueryFactory.LANGUAGES.first(),
    /** 0.21.0：涨势榜的时间窗口（今日/本周/本月），只在「趋势」tab 下生效。 */
    val rankWindow: RankWindow = RankWindow.MONTH,
    /** 榜单查询口径（非官方近似标注），随 tab 变化；精选页为 null。 */
    val rankNote: RankNoteKind? = null,
    /**
     * C3：近 N 天的 star 增量（fullName → 增量）。
     *
     * 快照攒够一个窗口之前这里为空——界面显示总数，不编造增量。
     */
    val rankDeltas: Map<String, Int> = emptyMap(),
) {
    /** 按当前分类筛选后的可见列表（派生，不额外存储）。 */
    val items: List<DiscoverItem>
        get() =
            if (category == DiscoverCategory.ALL) {
                allItems
            } else {
                allItems.filter { it.featured.category == category }
            }
}

/**
 * 商店发现 ViewModel：
 * - 观察 Room 发现列表并按分类筛选；
 * - 刷新触发并发 Release 拉取，失败原因以语义类型暴露给界面层；
 * - 榜单 tab / 语言切换时复用 Search API 拉仓库榜。
 */
@Suppress("LongParameterList") // 7 个用例注入，属 ViewModel 聚合入口的常规形态（拆分见债务 D-03）
class DiscoverViewModel(
    private val observeDiscover: ObserveDiscoverUseCase,
    private val refreshDiscover: RefreshDiscoverUseCase,
    private val resolveLink: ResolveDownloadLinkUseCase,
    private val buildShareText: BuildShareTextUseCase,
    private val shareManager: ShareManager,
    private val enqueueDownload: DownloadEnqueuer,
    private val searchRepos: SearchUseCase,
    private val recordRankSnapshots: RecordRankSnapshotsUseCase,
    private val rankStarDeltas: RankStarDeltasUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            observeDiscover().collect { all ->
                _uiState.value = _uiState.value.copy(allItems = all)
            }
        }
        refresh()
    }

    fun onCategorySelected(category: DiscoverCategory) {
        // 仅切换分类，派生属性会即时重算可见列表，无需重复订阅或请求网络。
        _uiState.value = _uiState.value.copy(category = category)
    }

    /** 切换榜单 tab；非精选时按排序拉取仓库榜（v0.10.0 N5 / v0.11.0 N6 趋势）。 */
    fun onRankTabSelected(tab: RankTab) {
        _uiState.value = _uiState.value.copy(rankTab = tab)
        if (tab == RankTab.FEATURED) return
        loadRank(tab, _uiState.value.rankLanguage, _uiState.value.rankWindow)
    }

    /** v0.11.0 N6：切换语言筛选后重拉当前榜单。 */
    fun onRankLanguageSelected(language: String) {
        _uiState.value = _uiState.value.copy(rankLanguage = language)
        val tab = _uiState.value.rankTab
        if (tab != RankTab.FEATURED) loadRank(tab, language, _uiState.value.rankWindow)
    }

    /**
     * 0.21.0：切换涨势窗口（今日/本周/本月）。
     *
     * 只在「趋势」tab 有意义——「新发布」「热门」不带 created 过滤，换窗口不影响结果，
     * 因此这两个 tab 下不重拉，避免用户看到无意义的加载。
     */
    fun onRankWindowSelected(window: RankWindow) {
        _uiState.value = _uiState.value.copy(rankWindow = window)
        val tab = _uiState.value.rankTab
        if (tab == RankTab.TRENDING) loadRank(tab, _uiState.value.rankLanguage, window)
    }

    private fun loadRank(
        tab: RankTab,
        language: String,
        window: RankWindow,
    ) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRankLoading = true, rankNote = tab.toRankNoteKind())
            val trending = tab == RankTab.TRENDING
            val term =
                if (trending) {
                    RankQueryFactory.buildTrendTerm(language, window, RankQueryFactory.sinceDateFor(window))
                } else {
                    RankQueryFactory.buildTerm(language, RankQueryFactory.sinceDate(), trending = false)
                }
            val query =
                SearchQuery(
                    term = term,
                    type = SearchType.REPOSITORY,
                    sort = if (tab == RankTab.NEW) "updated" else "stars",
                    order = SearchOrder.DESC,
                    perPage = RANK_PER_PAGE,
                )
            when (val result = searchRepos(query)) {
                is NetworkResult.Success -> {
                    val hits = result.data.items.filterIsInstance<RepoHit>()
                    // 本模块没引 kotlinx-datetime，用 JDK 的日历取本地日期即可。
                    val today =
                        java.text
                            .SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                            .format(java.util.Date())
                    // 打开榜单顺手采样：这一行就是明天/下周能算出增量的唯一来源。
                    recordRankSnapshots(hits.map { it.fullName to it.stargazersCount }, today)
                    val deltas = rankStarDeltas(hits.map { it.fullName }, today, window.days)
                    _uiState.value =
                        _uiState.value.copy(
                            rankItems = hits,
                            rankDeltas = deltas,
                            isRankLoading = false,
                        )
                }

                is NetworkResult.Failure ->
                    _uiState.value =
                        _uiState.value.copy(rankItems = emptyList(), isRankLoading = false)
            }
        }
    }

    private fun RankTab.toRankNoteKind(): RankNoteKind? =
        when (this) {
            RankTab.FEATURED -> null
            RankTab.TRENDING -> RankNoteKind.TRENDING
            RankTab.NEW -> RankNoteKind.NEW
            RankTab.HOT -> RankNoteKind.HOT
        }

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true, refreshError = null)
            when (val result = refreshDiscover()) {
                is NetworkResult.Success -> {
                    _uiState.value = _uiState.value.copy(isRefreshing = false)
                }

                is NetworkResult.Failure -> {
                    _uiState.value =
                        _uiState.value.copy(
                            isRefreshing = false,
                            refreshError = result.error.toDiscoverError(),
                        )
                }
            }
        }
    }

    /** 分享当前精选条目（系统分享面板由注入的 ShareManager 触发）。 */
    fun onShare(item: DiscoverItem) {
        shareManager.shareText(buildShareText(item))
    }

    private fun ApiError.toDiscoverError(): DiscoverError =
        when (this) {
            is ApiError.Unauthorized -> DiscoverError.Unauthorized
            is ApiError.RateLimited -> DiscoverError.RateLimited
            is ApiError.NotFound -> DiscoverError.NotFound
            is ApiError.Network -> DiscoverError.Network(cause)
            is ApiError.Http -> DiscoverError.Http(code)
            is ApiError.Unknown -> DiscoverError.Unknown
        }

    /**
     * 解析资产的镜像 / 直链。
     *
     * 注意：版本详情页已改用 `ReleaseListViewModel` 自取数据（债务 D-03 已清），
     * 本类这两个方法目前无调用方；保留是为了不动构造依赖与 Koin 装配，
     * 后续如确认无人复用，可连同 `resolveLink` / `enqueueDownload` 一起移除。
     */
    fun resolveDownload(assetUrl: String): MirrorDownloadLink = resolveLink(assetUrl)

    /** 提交 Release 资产下载任务到下载管理器（App 内下载，支持断点续传与镜像）。 */
    fun onDownloadAsset(
        asset: ReleaseAsset,
        owner: String,
        name: String,
        tag: String,
    ) {
        val link = resolveLink(asset.downloadUrl)
        val request = buildAssetDownloadRequest(asset, owner, name, tag, link)
        viewModelScope.launch {
            // 入队失败（Room 写库异常、WorkManager 未初始化、主键冲突）不能崩 UI：
            // 原实现裸 launch，异常直接落到主线程未捕获处理器，表现为点下载闪退。
            runCatching { enqueueDownload.enqueue(request) }
                .onFailure { it.printStackTrace() }
        }
    }

    private companion object {
        const val RANK_PER_PAGE = 20
    }
}
