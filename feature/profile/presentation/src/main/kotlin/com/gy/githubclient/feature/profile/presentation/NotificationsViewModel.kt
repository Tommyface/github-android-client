/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.profile.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationError
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.profile.domain.model.GitHubNotification
import com.gy.githubclient.feature.profile.domain.usecase.ListNotificationsUseCase
import com.gy.githubclient.feature.profile.domain.usecase.MarkNotificationReadUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 通知加载失败的原因分类。
 *
 * 只给"分类"，不给文案：ViewModel 不产出中文字符串，
 * 界面层（`NotificationsError.asText()`）负责把它映射成 `strings.xml` 里的文案。
 */
enum class NotificationsError {
    /** 401：登录态失效。 */
    UNAUTHORIZED,

    /** 403/404：当前凭证（多为 fine-grained PAT）没有 Notifications 权限。 */
    FORBIDDEN,

    /** 网络、限流、5xx 等其余失败。 */
    UNKNOWN,
}

/**
 * 标记已读失败的原因分类（写操作）。
 *
 * 只给"分类"，不给文案：界面层把它映射成 `strings.xml` 里的提示。
 */
enum class NotificationsActionError {
    /** 401：登录态失效。 */
    UNAUTHORIZED,

    /** 403/404：当前凭证没有 Notifications 写权限。 */
    FORBIDDEN,

    /** 429：API 限流。 */
    RATE_LIMITED,

    /** 其余失败。 */
    UNKNOWN,
}

/** 通知页 UI 状态。 */
data class NotificationsUiState(
    val isLoading: Boolean = false,
    val items: List<GitHubNotification> = emptyList(),
    /** 已本地标记已读的线程 id（乐观更新）。 */
    val locallyReadIds: Set<Long> = emptySet(),
    /** 标记已读（写操作）失败的语义原因；null 表示无待提示错误。 */
    val actionError: NotificationsActionError? = null,
    val error: NotificationsError? = null,
) {
    /** 展示中的未读数：本地标记已读的条目立即从未读计数里移除。 */
    val unreadCount: Int get() = items.count { it.unread && it.id !in locallyReadIds }
}

/**
 * 通知中心 ViewModel（v0.6.0 M7）：
 * 进入页面拉取未读通知；点击条目标记已读（乐观更新 + 后台 PATCH）并交给外部打开。
 */
class NotificationsViewModel(
    private val listNotifications: ListNotificationsUseCase,
    private val markRead: MarkNotificationReadUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(NotificationsUiState())
    val uiState: StateFlow<NotificationsUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            _uiState.value =
                when (val result = listNotifications(all = false)) {
                    is NetworkResult.Success ->
                        _uiState.value.copy(isLoading = false, items = result.data)

                    is NetworkResult.Failure ->
                        _uiState.value.copy(
                            isLoading = false,
                            error = errorKindFor(result),
                        )
                }
        }
    }

    /**
     * 点击一条未读通知：立即本地标记已读，同时后台 PATCH 线程端点（mutate 留痕）。
     * 返回该通知的主题跳转 URL（无则 null）。
     */
    fun onOpen(notification: GitHubNotification): String? {
        markReadLocally(notification)
        return notification.subject.url
    }

    /** 显式「标为已读」入口：不打开链接，仅做乐观更新 + 后台 PATCH。 */
    fun onMarkRead(notification: GitHubNotification) {
        markReadLocally(notification)
    }

    /** 界面展示完写失败提示后消费掉，避免重复播报。 */
    fun consumeActionError() {
        _uiState.value = _uiState.value.copy(actionError = null)
    }

    /** 乐观更新 + 后台写；写失败时给出语义原因，不回滚本地标记（下次刷新对齐服务端）。 */
    private fun markReadLocally(notification: GitHubNotification) {
        if (!notification.unread || notification.id in _uiState.value.locallyReadIds) return
        _uiState.value = _uiState.value.copy(locallyReadIds = _uiState.value.locallyReadIds + notification.id)
        viewModelScope.launch {
            val result = markRead(notification.threadId)
            if (result is MutationResult.Failure) {
                _uiState.value = _uiState.value.copy(actionError = actionErrorKindFor(result))
            }
        }
    }

    /** 写失败归类（与加载失败同一语义三分类 + 限流）。 */
    private fun actionErrorKindFor(failure: MutationResult.Failure): NotificationsActionError =
        when (val error = failure.error) {
            is MutationError.Unauthorized -> NotificationsActionError.UNAUTHORIZED
            is MutationError.NotFound -> NotificationsActionError.FORBIDDEN
            is MutationError.Forbidden -> NotificationsActionError.FORBIDDEN
            is MutationError.RateLimited -> NotificationsActionError.RATE_LIMITED
            else -> NotificationsActionError.UNKNOWN
        }

    /** 失败原因归类（保持 v0.6.0 的三分类语义：401 / 无权限 / 其余）。 */
    private fun errorKindFor(failure: NetworkResult.Failure): NotificationsError {
        val error = failure.error
        return when (error) {
            is ApiError.Unauthorized -> NotificationsError.UNAUTHORIZED
            // GitHub 对"凭证无权访问该端点"返回 404（而非 403），故 NotFound 归为无权限。
            is ApiError.NotFound -> NotificationsError.FORBIDDEN
            else -> NotificationsError.UNKNOWN
        }
    }
}
