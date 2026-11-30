/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.search.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.link.GitHubLink
import com.gy.githubclient.core.domain.link.GitHubLinkParser
import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationError
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.profile.domain.usecase.IsFollowingUseCase
import com.gy.githubclient.feature.profile.domain.usecase.SetFollowingUseCase
import com.gy.githubclient.feature.repo.domain.usecase.SetStarredUseCase
import com.gy.githubclient.feature.search.domain.model.CodeHit
import com.gy.githubclient.feature.search.domain.model.CommitHit
import com.gy.githubclient.feature.search.domain.model.IssueHit
import com.gy.githubclient.feature.search.domain.model.RepoHit
import com.gy.githubclient.feature.search.domain.model.SearchHit
import com.gy.githubclient.feature.search.domain.model.SearchQuery
import com.gy.githubclient.feature.search.domain.model.SearchResult
import com.gy.githubclient.feature.search.domain.model.SearchType
import com.gy.githubclient.feature.search.domain.model.UserHit
import com.gy.githubclient.feature.search.domain.usecase.SearchUseCase
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** 搜索页 UI 状态。 */
data class SearchUiState(
    val term: String = "",
    val type: SearchType = SearchType.REPOSITORY,
    val hits: List<SearchHit> = emptyList(),
    val totalCount: Int = 0,
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasNextPage: Boolean = false,
    /** 下一页的相对路径（来自 `Link: rel="next"`）；续拉直接用它，不再算页码。 */
    val nextPagePath: String? = null,
    val hasSearched: Boolean = false,
    /** 输入框内容恰好是一条 GitHub 链接时识别出的目标（v0.16.0，ghlink 移植）。 */
    val detectedLink: GitHubLink? = null,
    /** 本会话内已加星的仓库（fullName），用于结果卡片状态显示；GitHub PUT star 幂等，重发无害。 */
    val starredFullNames: Set<String> = emptySet(),
    /** 本会话内已确认的关注状态（login -> following）；未确认的用户不在 Map 中。 */
    val followStatus: Map<String, Boolean> = emptyMap(),
)

sealed interface SearchEvent {
    data class ShowMessage(
        val message: SearchMessage,
    ) : SearchEvent
}

/**
 * 需要提示给用户的消息（**语义化**，不含文案）。
 *
 * 文案属于界面层：ViewModel 只说"发生了什么"，界面负责怎么说——
 * 这样 ViewModel 里不会留下中文字面量（M0-18），也能按语言本地化。
 */
sealed interface SearchMessage {
    /** 收藏成功。 */
    data class Starred(
        val fullName: String,
    ) : SearchMessage

    /** 本会话已收藏过，重复点击。 */
    data class AlreadyStarred(
        val fullName: String,
    ) : SearchMessage

    /** 状态未知时首次点击，查询发现已关注（提示再次点击可取消）。 */
    data class AlreadyFollowing(
        val login: String,
    ) : SearchMessage

    /** 关注 / 取关成功。 */
    data class FollowChanged(
        val login: String,
        val following: Boolean,
    ) : SearchMessage

    /** 请求失败。 */
    data class Error(
        val context: Context,
        val kind: Kind,
        val code: Int? = null,
        val detail: String? = null,
    ) : SearchMessage {
        /** 失败发生在哪类动作上：搜索 or 收藏（两者 403/文案语义不同）。 */
        enum class Context {
            SEARCH,
            STAR,
        }

        enum class Kind {
            UNAUTHORIZED,
            FORBIDDEN,
            RATE_LIMITED,
            NOT_FOUND,
            CONFLICT,
            VALIDATION,
            NETWORK,
            HTTP,
            UNKNOWN,
        }
    }
}

/**
 * 搜索 ViewModel：
 * - 关键字输入经 300ms 防抖 + distinctUntilChanged 后自动发起搜索。
 * - 切换类别重置结果并重新搜索；「加载更多」按页追加。
 * - 结果保存在内存（不落 Room），符合搜索时效性优先的设计。
 */
