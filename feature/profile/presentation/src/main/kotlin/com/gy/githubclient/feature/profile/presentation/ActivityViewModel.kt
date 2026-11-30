/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.profile.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.profile.domain.model.UserEvent
import com.gy.githubclient.feature.profile.domain.usecase.ListUserEventsUseCase
import com.gy.githubclient.feature.profile.domain.usecase.ObserveProfileUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * 需要提示给用户的消息（**语义化**，不含文案）。
 *
 * 文案属于界面层：ViewModel 只说"发生了什么"，界面（ActivityScreen）负责怎么说。
 */
sealed interface ActivityMessage {
    /** 未获取到用户信息（尚未登录或缓存为空）。 */
    data object NoProfile : ActivityMessage

    /** 请求失败。 */
    data class Error(
        val kind: ActivityErrorKind,
        val code: Int? = null,
        val detail: String? = null,
    ) : ActivityMessage
}

/** 请求失败的分类。 */
enum class ActivityErrorKind {
    UNAUTHORIZED,
    RATE_LIMITED,
    NOT_FOUND,
    NETWORK,
    HTTP,
    UNKNOWN,
}

/** 个人动态页 UI 状态。 */
data class ActivityUiState(
    val events: List<UserEvent> = emptyList(),
    val isLoading: Boolean = false,
    val message: ActivityMessage? = null,
)

/** 个人动态 ViewModel（v0.10.0 N4）。 */
class ActivityViewModel(
    private val observeProfile: ObserveProfileUseCase,
    private val listUserEvents: ListUserEventsUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ActivityUiState())
    val uiState: StateFlow<ActivityUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            val profile = observeProfile().firstOrNull()
            if (profile == null) {
                _uiState.value = _uiState.value.copy(message = ActivityMessage.NoProfile, isLoading = false)
                return@launch
            }
            _uiState.value = _uiState.value.copy(isLoading = true, message = null)
            when (val result = listUserEvents(profile.login)) {
                is NetworkResult.Success -> _uiState.value = _uiState.value.copy(events = result.data, isLoading = false)
                is NetworkResult.Failure ->
                    _uiState.value =
                        _uiState.value.copy(isLoading = false, message = errorMessage(result.error))
            }
        }
    }

    private fun errorMessage(error: ApiError): ActivityMessage.Error =
        when (error) {
            ApiError.Unauthorized -> ActivityMessage.Error(ActivityErrorKind.UNAUTHORIZED)
            is ApiError.RateLimited -> ActivityMessage.Error(ActivityErrorKind.RATE_LIMITED)
            ApiError.NotFound -> ActivityMessage.Error(ActivityErrorKind.NOT_FOUND)
            is ApiError.Network -> ActivityMessage.Error(ActivityErrorKind.NETWORK, detail = error.cause)
            is ApiError.Http -> ActivityMessage.Error(ActivityErrorKind.HTTP, code = error.code)
            is ApiError.Unknown -> ActivityMessage.Error(ActivityErrorKind.UNKNOWN, detail = error.message)
        }
}
