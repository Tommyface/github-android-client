/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.feature.auth.domain.model.AccountProfile
import com.gy.githubclient.feature.auth.domain.model.AccountRemovalResult
import com.gy.githubclient.feature.auth.domain.model.AccountSwitchResult
import com.gy.githubclient.feature.auth.domain.usecase.ObserveAccountsUseCase
import com.gy.githubclient.feature.auth.domain.usecase.RemoveAccountUseCase
import com.gy.githubclient.feature.auth.domain.usecase.SwitchAccountUseCase
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 账号管理一次性消息的语义分类：ViewModel 只发类型，文案由 UI 层映射到资源。 */
sealed interface AccountMessage {
    data class Switched(
        val login: String,
    ) : AccountMessage

    /** 非活跃账号被移除。 */
    data class Removed(
        val login: String,
    ) : AccountMessage

    /** 活跃账号被移除，已自动切换到下一个账号。 */
    data class ActiveRemoved(
        val login: String,
    ) : AccountMessage

    data object SignedOut : AccountMessage

    data object NotFound : AccountMessage
}

/**
 * 账号管理 ViewModel：账号列表观察 + 切换/移除动作。
 * 切换与移除由数据层广播（AuthState / 账号 Flow），这里只负责发起与回执消息。
 */
class AccountManagerViewModel(
    observeAccounts: ObserveAccountsUseCase,
    private val switchAccount: SwitchAccountUseCase,
    private val removeAccount: RemoveAccountUseCase,
) : ViewModel() {
    val accounts: StateFlow<List<AccountProfile>> =
        observeAccounts()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    private val mutableMessages = Channel<AccountMessage>(Channel.BUFFERED)

    val messages = mutableMessages.receiveAsFlow()

    fun switch(login: String) {
        viewModelScope.launch {
            val message =
                when (switchAccount(login)) {
                    is AccountSwitchResult.Success -> AccountMessage.Switched(login)
                    AccountSwitchResult.AccountNotFound -> AccountMessage.NotFound
                }
            mutableMessages.send(message)
        }
    }

    fun remove(login: String) {
        viewModelScope.launch {
            val message =
                when (val result = removeAccount(login)) {
                    is AccountRemovalResult.ActiveRemovedSwitchedTo ->
                        AccountMessage.ActiveRemoved(result.login)

                    AccountRemovalResult.SignedOut -> AccountMessage.SignedOut
                    AccountRemovalResult.Removed -> AccountMessage.Removed(login)
                    AccountRemovalResult.AccountNotFound -> AccountMessage.NotFound
                }
            mutableMessages.send(message)
        }
    }
}