@OptIn(FlowPreview::class)
class SearchViewModel(
    private val search: SearchUseCase,
    private val setStarred: SetStarredUseCase,
    private val isFollowing: IsFollowingUseCase,
    private val setFollowing: SetFollowingUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val _events = Channel<SearchEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private val termFlow = MutableStateFlow("")

    init {
        viewModelScope.launch {
            termFlow
                .debounce(DEBOUNCE_MS)
                .distinctUntilChanged()
                .collect { term -> performSearch(term) }
        }
    }

    fun onTermChange(term: String) {
        _uiState.value =
            _uiState.value.copy(
                term = term,
                detectedLink = GitHubLinkParser.parse(term),
            )
        termFlow.value = term
    }

    fun onTypeSelected(type: SearchType) {
        if (type == _uiState.value.type) return
        _uiState.value = _uiState.value.copy(type = type, hits = emptyList(), hasSearched = false)
        viewModelScope.launch { performSearch(_uiState.value.term) }
    }

    fun loadMore() {
        val state = _uiState.value
        val nextPath = state.nextPagePath
        if (state.isLoadingMore || nextPath == null || state.term.isBlank()) return
        // 续拉跟随上一页 Link 给出的路径：页码算术（hits.size / PAGE_SIZE + 1）在单页条数
        // 不等于 PAGE_SIZE 时会把同一页请求两次或直接跳过一页。
        val query = SearchQuery(term = state.term, type = state.type)
        viewModelScope.launch {
            _uiState.value = state.copy(isLoadingMore = true)
            when (val result = search.continueFrom(nextPath, query)) {
                is NetworkResult.Success -> {
                    val data = result.data
                    _uiState.value =
                        _uiState.value.copy(
                            hits = _uiState.value.hits + data.items,
                            hasNextPage = data.hasNextPage,
                            nextPagePath = data.nextPagePath,
                            isLoadingMore = false,
                        )
                }

                is NetworkResult.Failure -> {
                    _uiState.value = _uiState.value.copy(isLoadingMore = false)
                    _events.trySend(SearchEvent.ShowMessage(errorMessage(result.error)))
                }
            }
        }
    }

    /**
     * 收藏搜索结果中的仓库（用户主动单次动作，PUT star 幂等）。
     * 仅在「用户主动点击」时调用；不提供任何批量/定时路径以符合 GitHub AUP。
     */
    fun starRepository(hit: RepoHit) {
        val state = _uiState.value
        if (hit.fullName in state.starredFullNames) {
            _events.trySend(SearchEvent.ShowMessage(SearchMessage.AlreadyStarred(hit.fullName)))
            return
        }
        viewModelScope.launch {
            when (val result = setStarred(hit.ownerLogin, hit.fullName.substringAfter("/"), starred = true)) {
                is NetworkResult.Success -> {
                    _uiState.value =
                        _uiState.value.copy(starredFullNames = _uiState.value.starredFullNames + hit.fullName)
                    _events.trySend(SearchEvent.ShowMessage(SearchMessage.Starred(hit.fullName)))
                }

                is NetworkResult.Failure ->
                    _events.trySend(
                        SearchEvent.ShowMessage(
                            searchErrorOf(result.error, context = SearchMessage.Error.Context.STAR),
                        ),
                    )
            }
        }
    }

    /**
     * 关注 / 取关用户：
     * - 状态未知时先查询，已关注则只提示「再次点击可取消」，避免首次点击误取关；
     * - 状态已知时直接切换。
     */
    fun toggleFollow(hit: UserHit) {
        viewModelScope.launch {
            val known = _uiState.value.followStatus[hit.login]
            val currently =
                known ?: when (val result = isFollowing(hit.login)) {
                    is NetworkResult.Success -> result.data
                    is NetworkResult.Failure -> {
                        _events.trySend(SearchEvent.ShowMessage(errorMessage(result.error)))
                        return@launch
                    }
                }
            if (known == null && currently) {
                _uiState.value =
                    _uiState.value.copy(followStatus = _uiState.value.followStatus + (hit.login to true))
                _events.trySend(SearchEvent.ShowMessage(SearchMessage.AlreadyFollowing(hit.login)))
                return@launch
            }
            val next = !currently
            when (val result = setFollowing(hit.login, next)) {
                is MutationResult.Success -> {
                    _uiState.value =
                        _uiState.value.copy(followStatus = _uiState.value.followStatus + (hit.login to next))
                    _events.trySend(
                        SearchEvent.ShowMessage(SearchMessage.FollowChanged(hit.login, following = next)),
                    )
                }

                is MutationResult.Failure ->
                    _events.trySend(SearchEvent.ShowMessage(followErrorMessage(result.error)))
            }
        }
    }

    private suspend fun performSearch(term: String) {
        val state = _uiState.value
        // 输入的是 GitHub 链接：展示「在应用内打开」卡片，不消耗搜索额度。
        if (term.isBlank() || GitHubLinkParser.parse(term) != null) {
            _uiState.value =
                state.copy(
                    hits = emptyList(),
                    hasSearched = false,
                    isSearching = false,
                    nextPagePath = null,
                    detectedLink = GitHubLinkParser.parse(term),
                )
            return
        }
        val query = SearchQuery(term = term, type = state.type, page = 1)
        _uiState.value = state.copy(isSearching = true, hasSearched = true)
        when (val result = search(query)) {
            is NetworkResult.Success -> {
                val data: SearchResult<SearchHit> = result.data
                _uiState.value =
                    _uiState.value.copy(
                        hits = data.items,
                        totalCount = data.totalCount,
                        hasNextPage = data.hasNextPage,
                        nextPagePath = data.nextPagePath,
                        isSearching = false,
                    )
            }

            is NetworkResult.Failure -> {
                _uiState.value = _uiState.value.copy(isSearching = false, hits = emptyList(), nextPagePath = null)
                _events.trySend(SearchEvent.ShowMessage(errorMessage(result.error)))
            }
        }
    }

    /** 搜索失败 → 语义错误（顶层便于单测）。 */
    private fun errorMessage(
        error: ApiError,
        context: SearchMessage.Error.Context = SearchMessage.Error.Context.SEARCH,
    ): SearchMessage.Error = searchErrorOf(error, context)

    /** 关注写操作失败 → 语义错误。 */
    private fun followErrorMessage(error: MutationError): SearchMessage.Error =
        when (error) {
            MutationError.Unauthorized -> SearchMessage.Error(SearchMessage.Error.Context.SEARCH, SearchMessage.Error.Kind.UNAUTHORIZED)
            is MutationError.Forbidden ->
                SearchMessage.Error(
                    SearchMessage.Error.Context.SEARCH,
                    SearchMessage.Error.Kind.FORBIDDEN,
                    detail = error.message,
                )
            MutationError.NotFound -> SearchMessage.Error(SearchMessage.Error.Context.SEARCH, SearchMessage.Error.Kind.NOT_FOUND)
            is MutationError.Conflict ->
                SearchMessage.Error(
                    SearchMessage.Error.Context.SEARCH,
                    SearchMessage.Error.Kind.CONFLICT,
                    detail = error.message,
                )
            is MutationError.Validation ->
                SearchMessage.Error(
                    SearchMessage.Error.Context.SEARCH,
                    SearchMessage.Error.Kind.VALIDATION,
                    detail = error.message,
                )
            is MutationError.RateLimited -> SearchMessage.Error(SearchMessage.Error.Context.SEARCH, SearchMessage.Error.Kind.RATE_LIMITED)
            is MutationError.Server ->
                SearchMessage.Error(
                    SearchMessage.Error.Context.SEARCH,
                    SearchMessage.Error.Kind.HTTP,
                    code = error.status,
                )
            is MutationError.Network ->
                SearchMessage.Error(
                    SearchMessage.Error.Context.SEARCH,
                    SearchMessage.Error.Kind.NETWORK,
                    detail = error.cause,
                )
            is MutationError.Unknown ->
                SearchMessage.Error(
                    SearchMessage.Error.Context.SEARCH,
                    SearchMessage.Error.Kind.UNKNOWN,
                    code = error.status,
                    detail = error.message,
                )
        }

    private companion object {
        const val DEBOUNCE_MS = 300L
    }
}

