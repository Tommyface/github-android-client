/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.download.ArtifactInstallResult
import com.gy.githubclient.core.domain.download.RunArtifactInstaller
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.repo.domain.model.RunArtifact
import com.gy.githubclient.feature.repo.domain.model.WorkflowRun
import com.gy.githubclient.feature.repo.domain.usecase.ListRunArtifactsUseCase
import com.gy.githubclient.feature.repo.domain.usecase.ListWorkflowRunsUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Actions Run 列表 UI 状态（v0.14.0 A3）。 */
data class ActionsUiState(
    val runs: List<WorkflowRun> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val page: Int = 1,
    val error: ActionsError? = null,
    /** 产物面板：null 表示关闭；非空时为该 run 的序号（标题用）。 */
    val artifactsRunNumber: Int? = null,
    val artifacts: List<RunArtifact> = emptyList(),
    val artifactsLoading: Boolean = false,
    /** 正在下载安装的产物 id；同一时刻只允许一个，避免并发解压覆盖同名文件。 */
    val installingArtifactId: Long? = null,
    /** 产物链路的提示（失败 / 过期 / 已拉起安装器）；文案由 UI 层用 stringResource 渲染。 */
    val artifactNotice: ArtifactNotice? = null,
)

/**
 * 产物链路的提示类型（M20）。
 *
 * 这里只表达「发生了什么」，不持有可读文案——文案集中在 strings.xml，
 * ViewModel 里出现中文字面量会让 UI 债务棘轮（tools/ui_audit.py）超标。
 */
sealed interface ArtifactNotice {
    /** 产物列表拉取失败（可重试）。 */
    data object LoadFailed : ArtifactNotice

    /** 该产物已过期，GitHub 侧已清理。 */
    data object Expired : ArtifactNotice

    /** 已成功拉起系统安装器。 */
    data object Launched : ArtifactNotice

    /** 安装链路自身给出的可读失败文案（来自 core:domain 的 ArtifactInstallResult.Failed）。 */
    data class Failed(
        val message: String,
    ) : ArtifactNotice
}

/** Actions workflow run 只读 ViewModel（v0.14.0 A3）。 */
class ActionsViewModel(
    private val listWorkflowRuns: ListWorkflowRunsUseCase,
    private val listRunArtifacts: ListRunArtifactsUseCase,
    private val runArtifactInstaller: RunArtifactInstaller,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ActionsUiState())
    val uiState: StateFlow<ActionsUiState> = _uiState.asStateFlow()

    private var owner = ""
    private var name = ""

    fun init(
        owner: String,
        name: String,
    ) {
        this.owner = owner
        this.name = name
        _uiState.value = ActionsUiState()
        load(page = 1, append = false)
    }

    fun loadMore() {
        if (_uiState.value.isLoadingMore || !_uiState.value.hasMore) return
        load(page = _uiState.value.page + 1, append = true)
    }

    private fun load(
        page: Int,
        append: Boolean,
    ) {
        if (owner.isBlank() || name.isBlank()) return
        viewModelScope.launch {
            _uiState.value =
                _uiState.value.copy(
                    isLoading = !append,
                    isLoadingMore = append,
                    error = null,
                )
            when (val result = listWorkflowRuns(owner, name, page, PER_PAGE)) {
                is NetworkResult.Success -> {
                    val data = result.data
                    _uiState.value =
                        _uiState.value.copy(
                            runs = if (append) _uiState.value.runs + data.runs else data.runs,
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

    fun dismissError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    /** 打开某个 run 的产物面板并加载产物列表。 */
    fun showArtifacts(run: WorkflowRun) {
        _uiState.value =
            _uiState.value.copy(
                artifactsRunNumber = run.runNumber,
                artifacts = emptyList(),
                artifactsLoading = true,
                artifactNotice = null,
            )
        viewModelScope.launch {
            when (val result = listRunArtifacts(owner, name, run.id)) {
                is NetworkResult.Success ->
                    _uiState.value =
                        _uiState.value.copy(
                            artifacts = result.data,
                            artifactsLoading = false,
                        )

                is NetworkResult.Failure ->
                    _uiState.value =
                        _uiState.value.copy(
                            artifactsLoading = false,
                            artifactNotice = ArtifactNotice.LoadFailed,
                        )
            }
        }
    }

    /** 关闭产物面板并清掉瞬时提示。 */
    fun dismissArtifacts() {
        _uiState.value =
            _uiState.value.copy(
                artifactsRunNumber = null,
                artifacts = emptyList(),
                artifactsLoading = false,
                installingArtifactId = null,
                artifactNotice = null,
            )
    }

    /** 下载并安装某个产物；过期条目直接拒绝，不发请求。 */
    fun installArtifact(artifact: RunArtifact) {
        if (artifact.expired) {
            _uiState.value = _uiState.value.copy(artifactNotice = ArtifactNotice.Expired)
            return
        }
        if (_uiState.value.installingArtifactId != null) return
        _uiState.value = _uiState.value.copy(installingArtifactId = artifact.id, artifactNotice = null)
        viewModelScope.launch {
            val result = runArtifactInstaller.install(artifact.archiveDownloadUrl)
            _uiState.value =
                _uiState.value.copy(
                    installingArtifactId = null,
                    artifactNotice =
                        when (result) {
                            is ArtifactInstallResult.Launched -> ArtifactNotice.Launched
                            is ArtifactInstallResult.Failed -> ArtifactNotice.Failed(result.message)
                        },
                )
        }
    }

    /** 清掉提示条（点掉 / 消费后调用）。 */
    fun consumeArtifactNotice() {
        _uiState.value = _uiState.value.copy(artifactNotice = null)
    }

    private companion object {
        const val PER_PAGE = 30
    }
}
