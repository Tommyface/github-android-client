/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.mutation.MutationError
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.discover.domain.model.CreateReleaseOutcome
import com.gy.githubclient.feature.discover.domain.model.CreateReleaseParams
import com.gy.githubclient.feature.discover.domain.model.ReleaseAttachment
import com.gy.githubclient.feature.discover.domain.usecase.CreateReleaseUseCase
import com.gy.githubclient.feature.discover.domain.usecase.ReleaseWriteValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 创建 Release 的校验 / 服务端失败语义（3.3），文案由界面层映射。 */
enum class ReleaseWriteError {
    TAG_EMPTY,
    TAG_HAS_WHITESPACE,
    TAG_TOO_LONG,
    UNAUTHORIZED,
    FORBIDDEN,
    CONFLICT,
    VALIDATION,
    RATE_LIMITED,
    SERVER,
    NETWORK,
    UNKNOWN,
}

/** 选择附件阶段的失败语义（B4），文案由界面层映射。 */
enum class ReleaseAttachmentError {
    /** 单个文件超过上限，已跳过。 */
    TOO_LARGE,

    /** 选中的文件数超过上限，已按顺序截断。 */
    TOO_MANY,

    /** 系统选择器返回的文件读不出来（权限被回收、文件被删等）。 */
    READ_FAILED,
}

/** 创建 Release 的 UI 状态（3.3 / B4）。 */
data class ReleaseCreateUiState(
    val showCreateForm: Boolean = false,
    val tag: String = "",
    val title: String = "",
    val body: String = "",
    val prerelease: Boolean = false,
    /** 已选待上传的附件（B4）；内容已在内存里，按顺序在创建成功后上传。 */
    val attachments: List<ReleaseAttachment> = emptyList(),
    val submitting: Boolean = false,
    /** 表单字段级校验错误（tag）。 */
    val tagError: ReleaseWriteError? = null,
    /** 服务端 / 网络失败的可行动语义错误。 */
    val createError: ReleaseWriteError? = null,
    /** 附件选择阶段的提示（超限 / 读取失败）。 */
    val attachmentError: ReleaseAttachmentError? = null,
    /** 创建成功后给刷新 / 提示用。 */
    val lastCreatedTag: String? = null,
    /** 创建成功但附件上传失败的个数（B4）：>0 时界面必须说清"已建好、附件没传全"。 */
    val lastFailedAttachmentCount: Int = 0,
)

/**
 * 创建 Release（3.3 / B4）：表单校验走领域层 [ReleaseWriteValidator]，
 * 本类只产出语义状态，不产出任何界面文字。
 */
