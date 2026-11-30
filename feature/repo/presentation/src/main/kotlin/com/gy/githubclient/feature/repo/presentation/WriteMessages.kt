/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.gy.githubclient.feature.repo.domain.model.MergeMethod
import com.gy.githubclient.feature.repo.domain.usecase.IssueWriteValidator
import com.gy.githubclient.feature.repo.domain.usecase.PullRequestMergeValidator
import com.gy.githubclient.feature.repo.domain.usecase.RepoWriteValidator
import com.gy.githubclient.feature.repo.domain.usecase.WriteError
import com.gy.githubclient.feature.repo.domain.usecase.WriteErrorKind

/** 写操作成功的语义分类（UI 据此选文案）。 */
enum class WriteSuccessKind {
    SETTINGS_SAVED,
    REPOSITORY_DELETED,
    REPOSITORY_CREATED,
    FILE_UPLOADED,
    ISSUE_CREATED,
    ISSUE_COMMENTED,
    ISSUE_CLOSED,
    ISSUE_REOPENED,
    PR_MERGED,
}

/** Issue 写操作校验失败原因 → 用户可读文案。 */
@Composable
fun IssueWriteValidator.InvalidReason.asMessage(): String =
    when (this) {
        IssueWriteValidator.InvalidReason.TITLE_EMPTY -> stringResource(R.string.issue_invalid_title_empty)
        IssueWriteValidator.InvalidReason.TITLE_TOO_LONG ->
            stringResource(R.string.issue_invalid_title_too_long, IssueWriteValidator.TITLE_MAX_LENGTH)
        IssueWriteValidator.InvalidReason.COMMENT_EMPTY -> stringResource(R.string.issue_invalid_comment_empty)
        IssueWriteValidator.InvalidReason.COMMENT_TOO_LONG ->
            stringResource(R.string.issue_invalid_comment_too_long, IssueWriteValidator.COMMENT_MAX_LENGTH)
    }

/** 写操作错误 → 用户可读文案。 */
@Composable
fun WriteError.asMessage(): String =
    when (kind) {
        WriteErrorKind.UNAUTHORIZED -> stringResource(R.string.write_error_unauthorized)
        WriteErrorKind.FORBIDDEN -> stringResource(R.string.write_error_forbidden)
        WriteErrorKind.NOT_FOUND -> stringResource(R.string.write_error_not_found)
        WriteErrorKind.CONFLICT -> stringResource(R.string.write_error_conflict)
        WriteErrorKind.VALIDATION -> stringResource(R.string.write_error_validation)
        WriteErrorKind.RATE_LIMITED -> stringResource(R.string.write_error_rate_limited)
        WriteErrorKind.SERVER ->
            status?.let { code -> stringResource(R.string.write_error_server, code) }
                ?: stringResource(R.string.write_error_unknown, kind.name)

        WriteErrorKind.NETWORK -> stringResource(R.string.write_error_network)
        WriteErrorKind.UNKNOWN -> stringResource(R.string.write_error_unknown, kind.name)
    }

/** 写操作错误的补充说明（如缺失的 scope、字段错误）。 */
@Composable
fun WriteError.detailOrNull(): String? = detail?.let { stringResource(R.string.write_error_detail, it) }

/** 校验失败原因 → 用户可读文案。 */
@Composable
fun RepoWriteValidator.InvalidReason.asMessage(): String =
    when (this) {
        RepoWriteValidator.InvalidReason.NAME_EMPTY -> stringResource(R.string.write_invalid_name_empty)
        RepoWriteValidator.InvalidReason.NAME_TOO_LONG -> stringResource(R.string.write_invalid_name_too_long)
        RepoWriteValidator.InvalidReason.NAME_INVALID_CHARS -> stringResource(R.string.write_invalid_name_chars)
        RepoWriteValidator.InvalidReason.DESCRIPTION_TOO_LONG ->
            stringResource(R.string.write_invalid_description_too_long)
    }

/** PR 合并校验失败原因 → 用户可读文案。 */
@Composable
fun PullRequestMergeValidator.InvalidReason.asMessage(): String =
    when (this) {
        PullRequestMergeValidator.InvalidReason.OWNER_EMPTY,
        PullRequestMergeValidator.InvalidReason.NAME_EMPTY,
        ->
            stringResource(R.string.pr_merge_invalid_target)

        PullRequestMergeValidator.InvalidReason.NUMBER_INVALID -> stringResource(R.string.pr_merge_invalid_number)
    }

/**
 * PR 合并失败 → **可行动**的语义错误文案（3.2）。
 *
 * 在通用 [asMessage] 之上细化合并特有的失败态：
 *  - HTTP 405（不可合并 / 方式不被允许）→ 提示先解决冲突或换合并方式；
 *  - HTTP 409（head 分支漂移）→ 提示刷新 PR 后重试；
 *  - 403（权限不足）→ 提示需要写入权限。
 * 其余分类退回通用文案。
 */
@Composable
fun WriteError.asMergeMessage(): String =
    when {
        kind == WriteErrorKind.UNKNOWN && status == 405 -> stringResource(R.string.pr_merge_error_not_mergeable)
        kind == WriteErrorKind.CONFLICT -> stringResource(R.string.pr_merge_error_branch_changed)
        kind == WriteErrorKind.FORBIDDEN -> stringResource(R.string.pr_merge_error_forbidden)
        else -> asMessage()
    }

/** 合并方式 → 显示用标签。 */
@Composable
fun MergeMethod.asLabel(): String =
    when (this) {
        MergeMethod.MERGE -> stringResource(R.string.pr_merge_method_merge)
        MergeMethod.SQUASH -> stringResource(R.string.pr_merge_method_squash)
        MergeMethod.REBASE -> stringResource(R.string.pr_merge_method_rebase)
    }
