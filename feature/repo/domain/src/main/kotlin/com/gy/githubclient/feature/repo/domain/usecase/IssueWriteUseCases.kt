/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.domain.usecase

import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.repo.domain.model.CreatedIssue
import com.gy.githubclient.feature.repo.domain.repository.RepoRepository

/*
 * 创建 Issue / PR 评论 / 关闭（或重开）Issue 的用例集（3.1）。
 *
 * 全部走 mutation 统一信封（错误分类、重试、审计留痕由数据层完成）。
 * 关闭属于**可逆但敏感**操作：UI 必须先经 [com.gy.githubclient.core.presentation.components.DangerConfirmSheet]
 * 二次确认；重开无此要求。
 */

/** 创建 Issue（不可幂等：失败不自动重试，避免重复建单）。 */
class CreateIssueUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        title: String,
        body: String?,
    ): MutationResult<CreatedIssue> = repository.createIssue(owner, name, title, body)
}

/** 发表 Issue / PR 评论（不可幂等：失败不自动重试，避免重复发布）。 */
class AddIssueCommentUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        number: Int,
        body: String,
    ): MutationResult<Unit> = repository.addIssueComment(owner, name, number, body)
}

/**
 * 关闭 / 重开 Issue / PR（REST issues 端点同时覆盖两者）。
 *
 * `close = true` 标记为关闭，UI 需二次确认（可逆但影响协作者视图）。
 */
class SetIssueStateUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        number: Int,
        close: Boolean,
    ): MutationResult<Unit> = repository.setIssueState(owner, name, number, close)
}

/**
 * Issue 写操作的**纯逻辑校验**（可单测）。
 *
 * 规则：标题不得为空且不超过 [TITLE_MAX_LENGTH]；评论不得为空且不超过 [COMMENT_MAX_LENGTH]。
 * 校验结果只给原因码，文案由界面层映射（保持 domain 无文案）。
 */
object IssueWriteValidator {
    const val TITLE_MAX_LENGTH = 256
    const val COMMENT_MAX_LENGTH = 65536

    /** 校验失败的原因码。 */
    enum class InvalidReason {
        TITLE_EMPTY,
        TITLE_TOO_LONG,
        COMMENT_EMPTY,
        COMMENT_TOO_LONG,
    }

    /** 校验结果。 */
    sealed interface Result {
        data object Valid : Result

        data class Invalid(
            val reason: InvalidReason,
        ) : Result
    }

    fun validateTitle(rawTitle: String): Result {
        val title = rawTitle.trim()
        if (title.isEmpty()) return Result.Invalid(InvalidReason.TITLE_EMPTY)
        if (title.length > TITLE_MAX_LENGTH) return Result.Invalid(InvalidReason.TITLE_TOO_LONG)
        return Result.Valid
    }

    fun validateComment(rawComment: String): Result {
        val comment = rawComment.trim()
        if (comment.isEmpty()) return Result.Invalid(InvalidReason.COMMENT_EMPTY)
        if (comment.length > COMMENT_MAX_LENGTH) return Result.Invalid(InvalidReason.COMMENT_TOO_LONG)
        return Result.Valid
    }
}
