/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.repo.domain.model.MergeMethod
import com.gy.githubclient.feature.repo.domain.usecase.AddIssueCommentUseCase
import com.gy.githubclient.feature.repo.domain.usecase.CreateIssueUseCase
import com.gy.githubclient.feature.repo.domain.usecase.IssueWriteValidator
import com.gy.githubclient.feature.repo.domain.usecase.MergePullRequestUseCase
import com.gy.githubclient.feature.repo.domain.usecase.PullRequestMergeValidator
import com.gy.githubclient.feature.repo.domain.usecase.SetIssueStateUseCase
import com.gy.githubclient.feature.repo.domain.usecase.WriteError
import com.gy.githubclient.feature.repo.domain.usecase.WriteErrorKind
import com.gy.githubclient.feature.repo.domain.usecase.toWriteError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Issue / PR 写操作界面状态（3.1）。 */
data class IssueWriteUiState(
    val title: String = "",
    val body: String = "",
    val comment: String = "",
    val submitting: Boolean = false,
    val titleError: IssueWriteValidator.InvalidReason? = null,
    val commentError: IssueWriteValidator.InvalidReason? = null,
    val error: WriteError? = null,
    val success: WriteSuccessKind? = null,
    /** 已创建 / 已评论后是否收起表单。 */
    val showCreateForm: Boolean = false,
    val showCommentForm: Boolean = false,
    /** 待二次确认关闭的 Issue 编号（挂 DangerConfirmSheet）。 */
    val pendingCloseNumber: Int? = null,
    /** 最近一次关闭 / 重开的编号（成功文案需要）。 */
    val lastChangedNumber: Int = 0,
    /** 待二次确认合并的 PR 编号（挂 DangerConfirmSheet）。 */
    val pendingMergeNumber: Int? = null,
    /** 合并方式选择（默认 merge）。 */
    val mergeMethod: MergeMethod = MergeMethod.MERGE,
    /** 合并失败的可行动语义错误（独立于通用 error，映射专属文案）。 */
    val mergeError: WriteError? = null,
)

/**
 * Issue / PR 写操作（创建、评论、关闭/重开；3.1）。
 *
 * 关闭操作先经 [requestClose] 记录待确认编号，由 UI 挂
 * [com.gy.githubclient.core.presentation.components.DangerConfirmSheet] 后调 [confirmCloseIssue]。
 * 文案全部由界面层按资源映射，本类不产出任何界面文字。
 */
