/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.download.DownloadEnqueuer
import com.gy.githubclient.core.domain.download.DownloadRequest
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.repo.domain.model.Branch
import com.gy.githubclient.feature.repo.domain.model.CheckOverview
import com.gy.githubclient.feature.repo.domain.model.Contributor
import com.gy.githubclient.feature.repo.domain.model.ForkItem
import com.gy.githubclient.feature.repo.domain.model.IssueDetail
import com.gy.githubclient.feature.repo.domain.model.PullFile
import com.gy.githubclient.feature.repo.domain.model.IssueItem
import com.gy.githubclient.feature.repo.domain.model.LanguageShare
import com.gy.githubclient.feature.repo.domain.model.Milestone
import com.gy.githubclient.feature.repo.domain.model.Readme
import com.gy.githubclient.feature.repo.domain.model.RepoFilter
import com.gy.githubclient.feature.repo.domain.model.RepoLabel
import com.gy.githubclient.feature.repo.domain.model.RepoType
import com.gy.githubclient.feature.repo.domain.model.Repository
import com.gy.githubclient.feature.repo.domain.model.StarHistory
import com.gy.githubclient.feature.repo.domain.usecase.ForkRepositoryUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetCheckOverviewUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetIssueDetailUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListPullFilesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetLanguagesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetReadmeUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetRepositoryUseCase
import com.gy.githubclient.feature.repo.domain.usecase.GetStarHistoryUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListBranchesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListContributorsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListForksUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListIssuesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListLabelsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListMilestonesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ObserveRepositoriesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.RefreshRepositoriesUseCase
import com.gy.githubclient.feature.repo.domain.usecase.SetStarredUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 仓库列表 UI 状态。 */
data class RepoListUiState(
    val filter: RepoFilter = RepoFilter(),
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val query: String = "",
)

/** 一次性事件。 */
sealed interface RepoEvent {
    data class ShowMessage(
        val message: RepoMessage,
    ) : RepoEvent

    data object OpenDetail : RepoEvent
}

/** README 加载状态。 */
sealed class ReadmeUiState {
    data object Idle : ReadmeUiState()

    data object Loading : ReadmeUiState()

    data object NotAvailable : ReadmeUiState()

    data class Loaded(
        val readme: Readme,
    ) : ReadmeUiState()
}

/**
 * 仓库列表 ViewModel：
 * - [repositories] 由 filter 驱动观察 Room 缓存，切换筛选条件自动换流。
 * - 刷新/加 star 走网络，失败以事件提示，缓存数据始终保持可见。
 */