/** 搜索 / 收藏失败 → 语义错误（顶层便于单测，不依赖 ViewModel 构造）。 */
internal fun searchErrorOf(
    error: ApiError,
    context: SearchMessage.Error.Context = SearchMessage.Error.Context.SEARCH,
): SearchMessage.Error =
    when (error) {
        ApiError.Unauthorized -> SearchMessage.Error(context, SearchMessage.Error.Kind.UNAUTHORIZED)
        is ApiError.RateLimited -> SearchMessage.Error(context, SearchMessage.Error.Kind.RATE_LIMITED)
        ApiError.NotFound -> SearchMessage.Error(context, SearchMessage.Error.Kind.NOT_FOUND)
        is ApiError.Network -> SearchMessage.Error(context, SearchMessage.Error.Kind.NETWORK, detail = error.cause)
        is ApiError.Http -> SearchMessage.Error(context, SearchMessage.Error.Kind.HTTP, code = error.code)
        is ApiError.Unknown ->
            SearchMessage.Error(context, SearchMessage.Error.Kind.UNKNOWN, detail = error.message)
    }

/** 供 UI 展示的结果副标题。 */
fun SearchHit.subtitle(): String =
    when (this) {
        is RepoHit -> description ?: fullName
        is CodeHit -> "$repositoryFullName · $path"
        is IssueHit -> "#$number · $repositoryFullName"
        is UserHit -> accountType
        is CommitHit -> "$repositoryFullName · ${sha.take(7)}"
    }
