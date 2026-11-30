/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.repo.domain.model.WorkflowJob
import com.gy.githubclient.feature.repo.domain.usecase.GetRunJobLogUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListRunJobsUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Actions Run 日志页 UI 状态（v0.14.0 A5）。
 *
 * 日志读取路径：先列 run 的 jobs（支持翻页），点开某个 job 再拉纯文本日志。
 * 单个 job 日志拉取失败不影响其它 job——降级为该 job 的可重试错误。
 */
data class RunLogUiState(
    val jobs: List<WorkflowJob> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val page: Int = 1,
    /** 当前展开日志的 job；null 表示没有展开。 */
    val expandedJobId: Long? = null,
    /** 展开中 job 的日志内容（已在数据层脱敏）。 */
    val logContent: String? = null,
    val isLogLoading: Boolean = false,
    /** 展开中 job 的日志拉取失败（可重试）。 */
    val logError: ActionsError? = null,
    /** jobs 列表整体加载失败。 */
    val error: ActionsError? = null,
)

/** Actions Run 日志 ViewModel（v0.14.0 A5，只读）。 */
class RunLogViewModel(
    private val listRunJobs: ListRunJobsUseCase,
    private val getJobLog: GetRunJobLogUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(RunLogUiState())
    val uiState: StateFlow<RunLogUiState> = _uiState.asStateFlow()

    private var owner = ""
    private var name = ""
    private var runId = 0L

    fun init(
        owner: String,
        name: String,
        runId: Long,
    ) {
        this.owner = owner
        this.name = name
        this.runId = runId
        _uiState.value = RunLogUiState()
        loadJobs(page = 1, append = false)
    }

    fun loadMoreJobs() {
        if (_uiState.value.isLoadingMore || !_uiState.value.hasMore) return
        loadJobs(page = _uiState.value.page + 1, append = true)
    }

    /** 展开/收起某个 job 的日志；收起不动网络，展开时按需拉取。 */
    fun toggleJobLog(jobId: Long) {
        val current = _uiState.value
        if (current.expandedJobId == jobId) {
            _uiState.value = current.copy(expandedJobId = null, logContent = null, logError = null)
            return
        }
        _uiState.value =
            current.copy(
                expandedJobId = jobId,
                logContent = null,
                logError = null,
                isLogLoading = true,
            )
        viewModelScope.launch {
            when (val result = getJobLog(owner, name, jobId)) {
                is NetworkResult.Success ->
                    _uiState.value =
                        _uiState.value.copy(
                            isLogLoading = false,
                            logContent = result.data.content,
                            logError = null,
                        )

                is NetworkResult.Failure ->
                    // 降级：单 job 失败只影响该 job 的展开区，列表保持可用。
                    _uiState.value =
                        _uiState.value.copy(
                            isLogLoading = false,
                            logError = ActionsError(cause = result.error.toRepoError()),
                        )
            }
        }
    }

    fun retryJobLog(jobId: Long) {
        _uiState.value = _uiState.value.copy(logError = null, isLogLoading = true, expandedJobId = jobId)
        viewModelScope.launch {
            when (val result = getJobLog(owner, name, jobId)) {
                is NetworkResult.Success ->
                    _uiState.value =
                        _uiState.value.copy(isLogLoading = false, logContent = result.data.content, logError = null)

                is NetworkResult.Failure ->
                    _uiState.value =
                        _uiState.value.copy(
                            isLogLoading = false,
                            logError = ActionsError(cause = result.error.toRepoError()),
                        )
            }
        }
    }

    fun dismissError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    private fun loadJobs(
        page: Int,
        append: Boolean,
    ) {
        if (owner.isBlank() || name.isBlank() || runId <= 0L) return
        viewModelScope.launch {
            _uiState.value =
                _uiState.value.copy(
                    isLoading = !append,
                    isLoadingMore = append,
                    error = null,
                )
            when (val result = listRunJobs(owner, name, runId, page, PER_PAGE)) {
                is NetworkResult.Success -> {
                    val data = result.data
                    _uiState.value =
                        _uiState.value.copy(
                            jobs = if (append) _uiState.value.jobs + data.jobs else data.jobs,
                            hasMore = data.hasMore,
                            page = page,
                            isLoading = false,
                            isLoadingMore = false,
                        )
                }

                is NetworkResult.Failure ->
                    _uiState.value =
                        _uiState.value.copy(
                            error = ActionsError(cause = result.error.toRepoError()),
                            isLoading = false,
                            isLoadingMore = false,
                        )
            }
        }
    }

    private companion object {
        const val PER_PAGE = 30
    }
}