class ReleaseCreateViewModel(
    private val createRelease: CreateReleaseUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ReleaseCreateUiState())
    val uiState: StateFlow<ReleaseCreateUiState> = _uiState.asStateFlow()

    private var owner: String = ""
    private var name: String = ""

    /** 由 Screen 的 LaunchedEffect(owner, name) 调用，绑定当前仓库。 */
    fun bind(
        owner: String,
        name: String,
    ) {
        this.owner = owner
        this.name = name
    }

    fun showCreateForm() {
        _uiState.value = _uiState.value.copy(showCreateForm = true, createError = null, tagError = null)
    }

    fun dismissCreateForm() {
        _uiState.value =
            _uiState.value.copy(
                showCreateForm = false,
                tag = "",
                title = "",
                body = "",
                prerelease = false,
                attachments = emptyList(),
                tagError = null,
                createError = null,
                attachmentError = null,
            )
    }

    fun onTagChange(value: String) {
        _uiState.value = _uiState.value.copy(tag = value, tagError = null)
    }

    fun onTitleChange(value: String) {
        _uiState.value = _uiState.value.copy(title = value)
    }

    fun onBodyChange(value: String) {
        _uiState.value = _uiState.value.copy(body = value)
    }

    fun onPrereleaseChange(value: Boolean) {
        _uiState.value = _uiState.value.copy(prerelease = value)
    }

    /**
     * 接收系统文件选择器的结果（B4）。
     *
     * @param accepted 已成功读入内存的文件
     * @param rejectedTooLarge 因超过单文件上限被跳过的个数
     * @param rejectedUnreadable 读取失败的个数
     */
    fun onAttachmentsPicked(
        accepted: List<ReleaseAttachment>,
        rejectedTooLarge: Int = 0,
        rejectedUnreadable: Int = 0,
    ) {
        val current = _uiState.value
        val merged =
            (current.attachments + accepted)
                .distinctBy { it.fileName }
                .take(MAX_ATTACHMENTS)
        val overflow = (current.attachments.size + accepted.size) > merged.size
        val error =
            when {
                rejectedTooLarge > 0 -> ReleaseAttachmentError.TOO_LARGE
                overflow -> ReleaseAttachmentError.TOO_MANY
                rejectedUnreadable > 0 -> ReleaseAttachmentError.READ_FAILED
                else -> null
            }
        _uiState.value =
            current.copy(
                attachments = merged,
                attachmentError = error,
                createError = null,
            )
    }

    /** 移除一个待上传附件（按文件名定位，同名文件在选择阶段已去重）。 */
    fun removeAttachment(fileName: String) {
        _uiState.value =
            _uiState.value.copy(
                attachments = _uiState.value.attachments.filterNot { it.fileName == fileName },
                attachmentError = null,
            )
    }

    fun consumeAttachmentError() {
        _uiState.value = _uiState.value.copy(attachmentError = null)
    }

    fun consumeCreateError() {
        _uiState.value = _uiState.value.copy(createError = null)
    }

    fun consumeCreated() {
        _uiState.value = _uiState.value.copy(lastCreatedTag = null, lastFailedAttachmentCount = 0)
    }

    /** 提交创建：tag 必填（先过领域层纯逻辑校验），成功后由 UI 刷新列表。 */
    fun submit() {
        val current = _uiState.value
        if (current.submitting) return
        when (val result = ReleaseWriteValidator.validateTag(current.tag)) {
            is ReleaseWriteValidator.Result.Valid -> Unit

            is ReleaseWriteValidator.Result.Invalid -> {
                _uiState.value =
                    current.copy(
                        tagError =
                            when (result.reason) {
                                ReleaseWriteValidator.InvalidReason.TAG_EMPTY -> ReleaseWriteError.TAG_EMPTY
                                ReleaseWriteValidator.InvalidReason.TAG_HAS_WHITESPACE ->
                                    ReleaseWriteError.TAG_HAS_WHITESPACE
                                ReleaseWriteValidator.InvalidReason.TAG_TOO_LONG -> ReleaseWriteError.TAG_TOO_LONG
                            },
                    )
                return
            }
        }
        if (owner.isBlank() || name.isBlank()) return
        viewModelScope.launch {
            _uiState.value = current.copy(submitting = true, createError = null, tagError = null)
            val result =
                createRelease(
                    owner,
                    name,
                    CreateReleaseParams(
                        tag = current.tag,
                        title = current.title,
                        body = current.body,
                        prerelease = current.prerelease,
                        attachments = current.attachments,
                    ),
                )
            _uiState.value =
                when (result) {
                    is MutationResult.Success<CreateReleaseOutcome> ->
                        _uiState.value.copy(
                            submitting = false,
                            showCreateForm = false,
                            tag = "",
                            title = "",
                            body = "",
                            prerelease = false,
                            attachments = emptyList(),
                            attachmentError = null,
                            lastCreatedTag = result.value.release.tagName,
                            lastFailedAttachmentCount = result.value.failed.size,
                        )

                    is MutationResult.Failure ->
                        _uiState.value.copy(submitting = false, createError = result.error.toReleaseWriteError())
                }
        }
    }

    companion object {
        /** 单次提交最多带几个附件：再多就该走命令行 gh release upload 了。 */
        const val MAX_ATTACHMENTS = 10

        /** 单文件上限 50 MB：内容要整个读进内存，超过这个量级手机容易吃 OOM。 */
        const val MAX_ATTACHMENT_BYTES = 50L * 1024 * 1024
    }
}

/** 数据层 [MutationError] → 界面可消费的语义错误。 */
internal fun MutationError.toReleaseWriteError(): ReleaseWriteError =
    when (this) {
        MutationError.Unauthorized -> ReleaseWriteError.UNAUTHORIZED
        is MutationError.Forbidden -> ReleaseWriteError.FORBIDDEN
        MutationError.NotFound -> ReleaseWriteError.UNKNOWN
        is MutationError.Conflict -> ReleaseWriteError.CONFLICT
        is MutationError.Validation -> ReleaseWriteError.VALIDATION
        is MutationError.RateLimited -> ReleaseWriteError.RATE_LIMITED
        is MutationError.Server -> ReleaseWriteError.SERVER
        is MutationError.Network -> ReleaseWriteError.NETWORK
        is MutationError.Unknown -> ReleaseWriteError.UNKNOWN
    }
