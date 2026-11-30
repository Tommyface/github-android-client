/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.feature.repo.domain.model.CheckConclusion
import com.gy.githubclient.feature.repo.domain.model.RunStatus

/**
 * 仓库域错误分类（**语义化**，不含文案；参考 StarredViewModel 模式）。
 *
 * ViewModel 只说"发生了什么"，界面层负责怎么说——
 * 这样 ViewModel 里不会留下中文字面量（M0-18），也能按语言本地化。
 */
enum class RepoErrorKind {
    UNAUTHORIZED,
    RATE_LIMITED,
    NOT_FOUND,
    NETWORK,
    HTTP,
    UNKNOWN,
}

/** 需要展示给用户的错误（语义化）。 */
data class RepoError(
    val kind: RepoErrorKind,
    val code: Int? = null,
    val detail: String? = null,
)

/** [ApiError] → 语义化错误。 */
fun ApiError.toRepoError(): RepoError =
    when (this) {
        ApiError.Unauthorized -> RepoError(RepoErrorKind.UNAUTHORIZED)
        is ApiError.RateLimited -> RepoError(RepoErrorKind.RATE_LIMITED)
        ApiError.NotFound -> RepoError(RepoErrorKind.NOT_FOUND)
        is ApiError.Network -> RepoError(RepoErrorKind.NETWORK, detail = cause)
        is ApiError.Http -> RepoError(RepoErrorKind.HTTP, code = code)
        is ApiError.Unknown -> RepoError(RepoErrorKind.UNKNOWN, detail = message)
    }

/** Actions 页只有一种失败环节：加载 run 列表失败。 */
data class ActionsError(
    val cause: RepoError,
)

/** 提交页失败环节。 */
enum class CommitFailure {
    LOAD_HISTORY,
    LOAD_DETAIL,
}

/** 提交页错误（语义化）。 */
data class CommitError(
    val what: CommitFailure,
    val cause: RepoError,
)

/** 文件浏览器失败环节。 */
enum class FileBrowserFailure {
    LOAD_TREE,
    LOAD_DIRECTORY,
    READ_FILE,
    LOAD_HISTORY,
}

/** 文件浏览器错误（语义化）。 */
data class FileBrowserError(
    val what: FileBrowserFailure,
    val cause: RepoError,
)

/**
 * 仓库页一次性消息（**语义化**，不含文案）。
 *
 * 文案属于界面层：ViewModel 只说"发生了什么"，界面负责怎么说。
 */
sealed interface RepoMessage {
    /** Star 状态切换成功。 */
    data class StarToggled(
        val fullName: String,
        val starred: Boolean,
    ) : RepoMessage

    /** 已切换当前分支。 */
    data class BranchSwitched(
        val branchName: String,
    ) : RepoMessage

    /** Issue 详情加载失败。 */
    data class IssueDetailFailed(
        val cause: RepoError,
    ) : RepoMessage

    /** 已发起 Fork。 */
    data class ForkStarted(
        val fullName: String,
    ) : RepoMessage

    /** Fork 失败。 */
    data class ForkFailed(
        val cause: RepoError,
    ) : RepoMessage

    /** 已加入下载队列。 */
    data class DownloadEnqueued(
        val fileName: String,
    ) : RepoMessage

    /** 下载失败。 */
    data class DownloadFailed(
        val detail: String?,
    ) : RepoMessage

    /** 请求失败。 */
    data class Error(
        val cause: RepoError,
    ) : RepoMessage
}

/** [RepoError] → 文案（界面层负责"怎么说"）。 */
@Composable
fun RepoError.asText(): String =
    when (kind) {
        RepoErrorKind.UNAUTHORIZED -> stringResource(R.string.repo_error_unauthorized)
        RepoErrorKind.RATE_LIMITED -> stringResource(R.string.repo_error_rate_limited)
        RepoErrorKind.NOT_FOUND -> stringResource(R.string.repo_error_not_found)
        RepoErrorKind.NETWORK -> stringResource(R.string.repo_error_network, detail.orEmpty())
        RepoErrorKind.HTTP -> stringResource(R.string.repo_error_http, code ?: 0)
        RepoErrorKind.UNKNOWN -> stringResource(R.string.repo_error_unknown, detail.orEmpty())
    }

/** run 状态 → 文案资源（界面层在组合期用 stringResource 解析）。 */
@androidx.annotation.StringRes
fun runStatusLabelRes(status: RunStatus): Int =
    when (status) {
        RunStatus.COMPLETED -> R.string.actions_run_status_completed
        RunStatus.IN_PROGRESS -> R.string.actions_run_status_in_progress
        RunStatus.QUEUED -> R.string.actions_run_status_queued
        RunStatus.UNKNOWN -> R.string.actions_run_status_unknown
    }

/** CI 检查结论 → 文案资源。 */
@androidx.annotation.StringRes
fun checkConclusionLabelRes(conclusion: CheckConclusion): Int =
    when (conclusion) {
        CheckConclusion.SUCCESS -> R.string.repo_detail_check_success
        CheckConclusion.FAILURE -> R.string.repo_detail_check_failure
        CheckConclusion.NEUTRAL -> R.string.repo_detail_check_neutral
        CheckConclusion.PENDING -> R.string.repo_detail_check_pending
        CheckConclusion.UNKNOWN -> R.string.repo_detail_check_unknown
    }