class IssueWriteViewModel(
    private val createIssue: CreateIssueUseCase,
    private val addIssueComment: AddIssueCommentUseCase,
    private val setIssueState: SetIssueStateUseCase,
    private val mergePullRequest: MergePullRequestUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(IssueWriteUiState())
    val uiState: StateFlow<IssueWriteUiState> = _uiState.asStateFlow()

    fun onTitleChange(value: String) {
        _uiState.value = _uiState.value.copy(title = value, titleError = null)
    }

    fun onBodyChange(value: String) {
        _uiState.value = _uiState.value.copy(body = value)
    }

    fun onCommentChange(value: String) {
        _uiState.value = _uiState.value.copy(comment = value, commentError = null)
    }

    fun showCreateForm() {
        _uiState.value = _uiState.value.copy(showCreateForm = true, showCommentForm = false, success = null, error = null)
    }

    fun dismissCreateForm() {
        _uiState.value =
            _uiState.value.copy(
                showCreateForm = false,
                title = "",
                body = "",
                titleError = null,
                error = null,
            )
    }

    fun showCommentForm() {
        _uiState.value = _uiState.value.copy(showCommentForm = true, showCreateForm = false, success = null, error = null)
    }

    fun dismissCommentForm() {
        _uiState.value = _uiState.value.copy(showCommentForm = false, comment = "", commentError = null, error = null)
    }

    fun consumeError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    fun consumeSuccess() {
        _uiState.value = _uiState.value.copy(success = null)
    }

    /** 创建 Issue：标题必填（先过领域层纯逻辑校验）。 */
    fun submitCreateIssue(
        owner: String,
        name: String,
    ) {
        val current = _uiState.value
        if (current.submitting) return
        when (val result = IssueWriteValidator.validateTitle(current.title)) {
            is IssueWriteValidator.Result.Valid -> Unit

            is IssueWriteValidator.Result.Invalid -> {
                _uiState.value = current.copy(titleError = result.reason)
                return
            }
        }
        viewModelScope.launch {
            _uiState.value = current.copy(submitting = true, error = null)
            val result = createIssue(owner, name, current.title.trim(), current.body.trim().ifBlank { null })
            _uiState.value =
                when (result) {
                    is MutationResult.Success ->
                        _uiState.value.copy(
                            submitting = false,
                            success = WriteSuccessKind.ISSUE_CREATED,
                            showCreateForm = false,
                            title = "",
                            body = "",
                        )

                    is MutationResult.Failure ->
                        _uiState.value.copy(submitting = false, error = result.error.toWriteError())
                }
        }
    }

    /** 发表评论（内容必填，先过领域层校验）。 */
    fun submitComment(
        owner: String,
        name: String,
        number: Int,
    ) {
        val current = _uiState.value
        if (current.submitting) return
        when (val result = IssueWriteValidator.validateComment(current.comment)) {
            is IssueWriteValidator.Result.Valid -> Unit

            is IssueWriteValidator.Result.Invalid -> {
                _uiState.value = current.copy(commentError = result.reason)
                return
            }
        }
        viewModelScope.launch {
            _uiState.value = current.copy(submitting = true, error = null)
            val result = addIssueComment(owner, name, number, current.comment.trim())
            _uiState.value =
                when (result) {
                    is MutationResult.Success ->
                        _uiState.value.copy(
                            submitting = false,
                            success = WriteSuccessKind.ISSUE_COMMENTED,
                            showCommentForm = false,
                            comment = "",
                        )

                    is MutationResult.Failure ->
                        _uiState.value.copy(submitting = false, error = result.error.toWriteError())
                }
        }
    }

    /** 请求关闭：仅记录待确认编号，等 UI 的二次确认回调。 */
    fun requestClose(number: Int) {
        _uiState.value = _uiState.value.copy(pendingCloseNumber = number)
    }

    /** 取消关闭确认。 */
    fun dismissClose() {
        _uiState.value = _uiState.value.copy(pendingCloseNumber = null)
    }

    /** 二次确认后真正执行关闭。 */
    fun confirmCloseIssue(
        owner: String,
        name: String,
    ) {
        val number = _uiState.value.pendingCloseNumber ?: return
        submitStateChange(owner, name, number, close = true)
    }

    /** 重开 Issue / PR（可逆操作，无需二次确认）。 */
    fun reopenIssue(
        owner: String,
        name: String,
        number: Int,
    ) {
        submitStateChange(owner, name, number, close = false)
    }

    private fun submitStateChange(
        owner: String,
        name: String,
        number: Int,
        close: Boolean,
    ) {
        val current = _uiState.value
        if (current.submitting) return
        viewModelScope.launch {
            _uiState.value = current.copy(submitting = true, error = null, pendingCloseNumber = null)
            val result = setIssueState(owner, name, number, close)
            _uiState.value =
                when (result) {
                    is MutationResult.Success ->
                        _uiState.value.copy(
                            submitting = false,
                            success = if (close) WriteSuccessKind.ISSUE_CLOSED else WriteSuccessKind.ISSUE_REOPENED,
                            lastChangedNumber = number,
                        )

                    is MutationResult.Failure ->
                        _uiState.value.copy(submitting = false, error = result.error.toWriteError())
                }
        }
    }

    /** 请求合并 PR：仅记录待确认编号，等 UI 的二次确认回调（合并是危险操作，3.2）。 */
    fun requestMerge(number: Int) {
        _uiState.value = _uiState.value.copy(pendingMergeNumber = number)
    }

    /** 取消合并确认。 */
    fun dismissMerge() {
        _uiState.value = _uiState.value.copy(pendingMergeNumber = null)
    }

    /** 切换合并方式（merge / squash / rebase）。 */
    fun onMergeMethodChange(method: MergeMethod) {
        _uiState.value = _uiState.value.copy(mergeMethod = method)
    }

    /** 二次确认后真正执行合并。 */
    fun confirmMergePullRequest(
        owner: String,
        name: String,
    ) {
        val number = _uiState.value.pendingMergeNumber ?: return
        val current = _uiState.value
        if (current.submitting) return
        when (val result = PullRequestMergeValidator.validate(owner, name, number)) {
            is PullRequestMergeValidator.Result.Valid -> Unit

            is PullRequestMergeValidator.Result.Invalid -> {
                _uiState.value =
                    current.copy(
                        submitting = false,
                        pendingMergeNumber = null,
                        mergeError = WriteError(WriteErrorKind.VALIDATION),
                    )
                return
            }
        }
        viewModelScope.launch {
            _uiState.value =
                current.copy(submitting = true, error = null, mergeError = null, pendingMergeNumber = null)
            val result = mergePullRequest(owner, name, number, current.mergeMethod)
            _uiState.value =
                when (result) {
                    is MutationResult.Success ->
                        _uiState.value.copy(
                            submitting = false,
                            success = WriteSuccessKind.PR_MERGED,
                            lastChangedNumber = number,
                        )

                    is MutationResult.Failure ->
                        _uiState.value.copy(submitting = false, mergeError = result.error.toWriteError())
                }
        }
    }

    /** 清除合并错误提示。 */
    fun consumeMergeError() {
        _uiState.value = _uiState.value.copy(mergeError = null)
    }
}
