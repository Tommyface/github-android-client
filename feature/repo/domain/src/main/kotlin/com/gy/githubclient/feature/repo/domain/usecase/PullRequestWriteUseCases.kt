/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.domain.usecase

import com.gy.githubclient.core.mutation.MutationError
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.repo.domain.model.MergeMethod
import com.gy.githubclient.feature.repo.domain.model.MergePullRequestResult
import com.gy.githubclient.feature.repo.domain.repository.RepoRepository

/*
 * 合并 PR 的用例集（3.2）。
 *
 * 合并属于**危险操作**：调用方（UI）必须先经
 * [com.gy.githubclient.core.presentation.components.DangerConfirmSheet] 二次确认；
 * 数据层已把 `MutationSpec.dangerous` 标为 true。合并本身幂等（重复合并不产生副作用），
 * 网络抖动可安全自动重试。
 */

/** 合并 PR（可传 merge_method 选择 merge / squash / rebase）。 */
class MergePullRequestUseCase(
    private val repository: RepoRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        number: Int,
        mergeMethod: MergeMethod,
    ): MutationResult<MergePullRequestResult> {
        when (val result = PullRequestMergeValidator.validate(owner, name, number)) {
            is PullRequestMergeValidator.Result.Valid -> Unit

            is PullRequestMergeValidator.Result.Invalid ->
                return MutationResult.Failure(MutationError.Validation(message = result.reason.name))
        }
        return repository.mergePullRequest(owner, name, number, mergeMethod)
    }
}

/**
 * PR 合并参数的**纯逻辑校验**（可单测）。
 *
 * 规则：owner / name 非空、PR 编号必须为正整数、合并方式必须是受支持的三种之一。
 * 校验结果只给原因码，文案由界面层映射（保持 domain 无文案）。
 */
object PullRequestMergeValidator {
    /** 支持的合并方式（与 GitHub merge_method 取值一致）。 */
    val SUPPORTED_METHODS: List<MergeMethod> = MergeMethod.entries.toList()

    /** 校验失败的原因码。 */
    enum class InvalidReason {
        OWNER_EMPTY,
        NAME_EMPTY,
        NUMBER_INVALID,
    }

    /** 校验结果。 */
    sealed interface Result {
        data object Valid : Result

        data class Invalid(
            val reason: InvalidReason,
        ) : Result
    }

    fun validate(
        owner: String,
        name: String,
        number: Int,
    ): Result =
        when {
            owner.isBlank() -> Result.Invalid(InvalidReason.OWNER_EMPTY)
            name.isBlank() -> Result.Invalid(InvalidReason.NAME_EMPTY)
            number <= 0 -> Result.Invalid(InvalidReason.NUMBER_INVALID)
            else -> Result.Valid
        }
}
