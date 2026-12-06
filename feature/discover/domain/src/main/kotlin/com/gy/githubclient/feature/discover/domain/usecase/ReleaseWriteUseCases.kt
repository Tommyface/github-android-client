/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.domain.usecase

import com.gy.githubclient.core.mutation.MutationError
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.discover.domain.model.AttachmentFailure
import com.gy.githubclient.feature.discover.domain.model.CreateReleaseOutcome
import com.gy.githubclient.feature.discover.domain.model.CreateReleaseParams
import com.gy.githubclient.feature.discover.domain.model.CreatedRelease
import com.gy.githubclient.feature.discover.domain.model.UploadedAsset
import com.gy.githubclient.feature.discover.domain.repository.DiscoverRepository

/*
 * 创建 Release 的用例集（3.3 / B4）。
 *
 * 创建 Release 属于**不可幂等**写操作（同一 tag 重复创建会被 422 拒绝，但失败不自动重试，
 * 避免网络抖动时打出重复发布）；非危险操作（随时可删可改），无需二次确认。
 *
 * 附件上传是两段式：GitHub 不支持在创建请求里直接带文件，
 * 必须先建 Release 拿到 id，再逐个 POST /releases/{id}/assets。
 */

/**
 * 创建 Release（tag 必填；标题 / 说明 / 预发布可选；B4 支持随后上传附件）。
 *
 * 返回 [CreateReleaseOutcome] 而不是 [CreatedRelease]：Release 创建成功、附件部分失败
 * 是真实存在的结果，必须让界面区分"整体失败"和"建好了但某个文件没传上去"。
 */
class CreateReleaseUseCase(
    private val repository: DiscoverRepository,
) {
    suspend operator fun invoke(
        owner: String,
        name: String,
        params: CreateReleaseParams,
    ): MutationResult<CreateReleaseOutcome> {
        when (val result = ReleaseWriteValidator.validateTag(params.tag)) {
            is ReleaseWriteValidator.Result.Valid -> Unit

            is ReleaseWriteValidator.Result.Invalid ->
                return MutationResult.Failure(MutationError.Validation(message = result.reason.name))
        }
        val created =
            repository.createRelease(
                owner = owner,
                name = name,
                params =
                    params.copy(
                        tag = params.tag.trim(),
                        title = params.title?.trim()?.ifBlank { null },
                        body = params.body?.trim()?.ifBlank { null },
                    ),
            )
        return when (created) {
            is MutationResult.Failure -> created
            is MutationResult.Success -> MutationResult.Success(uploadAttachments(owner, name, created.value, params))
        }
    }

    /**
     * 逐个上传附件；单个失败不中断其余（用同一个 token、同一个 Release，
     * 一个文件类型不被接受不应该把后面已经选好的文件一起废掉）。
     */
    private suspend fun uploadAttachments(
        owner: String,
        name: String,
        release: CreatedRelease,
        params: CreateReleaseParams,
    ): CreateReleaseOutcome {
        val uploaded = mutableListOf<UploadedAsset>()
        val failed = mutableListOf<AttachmentFailure>()
        params.attachments.forEach { attachment ->
            val result =
                repository.uploadReleaseAsset(
                    owner = owner,
                    name = name,
                    releaseId = release.id,
                    attachment = attachment,
                )
            when (result) {
                is MutationResult.Success -> uploaded += result.value
                is MutationResult.Failure -> failed += AttachmentFailure(attachment.fileName, result.error)
            }
        }
        return CreateReleaseOutcome(release = release, uploaded = uploaded, failed = failed)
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
