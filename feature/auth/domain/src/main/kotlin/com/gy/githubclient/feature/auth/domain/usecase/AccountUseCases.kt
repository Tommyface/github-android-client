/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.domain.usecase

import com.gy.githubclient.feature.auth.domain.model.AccountProfile
import com.gy.githubclient.feature.auth.domain.model.AccountRemovalResult
import com.gy.githubclient.feature.auth.domain.model.AccountSwitchResult
import com.gy.githubclient.feature.auth.domain.repository.AuthRepository
import kotlinx.coroutines.flow.Flow

/** 观察账号列表（含活跃标记）。 */
class ObserveAccountsUseCase(
    private val repository: AuthRepository,
) {
    operator fun invoke(): Flow<List<AccountProfile>> = repository.observeAccounts()
}

/** 切换活跃账号；此后全 app 数据层以该账号凭据访问 GitHub。 */
class SwitchAccountUseCase(
    private val repository: AuthRepository,
) {
    suspend operator fun invoke(login: String): AccountSwitchResult = repository.switchAccount(login)
}

/** 移除账号；移除活跃账号时自动降级（切下一个或登出）。 */
class RemoveAccountUseCase(
    private val repository: AuthRepository,
) {
    suspend operator fun invoke(login: String): AccountRemovalResult = repository.removeAccount(login)
}
