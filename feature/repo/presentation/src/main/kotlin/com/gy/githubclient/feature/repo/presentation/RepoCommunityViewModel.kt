/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.repo.domain.model.RepoTag
import com.gy.githubclient.feature.repo.domain.model.RepoUser
import com.gy.githubclient.feature.repo.domain.usecase.ListStargazersUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListTagsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListWatchersUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 社区页的三个 Tab（M21）。 */
enum class CommunityTab {
    Tags,
    Stargazers,
    Watchers,
}

/**
 * 社区页 UI 状态（M21）。
 *
 * 三个列表分开存而不是共用一个 `items`：
 * 切 Tab 再切回来时不该重新发请求，也不该看到上一个 Tab 的残留。
 */
data class RepoCommunityUiState(
    val tab: CommunityTab = CommunityTab.Tags,
    val tags: List<RepoTag> = emptyList(),
    val stargazers: List<RepoUser> = emptyList(),
    val watchers: List<RepoUser> = emptyList(),
    val loading: Boolean = false,
    val error: Boolean = false,
    /** 已经拉过的 Tab：切回时不重复请求。 */
    val loaded: Set<CommunityTab> = emptySet(),
) {
    /** 当前 Tab 是否为空（用于区分"还在加载"与"确实没有数据"）。 */
    val currentIsEmpty: Boolean
        get() =
            when (tab) {
                CommunityTab.Tags -> tags.isEmpty()
                CommunityTab.Stargazers -> stargazers.isEmpty()
                CommunityTab.Watchers -> watchers.isEmpty()
            }
}

/** 仓库社区页 ViewModel（M21）：标签 / Star 者 / Watch 者，全部只读。 */
class RepoCommunityViewModel(
    private val listTags: ListTagsUseCase,
    private val listStargazers: ListStargazersUseCase,
    private val listWatchers: ListWatchersUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(RepoCommunityUiState())
    val uiState: StateFlow<RepoCommunityUiState> = _uiState.asStateFlow()

    private var owner = ""
    private var name = ""

    fun init(
        owner: String,
        name: String,
    ) {
        this.owner = owner
        this.name = name
        _uiState.value = RepoCommunityUiState()
        load(CommunityTab.Tags)
    }

    fun selectTab(tab: CommunityTab) {
        if (_uiState.value.tab == tab) return
        _uiState.value = _uiState.value.copy(tab = tab, error = false)
        load(tab)
    }

    /** 拉取某个 Tab；已拉过则直接返回，避免来回切 Tab 打请求。 */
    fun load(tab: CommunityTab = _uiState.value.tab) {
        if (tab in _uiState.value.loaded) return
        _uiState.value = _uiState.value.copy(loading = true, error = false)
        viewModelScope.launch {
            val next =
                when (tab) {
                    CommunityTab.Tags -> applyTags(listTags(owner, name))
                    CommunityTab.Stargazers -> applyUsers(CommunityTab.Stargazers, listStargazers(owner, name))
                    CommunityTab.Watchers -> applyUsers(CommunityTab.Watchers, listWatchers(owner, name))
                }
            _uiState.value = next.copy(loading = false)
        }
    }

    /** 失败后重试当前 Tab：先把 loaded 标记清掉，否则 load() 会直接返回。 */
    fun retry() {
        val tab = _uiState.value.tab
        _uiState.value = _uiState.value.copy(loaded = _uiState.value.loaded - tab, error = false)
        load(tab)
    }

    private fun applyTags(result: NetworkResult<List<RepoTag>>): RepoCommunityUiState =
        when (result) {
            is NetworkResult.Success ->
                _uiState.value.copy(
                    tags = result.data,
                    loaded = _uiState.value.loaded + CommunityTab.Tags,
                )

            is NetworkResult.Failure -> _uiState.value.copy(error = true)
        }

    private fun applyUsers(
        tab: CommunityTab,
        result: NetworkResult<List<RepoUser>>,
    ): RepoCommunityUiState =
        when (result) {
            is NetworkResult.Success ->
                when (tab) {
                    CommunityTab.Stargazers ->
                        _uiState.value.copy(
                            stargazers = result.data,
                            loaded = _uiState.value.loaded + tab,
                        )

                    CommunityTab.Watchers ->
                        _uiState.value.copy(
                            watchers = result.data,
                            loaded = _uiState.value.loaded + tab,
                        )

                    // Tags 走 applyTags；这里保持状态不变，避免新增 Tab 时静默吞数据。
                    CommunityTab.Tags -> _uiState.value
                }

            is NetworkResult.Failure -> _uiState.value.copy(error = true)
        }
}