@Suppress("LongParameterList") // 用例逐一显式注入（Koin 构造式 DI），超出阈值属预期
class RepoViewModel(
    private val observeRepositories: ObserveRepositoriesUseCase,
    private val refreshRepositories: RefreshRepositoriesUseCase,
    private val setStarred: SetStarredUseCase,
    private val forkRepository: ForkRepositoryUseCase,
    private val getRepository: GetRepositoryUseCase,
    private val listBranches: ListBranchesUseCase,
    private val getReadme: GetReadmeUseCase,
    private val getStarHistory: GetStarHistoryUseCase,
    private val listIssues: ListIssuesUseCase,
    private val getIssueDetail: GetIssueDetailUseCase,
    private val listPullFiles: ListPullFilesUseCase,
    private val getCheckOverview: GetCheckOverviewUseCase,
    private val getLanguages: GetLanguagesUseCase,
    private val listContributors: ListContributorsUseCase,
    private val listLabels: ListLabelsUseCase,
    private val listMilestones: ListMilestonesUseCase,
    private val listForks: ListForksUseCase,
    private val enqueueDownload: DownloadEnqueuer,
) : ViewModel() {
    private val _uiState = MutableStateFlow(RepoListUiState())
    val uiState: StateFlow<RepoListUiState> = _uiState.asStateFlow()

    /** 当前筛选下的仓库缓存列表（SSOT）。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    val repositories: StateFlow<List<Repository>> =
        _uiState
            .flatMapLatest { state ->
                val flow = observeRepositories(state.filter)
                if (state.query.isBlank()) {
                    flow
                } else {
                    // 简单内存过滤；查询关键字仅作用于当前已缓存列表。
                    flow.map { list ->
                        list.filter { repo ->
                            repo.name.contains(state.query, ignoreCase = true) ||
                                repo.fullName.contains(state.query, ignoreCase = true) ||
                                repo.description?.contains(state.query, ignoreCase = true) == true
                        }
                    }
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyList(),
            )

    private val _events = Channel<RepoEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** 详情页状态。 */
    private val _detail = MutableStateFlow<Repository?>(null)
    val detail: StateFlow<Repository?> = _detail.asStateFlow()

    private val _branches = MutableStateFlow<List<Branch>>(emptyList())
    val branches: StateFlow<List<Branch>> = _branches.asStateFlow()

    /**
     * 当前选中的 ref（v0.13.0 A1）：默认分支，点击分支列表可切换。
     * 驱动「浏览文件」与「下载 ZIP」的 ref。
     */
    private val _selectedRef = MutableStateFlow("")
    val selectedRef: StateFlow<String> = _selectedRef.asStateFlow()

    /** 详情页 CI 检查概览（v0.13.0 A2）：null=加载中/无数据。 */
    private val _checkOverview = MutableStateFlow<CheckOverview?>(null)
    val checkOverview: StateFlow<CheckOverview?> = _checkOverview.asStateFlow()

    /** 详情页 README 状态（v0.6.0 M6）。 */
    private val _readme = MutableStateFlow<ReadmeUiState>(ReadmeUiState.Idle)
    val readme: StateFlow<ReadmeUiState> = _readme.asStateFlow()

    /** 详情页星标趋势（v0.7.0 M10）：null=加载中/失败，空列表=无历史。 */
    private val _starHistory = MutableStateFlow<StarHistory?>(null)
    val starHistory: StateFlow<StarHistory?> = _starHistory.asStateFlow()

    /** Issue / PR 状态（v0.7.0 M11）。 */
    private val _issues = MutableStateFlow<List<IssueItem>>(emptyList())
    val issues: StateFlow<List<IssueItem>> = _issues.asStateFlow()

    /** Issue 列表是否被分页截断（T1b）：为真时界面必须提示"还有更多未加载"，不能假装看全了。 */
    private val _issuesTruncated = MutableStateFlow(false)
    val issuesTruncated: StateFlow<Boolean> = _issuesTruncated.asStateFlow()

    private val _issueDetail = MutableStateFlow<IssueDetail?>(null)
    val issueDetail: StateFlow<IssueDetail?> = _issueDetail.asStateFlow()

    /** 当前展开的 PR 变更文件（v0.20.0 M19）；非 PR 或未加载时为空。 */
    private val _pullFiles = MutableStateFlow<List<PullFile>>(emptyList())
    val pullFiles: StateFlow<List<PullFile>> = _pullFiles.asStateFlow()

    /** diff 拉取失败（正文仍可用，故与 issueDetail 分开表达）。 */
    private val _pullFilesError = MutableStateFlow(false)
    val pullFilesError: StateFlow<Boolean> = _pullFilesError.asStateFlow()

    /** 语言构成（v0.16.0 P2-b）：按字节占比降序。 */
    private val _languages = MutableStateFlow<List<LanguageShare>>(emptyList())
    val languages: StateFlow<List<LanguageShare>> = _languages.asStateFlow()

    /** 贡献者（v0.16.0 P2-c）：只读列表。 */
    private val _contributors = MutableStateFlow<List<Contributor>>(emptyList())
    val contributors: StateFlow<List<Contributor>> = _contributors.asStateFlow()

    /** 仓库标签（v0.17.0 P3-a）：只读列表。 */
    private val _labels = MutableStateFlow<List<RepoLabel>>(emptyList())
    val labels: StateFlow<List<RepoLabel>> = _labels.asStateFlow()

    /** 里程碑（v0.17.0 P3-b）：只读列表。 */
    private val _milestones = MutableStateFlow<List<Milestone>>(emptyList())
    val milestones: StateFlow<List<Milestone>> = _milestones.asStateFlow()

    /** Fork 列表（v0.17.0 P3-c）：只读列表。 */
    private val _forks = MutableStateFlow<List<ForkItem>>(emptyList())
    val forks: StateFlow<List<ForkItem>> = _forks.asStateFlow()

    /** Fork 预览是否被分页截断：为真时界面要说明"只显示了前几个"。 */
    private val _forksTruncated = MutableStateFlow(false)
    val forksTruncated: StateFlow<Boolean> = _forksTruncated.asStateFlow()

    init {
        refresh()
    }

    fun onTypeSelected(type: RepoType) {
        _uiState.value = _uiState.value.copy(filter = _uiState.value.filter.copy(type = type))
        refresh()
    }

    fun onQueryChange(query: String) {
        _uiState.value = _uiState.value.copy(query = query)
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true)
            val result = refreshRepositories(_uiState.value.filter, append = false)
            _uiState.value = _uiState.value.copy(isRefreshing = false)
            handleCountResult(result)
        }
    }

    fun loadMore() {
        viewModelScope.launch {
            val nextFilter = _uiState.value.filter.nextPage()
            _uiState.value = _uiState.value.copy(isLoadingMore = true)
            val result = refreshRepositories(nextFilter, append = true)
            _uiState.value = _uiState.value.copy(isLoadingMore = false)
            when (result) {
                is NetworkResult.Success -> {
                    if (result.data > 0) {
                        _uiState.value = _uiState.value.copy(filter = nextFilter)
                    }
                }

                is NetworkResult.Failure -> _events.trySend(RepoEvent.ShowMessage(RepoMessage.Error(result.error.toRepoError())))
            }
        }
    }

    fun openDetail(owner: String, name: String) {
        viewModelScope.launch {
            when (val result = getRepository(owner, name)) {
                is NetworkResult.Success -> {
                    _detail.value = result.data
                    // 默认分支作为初始选中 ref（A1）；空分支名兜底 main。
                    _selectedRef.value = result.data.defaultBranch.ifBlank { "main" }
                    _events.trySend(RepoEvent.OpenDetail)
                    loadBranches(owner, name)
                    loadReadme(owner, name)
                    loadStarHistory(owner, name)
                    loadIssues(owner, name)
                    loadChecks(owner, name, _selectedRef.value)
                    loadLanguages(owner, name)
                    loadContributors(owner, name)
                    loadLabels(owner, name)
                    loadMilestones(owner, name)
                    loadForks(owner, name)
                }

                is NetworkResult.Failure -> _events.trySend(RepoEvent.ShowMessage(RepoMessage.Error(result.error.toRepoError())))
            }
        }
    }

    fun toggleStar(repo: Repository) {
        viewModelScope.launch {
            val next = !repo.isStarred
            when (val result = setStarred(repo.owner.login, repo.name, next)) {
                is NetworkResult.Success -> {
                    // 同步详情页状态，避免按钮文案停留在旧值。
                    if (_detail.value?.fullName == repo.fullName) {
                        _detail.value = _detail.value?.copy(isStarred = next)
                    }
                    _events.trySend(
                        RepoEvent.ShowMessage(RepoMessage.StarToggled(repo.fullName, next)),
                    )
                }

                is NetworkResult.Failure -> _events.trySend(RepoEvent.ShowMessage(RepoMessage.Error(result.error.toRepoError())))
            }
        }
    }

    /** 切换当前 ref（v0.13.0 A1）：分支名作为后续浏览文件 / 下载 ZIP / CI 的 ref。 */
    fun selectBranch(branchName: String) {
        if (branchName.isBlank() || branchName == _selectedRef.value) return
        _selectedRef.value = branchName
        val repo = _detail.value ?: return
        loadChecks(repo.owner.login, repo.name, branchName)
        _events.trySend(RepoEvent.ShowMessage(RepoMessage.BranchSwitched(branchName)))
    }

    /**
     * 拉取 README（v0.6.0 M6）：失败静默显示占位文案，不打扰详情主流程。
     */
    private fun loadReadme(owner: String, name: String) {
        viewModelScope.launch {
            _readme.value = ReadmeUiState.Loading
            _readme.value =
                when (val result = getReadme(owner, name)) {
                    is NetworkResult.Success ->
                        result.data?.let(ReadmeUiState::Loaded) ?: ReadmeUiState.NotAvailable

                    is NetworkResult.Failure -> ReadmeUiState.NotAvailable
                }
        }
    }

    /** 当前详情仓库坐标，供 Issue 详情按需加载。 */
    private var currentOwner: String = ""
    private var currentRepo: String = ""

    /** 拉取 Issue / PR 列表（v0.7.0 M11），失败静默以空列表降级。 */
    private fun loadIssues(
        owner: String,
        name: String,
    ) {
        currentOwner = owner
        currentRepo = name
        viewModelScope.launch {
            _issueDetail.value = null
            when (val result = listIssues(owner, name)) {
                is NetworkResult.Success -> {
                    _issues.value = result.data.items
                    // 截断标记必须跟着数据一起落地：列表非空但被截断时，界面不能假装"这就是全部"。
                    _issuesTruncated.value = result.data.truncated
                }

                is NetworkResult.Failure -> {
                    _issues.value = emptyList()
                    _issuesTruncated.value = false
                }
            }
        }
    }

    /** 展开某条 Issue / PR 的详情与评论时间线。 */
    fun openIssue(number: Int) {
        viewModelScope.launch {
            // 切到另一条时先清空 diff，避免上一条 PR 的变更文件串到这一条。
            _pullFiles.value = emptyList()
            val detail =
                when (val result = getIssueDetail(currentOwner, currentRepo, number)) {
                    is NetworkResult.Success -> result.data
                    is NetworkResult.Failure -> {
                        _events.trySend(RepoEvent.ShowMessage(RepoMessage.IssueDetailFailed(result.error.toRepoError())))
                        null
                    }
                }
            _issueDetail.value = detail
            // 仅 PR 才有变更文件；对 Issue 调该端点会 404，所以必须先判类型。
            if (detail?.isPullRequest == true) loadPullFiles(number)
        }
    }

    /**
     * 加载 PR 变更文件（v0.20.0 M19 PR diff）。
     *
     * 与正文解耦：diff 拉取失败不影响正文与评论的展示，只在界面上提示"变更文件加载失败"，
     * 并把 [pullFilesError] 置位让 UI 给重试入口。
     */
    private suspend fun loadPullFiles(number: Int) {
        when (val result = listPullFiles(currentOwner, currentRepo, number)) {
            is NetworkResult.Success -> {
                _pullFiles.value = result.data
                _pullFilesError.value = false
            }
            is NetworkResult.Failure -> {
                _pullFiles.value = emptyList()
                _pullFilesError.value = true
            }
        }
    }

    /** 重试 PR 变更文件（UI 的重试按钮）。 */
    fun retryPullFiles() {
        val number = _issueDetail.value?.number ?: return
        viewModelScope.launch { loadPullFiles(number) }
    }


    /** 收起 Issue 详情。 */
    fun closeIssue() {
        _issueDetail.value = null
    }

    /** 写操作（创建 / 评论 / 关闭）成功后刷新 Issue 列表（3.1）；失败静默，不打断主流程。 */
    fun refreshIssues() {
        viewModelScope.launch {
            when (val result = listIssues(currentOwner, currentRepo)) {
                is NetworkResult.Success -> {
                    _issues.value = result.data.items
                    _issuesTruncated.value = result.data.truncated
                }

                is NetworkResult.Failure -> Unit
            }
        }
    }

    /**
     * 拉取星标趋势（v0.7.0 M10）：按周累计曲线。失败静默显示占位，不打扰详情主流程。
     */
    private fun loadStarHistory(
        owner: String,
        name: String,
    ) {
        viewModelScope.launch {
            _starHistory.value =
                when (val result = getStarHistory(owner, name)) {
                    is NetworkResult.Success -> result.data
                    is NetworkResult.Failure -> StarHistory(emptyList())
                }
        }
    }

    /** Fork 到当前用户账号（GitHub 202 异步处理，稍后在仓库列表可见）。 */
    fun fork(repo: Repository) {
        viewModelScope.launch {
            when (val result = forkRepository(repo.owner.login, repo.name)) {
                is NetworkResult.Success ->
                    _events.trySend(
                        RepoEvent.ShowMessage(RepoMessage.ForkStarted(result.data.fullName)),
                    )

                is NetworkResult.Failure ->
                    _events.trySend(RepoEvent.ShowMessage(RepoMessage.ForkFailed(result.error.toRepoError())))
            }
        }
    }

    /**
     * 快捷下载仓库 ZIP（v0.13.0 A1：当前选中分支）：
     * /archive/refs/heads/{branch}.zip 走既有下载引擎（断点续传/镜像/前台通知全部复用）。
     * archive 无官方 digest，expectedSha256 置空跳过完整性校验。
     */
    fun downloadZip(repo: Repository) {
        viewModelScope.launch {
            val branch = _selectedRef.value.ifBlank { repo.defaultBranch.ifBlank { "main" } }
            val fileName = "${repo.name}-$branch.zip"
            val request =
                DownloadRequest(
                    url = "https://github.com/${repo.owner.login}/${repo.name}/archive/refs/heads/$branch.zip",
                    fileName = fileName,
                    suggestedFileName = fileName,
                    repoOwner = repo.owner.login,
                    repoName = repo.name,
                    releaseTag = branch,
                    assetId = 0L,
                    totalBytes = -1L,
                    useMirror = true,
                )
            runCatching { enqueueDownload.enqueue(request) }
                .onSuccess { _events.trySend(RepoEvent.ShowMessage(RepoMessage.DownloadEnqueued(fileName))) }
                .onFailure { _events.trySend(RepoEvent.ShowMessage(RepoMessage.DownloadFailed(it.message))) }
        }
    }

    private suspend fun loadBranches(owner: String, name: String) {
        when (val result = listBranches(owner, name)) {
            is NetworkResult.Success -> _branches.value = result.data
            is NetworkResult.Failure -> _branches.value = emptyList()
        }
    }

    /** 拉取 CI 检查概览（v0.13.0 A2）：ref 可传分支名；失败以空概览降级。 */
    private fun loadChecks(
        owner: String,
        name: String,
        ref: String,
    ) {
        viewModelScope.launch {
            _checkOverview.value =
                when (val result = getCheckOverview(owner, name, ref)) {
                    is NetworkResult.Success -> result.data
                    is NetworkResult.Failure -> CheckOverview(sha = ref)
                }
        }
    }

    /** 语言构成（v0.16.0 P2-b）：失败以空列表降级，不打扰详情主流程。 */
    private fun loadLanguages(
        owner: String,
        name: String,
    ) {
        viewModelScope.launch {
            _languages.value =
                when (val result = getLanguages(owner, name)) {
                    is NetworkResult.Success -> result.data
                    is NetworkResult.Failure -> emptyList()
                }
        }
    }

    /** 贡献者（v0.16.0 P2-c）：失败以空列表降级。 */
    private fun loadContributors(
        owner: String,
        name: String,
    ) {
        viewModelScope.launch {
            _contributors.value =
                when (val result = listContributors(owner, name)) {
                    is NetworkResult.Success -> result.data
                    is NetworkResult.Failure -> emptyList()
                }
        }
    }

    /** 仓库标签（v0.17.0 P3-a）：失败以空列表降级。 */
    private fun loadLabels(
        owner: String,
        name: String,
    ) {
        viewModelScope.launch {
            _labels.value =
                when (val result = listLabels(owner, name)) {
                    is NetworkResult.Success -> result.data
                    is NetworkResult.Failure -> emptyList()
                }
        }
    }

    /** 里程碑（v0.17.0 P3-b）：失败以空列表降级。 */
    private fun loadMilestones(
        owner: String,
        name: String,
    ) {
        viewModelScope.launch {
            _milestones.value =
                when (val result = listMilestones(owner, name)) {
                    is NetworkResult.Success -> result.data
                    is NetworkResult.Failure -> emptyList()
                }
        }
    }

    /** Fork 列表（v0.17.0 P3-c）：失败以空列表降级，并显式清掉截断标记。 */
    private fun loadForks(
        owner: String,
        name: String,
    ) {
        viewModelScope.launch {
            when (val result = listForks(owner, name)) {
                is NetworkResult.Success -> {
                    _forks.value = result.data.items
                    _forksTruncated.value = result.data.truncated
                }

                is NetworkResult.Failure -> {
                    _forks.value = emptyList()
                    _forksTruncated.value = false
                }
            }
        }
    }

    private fun handleCountResult(result: NetworkResult<Int>) {
        if (result is NetworkResult.Failure) {
            _events.trySend(RepoEvent.ShowMessage(RepoMessage.Error(result.error.toRepoError())))
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
