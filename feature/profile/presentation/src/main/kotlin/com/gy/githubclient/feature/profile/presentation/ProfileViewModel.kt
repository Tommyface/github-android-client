/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.profile.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.auth.domain.usecase.SignOutUseCase
import com.gy.githubclient.feature.profile.domain.model.UserProfile
import com.gy.githubclient.feature.profile.domain.usecase.ClearProfileCacheUseCase
import com.gy.githubclient.feature.profile.domain.usecase.ObserveProfileUseCase
import com.gy.githubclient.feature.profile.domain.usecase.RefreshProfileUseCase
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 需要提示给用户的消息（**语义化**，不含文案）。
 *
 * 文案属于界面层：ViewModel 只说"发生了什么"，界面（ProfileScreen）负责怎么说。
 */
sealed interface ProfileMessage {
    /** 请求失败。 */
    data class Error(
        val kind: ProfileErrorKind,
        val code: Int? = null,
        val detail: String? = null,
    ) : ProfileMessage
}

/** 请求失败的分类。 */
enum class ProfileErrorKind {
    UNAUTHORIZED,
    RATE_LIMITED,
    NOT_FOUND,
    NETWORK,
    HTTP,
    UNKNOWN,
}

/** 个人资料 UI 的一次性事件。 */
sealed interface ProfileEvent {
    data class ShowMessage(
        val message: ProfileMessage,
    ) : ProfileEvent
}

/**
 * 个人资料 ViewModel：
 * - [profile] 观察 Room 缓存，离线可见；刷新失败以事件提示。
 * - [signOut] 同时清理画像缓存与会话，MainActivity 由状态流自动切回登录页。
 */
class ProfileViewModel(
    private val observeProfile: ObserveProfileUseCase,
    private val refreshProfile: RefreshProfileUseCase,
    private val clearProfileCache: ClearProfileCacheUseCase,
    private val signOutUseCase: SignOutUseCase,
) : ViewModel() {
    val profile: StateFlow<UserProfile?> =
        observeProfile()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = null,
            )

    private val _events = Channel<ProfileEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            when (val result = refreshProfile()) {
                is NetworkResult.Success -> Unit
                is NetworkResult.Failure -> _events.trySend(ProfileEvent.ShowMessage(errorMessage(result.error)))
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            clearProfileCache()
            signOutUseCase()
        }
    }

    private fun errorMessage(error: ApiError): ProfileMessage.Error =
        when (error) {
            ApiError.Unauthorized -> ProfileMessage.Error(ProfileErrorKind.UNAUTHORIZED)
            is ApiError.RateLimited -> ProfileMessage.Error(ProfileErrorKind.RATE_LIMITED)
            ApiError.NotFound -> ProfileMessage.Error(ProfileErrorKind.NOT_FOUND)
            is ApiError.Network -> ProfileMessage.Error(ProfileErrorKind.NETWORK, detail = error.cause)
            is ApiError.Http -> ProfileMessage.Error(ProfileErrorKind.HTTP, code = error.code)
            is ApiError.Unknown -> ProfileMessage.Error(ProfileErrorKind.UNKNOWN, detail = error.message)
        }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
