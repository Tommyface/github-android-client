/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.domain.usecase

import com.gy.githubclient.core.mutation.MutationError
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.discover.domain.model.CreateReleaseParams
import com.gy.githubclient.feature.discover.domain.model.CreatedRelease
import com.gy.githubclient.feature.discover.domain.repository.DiscoverRepository

/*
 * 创建 Release 的用例集（3.3）。
 *
 * 创建 Release 属于**不可幂等**写操作（同一 tag 重复创建会被 422 拒绝，但失败不自动重试，
 * 避免网络抖动时打出重复发布）；非危险操作（随时可删可改），无需二次确认。
 */

/** 创建 Release（tag 必填；标题 / 说明 / 预发布可选）。 */
class CreateReleaseUseCase(
    private val repository: DiscoverRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        params: CreateReleaseParams,
    ): MutationResult<CreatedRelease> {
        when (val result = ReleaseWriteValidator.validateTag(params.tag)) {
            is ReleaseWriteValidator.Result.Valid -> Unit

            is ReleaseWriteValidator.Result.Invalid ->
                return MutationResult.Failure(MutationError.Validation(message = result.reason.name))
        }
        return repository.createRelease(
            owner = owner,
            name = name,
            params =
                params.copy(
                    tag = params.tag.trim(),
                    title = params.title?.trim()?.ifBlank { null },
                    body = params.body?.trim()?.ifBlank { null },
                ),
        )
    }
}

/**
 * Release 写参数的**纯逻辑校验**（可单测）。
 *
 * 规则：tag 不得为空、不得包含空白字符且不超过 [TAG_MAX_LENGTH]。
 * 校验结果只给原因码，文案由界面层映射（保持 domain 无文案）。
 */
object ReleaseWriteValidator {
    const val TAG_MAX_LENGTH = 256

    /** 校验失败的原因码。 */
    enum class InvalidReason {
        TAG_EMPTY,
        TAG_HAS_WHITESPACE,
        TAG_TOO_LONG,
    }

    /** 校验结果。 */
    sealed interface Result {
        data object Valid : Result

        data class Invalid(
            val reason: InvalidReason,
        ) : Result
    }

    fun validateTag(rawTag: String): Result {
        val tag = rawTag.trim()
        if (tag.isEmpty()) return Result.Invalid(InvalidReason.TAG_EMPTY)
        if (tag.any { it.isWhitespace() }) return Result.Invalid(InvalidReason.TAG_HAS_WHITESPACE)
        if (tag.length > TAG_MAX_LENGTH) return Result.Invalid(InvalidReason.TAG_TOO_LONG)
        return Result.Valid
    }
}
