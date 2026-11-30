/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.mutation.MutationError
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.discover.domain.model.CreateReleaseParams
import com.gy.githubclient.feature.discover.domain.model.CreatedRelease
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

/** 创建 Release 的 UI 状态（3.3）。 */
data class ReleaseCreateUiState(
    val showCreateForm: Boolean = false,
    val tag: String = "",
    val title: String = "",
    val body: String = "",
    val prerelease: Boolean = false,
    val submitting: Boolean = false,
    /** 表单字段级校验错误（tag）。 */
    val tagError: ReleaseWriteError? = null,
    /** 服务端 / 网络失败的可行动语义错误。 */
    val createError: ReleaseWriteError? = null,
    /** 创建成功后给刷新 / 提示用。 */
    val lastCreatedTag: String? = null,
)

/**
 * 创建 Release（3.3）：表单校验走领域层 [ReleaseWriteValidator]，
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
                tagError = null,
                createError = null,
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

    fun consumeCreateError() {
        _uiState.value = _uiState.value.copy(createError = null)
    }

    fun consumeCreated() {
        _uiState.value = _uiState.value.copy(lastCreatedTag = null)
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
            val result = createRelease(owner, name, CreateReleaseParams(current.tag, current.title, current.body, current.prerelease))
            _uiState.value =
                when (result) {
                    is MutationResult.Success<CreatedRelease> ->
                        _uiState.value.copy(
                            submitting = false,
                            showCreateForm = false,
                            tag = "",
                            title = "",
                            body = "",
                            prerelease = false,
                            lastCreatedTag = result.value.tagName,
                        )

                    is MutationResult.Failure ->
                        _uiState.value.copy(submitting = false, createError = result.error.toReleaseWriteError())
                }
        }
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
