/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.profile.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.profile.domain.model.OrgMember
import com.gy.githubclient.feature.profile.domain.model.OrgSummary
import com.gy.githubclient.feature.profile.domain.usecase.GetOrgUseCase
import com.gy.githubclient.feature.profile.domain.usecase.ListOrgMembersUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 需要提示给用户的消息（**语义化**，不含文案）。
 *
 * 文案属于界面层：ViewModel 只说"发生了什么"，界面（OrgScreen）负责怎么说。
 */
sealed interface OrgMessage {
    /** 查询输入为空。 */
    data object EmptyQuery : OrgMessage

    /** 请求失败。 */
    data class Error(
        val kind: OrgErrorKind,
        val code: Int? = null,
        val detail: String? = null,
    ) : OrgMessage
}

/** 请求失败的分类。 */
enum class OrgErrorKind {
    UNAUTHORIZED,
    RATE_LIMITED,
    NOT_FOUND,
    NETWORK,
    HTTP,
    UNKNOWN,
}

/** 组织信息页 UI 状态（v0.15.0 A5）。 */
data class OrgUiState(
    val query: String = "",
    val org: OrgSummary? = null,
    val members: List<OrgMember> = emptyList(),
    val isLoading: Boolean = false,
    val message: OrgMessage? = null,
)

/** 组织信息 ViewModel（只读，v0.15.0 A5）。 */
class OrgViewModel(
    private val getOrg: GetOrgUseCase,
    private val listOrgMembers: ListOrgMembersUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(OrgUiState())
    val uiState: StateFlow<OrgUiState> = _uiState.asStateFlow()

    fun onQueryChange(value: String) {
        _uiState.value = _uiState.value.copy(query = value)
    }

    fun load() {
        val login = _uiState.value.query.trim()
        if (login.isBlank()) {
            _uiState.value = _uiState.value.copy(message = OrgMessage.EmptyQuery)
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, message = null, org = null, members = emptyList())
            when (val result = getOrg(login)) {
                is NetworkResult.Success -> {
                    _uiState.value = _uiState.value.copy(org = result.data, isLoading = false)
                    loadMembers(login)
                }
                is NetworkResult.Failure ->
                    _uiState.value = _uiState.value.copy(isLoading = false, message = errorMessage(result.error))
            }
        }
    }

    private suspend fun loadMembers(login: String) {
        when (val result = listOrgMembers(login)) {
            is NetworkResult.Success -> _uiState.value = _uiState.value.copy(members = result.data)
            // 成员列表失败不清除已加载的组织概要：public members 可能因隐私隐藏，静默降级。
            is NetworkResult.Failure -> Unit
        }
    }

    private fun errorMessage(error: ApiError): OrgMessage.Error =
        when (error) {
            ApiError.Unauthorized -> OrgMessage.Error(OrgErrorKind.UNAUTHORIZED)
            is ApiError.RateLimited -> OrgMessage.Error(OrgErrorKind.RATE_LIMITED)
            ApiError.NotFound -> OrgMessage.Error(OrgErrorKind.NOT_FOUND)
            is ApiError.Network -> OrgMessage.Error(OrgErrorKind.NETWORK, detail = error.cause)
            is ApiError.Http -> OrgMessage.Error(OrgErrorKind.HTTP, code = error.code)
            is ApiError.Unknown -> OrgMessage.Error(OrgErrorKind.UNKNOWN, detail = error.message)
        }
}
