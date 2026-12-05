/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.data

import com.gy.githubclient.core.mutation.AuditEntry
import com.gy.githubclient.core.mutation.AuditSink
import com.gy.githubclient.core.mutation.NoOpAuditSink
import com.gy.githubclient.feature.auth.data.remote.GitHubAuthApi
import com.gy.githubclient.feature.auth.data.remote.GitHubUserDto
import com.gy.githubclient.feature.auth.data.remote.RemoteUserResult
import com.gy.githubclient.feature.auth.domain.model.AccountProfile
import com.gy.githubclient.feature.auth.domain.model.AccountRemovalResult
import com.gy.githubclient.feature.auth.domain.model.AccountSwitchResult
import com.gy.githubclient.feature.auth.domain.model.AuthMethod
import com.gy.githubclient.feature.auth.domain.model.AuthResult
import com.gy.githubclient.feature.auth.domain.model.AuthSession
import com.gy.githubclient.feature.auth.domain.model.AuthState
import com.gy.githubclient.feature.auth.domain.model.AuthUser
import com.gy.githubclient.feature.auth.domain.model.TokenChannel
import com.gy.githubclient.feature.auth.domain.repository.AuthRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 认证仓库实现（多账号版）：
 * - token 明文只存在于 [SecureTokenStore]（EncryptedSharedPreferences），经 [AccountRegistry] 管理；
 * - 领域模型只暴露「是否就绪」、用户画像与账号列表，不泄露 token；
 * - 活跃账号切换通过 [AccountRegistry.version] 触发会话快照重建并广播 [AuthState]，
 *   网络拦截器与全部 Repository 经由 getPrimaryToken/…拿到切换后的 token；
 * - 账号切换与移除写入 [AuditSink] 留痕（不含任何 token）。
 */
class AuthRepositoryImpl(
    private val api: GitHubAuthApi,
    private val registry: AccountRegistry,
    private val auditSink: AuditSink = NoOpAuditSink,
) : AuthRepository {
    /** 已知用户的画像缓存：login → 用户（恢复会话时按需回查）。 */
    private val users = MutableStateFlow<Map<String, AuthUser>>(emptyMap())

    private val mutableAuthState = MutableStateFlow<AuthState>(AuthState.Loading)

    /** 会话重建监听：活跃账号或账号列表任何变化都会触发重新发布。 */
    private val registryScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        registryScope.launch {
            registry.version.collect { publish() }
        }
    }

    override fun observeAuthState(): Flow<AuthState> = mutableAuthState.asStateFlow()

    override suspend fun currentSession(): AuthSession = buildSession()

    override suspend fun restoreSession(): AuthState {
        // 必须等账号表首读完成：否则 activePrimaryToken() 读到空表，会把已登录用户
        // 判成 SignedOut，冷启动先闪一帧登录页再跳首页。
        registry.warmUp()
        val primaryToken = registry.activePrimaryToken()
        if (primaryToken == null) {
            mutableAuthState.value = AuthState.SignedOut
            return AuthState.SignedOut
        }
        // 有 token 但内存无画像（冷启动 / 迁移占位）时，用 token 反查用户并回填 login。
        refreshActiveProfile(primaryToken)
        publish()
        return mutableAuthState.value
    }

    override suspend fun signInWithPat(token: String): AuthResult = signIn(token, AuthMethod.PAT)

    override suspend fun signInWithOAuth(
        accessToken: String,
        scopes: List<String>,
    ): AuthResult = signIn(accessToken, AuthMethod.OAUTH, scopes)

    private suspend fun signIn(
        token: String,
        method: AuthMethod,
        scopes: List<String> = emptyList(),
    ): AuthResult =
        when (val result = api.getCurrentUser(token)) {
            is RemoteUserResult.Success -> {
                val user = result.user.toDomain()
                // 必须先回填画像缓存，再 upsert：
                // AuthSession.isSignedIn = hasPrimaryToken && user != null，而 buildSession()
                // 的 user 取自本缓存。漏掉这一步，publish() 会把刚刚登录成功的会话判成
                // SignedOut —— API 通了、token 也存了，界面却停在登录页不动，用户看到的就是
                // 「点登录没反应」；杀掉进程重开反而进得去（冷启动 restoreSession 会经
                // refreshActiveProfile 补画像）。OAuth 与 PAT 共用本路径，一处修两处通。
                users.value = users.value + (user.login to user)
                registry.upsert(recordFor(user, token, null, method, scopes), makeActive = true)
                // 显式 publish，不等 registry.version 的异步收集：那条链路在
                // Dispatchers.Default 上跑，与下面立刻执行的 buildSession() 存在竞争。
                publish()
                AuthResult.Success(buildSession())
            }

            is RemoteUserResult.Unauthorized ->
                AuthResult.Failure.InvalidToken(TokenChannel.PRIMARY)

            is RemoteUserResult.RateLimited ->
                AuthResult.Failure.RateLimited(result.retryAfter)

            is RemoteUserResult.Error ->
                AuthResult.Failure.Network(result.message)
        }

    override suspend fun bindNotificationToken(token: String): AuthResult =
        when (val result = api.getCurrentUser(token)) {
            is RemoteUserResult.Success -> {
                val login = registry.currentActiveLogin()
                val record = login?.let { active -> registry.currentAccounts().firstOrNull { it.login == active } }
                if (record == null) {
                    AuthResult.Failure.InvalidToken(TokenChannel.NOTIFICATION)
                } else {
                    registry.upsert(record.copy(notificationToken = token), makeActive = false)
                    publish()
                    AuthResult.Success(buildSession())
                }
            }

            is RemoteUserResult.Unauthorized ->
                AuthResult.Failure.InvalidToken(TokenChannel.NOTIFICATION)

            is RemoteUserResult.RateLimited ->
                AuthResult.Failure.RateLimited(result.retryAfter)

            is RemoteUserResult.Error ->
                AuthResult.Failure.Network(result.message)
        }

    override suspend fun getPrimaryToken(): String? = registry.activePrimaryToken()

    override suspend fun getNotificationToken(): String? = registry.activeNotificationToken()

    override suspend fun signOut(channel: TokenChannel?) {
        val active = registry.currentActiveLogin()
        if (active != null && (channel == null || channel == TokenChannel.PRIMARY)) {
            // 登出即移除活跃账号；若还有其它账号，注册表会自动降级切换到下一个。
            registry.remove(active)
        } else if (channel == TokenChannel.NOTIFICATION && active != null) {
            registry.clearNotificationToken(active)
        }
        publish()
    }

    override suspend fun setAuthMethod(method: AuthMethod) {
        val login = registry.currentActiveLogin() ?: return
        registry
            .currentAccounts()
            .firstOrNull { it.login == login }
            ?.let { registry.upsert(it.copy(method = method), makeActive = false) }
    }

    override fun observeAccounts(): Flow<List<AccountProfile>> =
        registry.accounts.map { accounts ->
            accounts.map { it.toProfile(it.login == registry.currentActiveLogin()) }
        }

    override suspend fun switchAccount(login: String): AccountSwitchResult {
        val result =
            when (registry.switch(login)) {
                is AccountRegistryResult.Switched -> {
                    refreshActiveProfile(registry.activePrimaryToken())
                    auditAccount("account_switch", login, success = true)
                    AccountSwitchResult.Success(login)
                }

                AccountRegistryResult.NotFound -> {
                    auditAccount("account_switch", login, success = false)
                    AccountSwitchResult.AccountNotFound
                }

                else -> AccountSwitchResult.AccountNotFound
            }
        publish()
        return result
    }

    override suspend fun removeAccount(login: String): AccountRemovalResult =
        when (val removed = registry.remove(login)) {
            is AccountRegistryResult.RemovedSwitchedTo -> {
                refreshActiveProfile(registry.activePrimaryToken())
                auditAccount("account_remove", login, success = true)
                publish()
                AccountRemovalResult.ActiveRemovedSwitchedTo(removed.login)
            }

            AccountRegistryResult.RemovedSignedOut -> {
                auditAccount("account_remove", login, success = true)
                publish()
                AccountRemovalResult.SignedOut
            }

            AccountRegistryResult.RemovedOther -> {
                auditAccount("account_remove", login, success = true)
                publish()
                AccountRemovalResult.Removed
            }

            AccountRegistryResult.NotFound -> {
                auditAccount("account_remove", login, success = false)
                AccountRemovalResult.AccountNotFound
            }

            is AccountRegistryResult.Switched -> AccountRemovalResult.Removed
        }

    /** 用活跃 token 反查用户画像；login 为迁移占位时回填真实 login。 */
    private suspend fun refreshActiveProfile(token: String?) {
        if (token == null) return
        when (val result = api.getCurrentUser(token)) {
            is RemoteUserResult.Success -> {
                val user = result.user.toDomain()
                val login = registry.currentActiveLogin()
                registry
                    .currentAccounts()
                    .firstOrNull { it.login == login }
                    ?.let { record ->
                        val target =
                            if (record.login == LEGACY_PLACEHOLDER_LOGIN) {
                                user.login
                            } else {
                                record.login
                            }
                        users.value = users.value + (target to user)
                        registry.upsert(
                            record.copy(
                                login = target,
                                displayName = user.displayName,
                                avatarUrl = user.avatarUrl,
                                htmlUrl = user.htmlUrl,
                            ),
                            makeActive = false,
                        )
                    }
            }

            else -> Unit // token 失效由后续 API 调用触发 401 时统一清理
        }
    }

    private fun recordFor(
        user: AuthUser,
        token: String,
        notificationToken: String?,
        method: AuthMethod,
        scopes: List<String>,
    ): AccountRecord =
        AccountRecord(
            login = user.login,
            displayName = user.displayName,
            avatarUrl = user.avatarUrl,
            htmlUrl = user.htmlUrl,
            primaryToken = token,
            notificationToken = notificationToken,
            method = method,
            scopes = scopes,
        )

    private suspend fun auditAccount(
        action: String,
        target: String,
        success: Boolean,
    ) {
        auditSink.record(
            AuditEntry(
                action = action,
                target = target,
                success = success,
                message = null,
                timestampMillis = System.currentTimeMillis(),
            ),
        )
    }

    private fun buildSession(): AuthSession {
        val active = registry.currentActiveLogin()
        val record = registry.currentAccounts().firstOrNull { it.login == active }
        return AuthSession(
            user = active?.let { users.value[it] },
            hasPrimaryToken = record != null,
            hasNotificationToken = record?.notificationToken != null,
            method = record?.method,
            scopes = record?.scopes.orEmpty(),
        )
    }

    private fun publish() {
        // 账号表还没读完时结论不可信：保持 Loading，别先给一帧 SignedOut。
        // 用户主动退登不受影响 —— 那时 isLoaded 已经是 true。
        if (!registry.isLoaded && mutableAuthState.value !is AuthState.SignedIn) {
            mutableAuthState.value = AuthState.Loading
            return
        }
        val session = buildSession()
        mutableAuthState.value =
            if (session.isSignedIn) {
                AuthState.SignedIn(session)
            } else {
                AuthState.SignedOut
            }
    }

    private fun AccountRecord.toProfile(isActive: Boolean): AccountProfile =
        AccountProfile(
            login = login,
            displayName = displayName,
            avatarUrl = avatarUrl,
            htmlUrl = htmlUrl,
            isActive = isActive,
        )

    private fun GitHubUserDto.toDomain(): AuthUser =
        AuthUser(
            login = login,
            displayName = displayName,
            avatarUrl = avatarUrl,
            htmlUrl = htmlUrl,
        )

    private companion object {
        /** 迁移占位 login（与 SecureTokenStore 一致）。 */
        const val LEGACY_PLACEHOLDER_LOGIN = "@legacy"
    }
}
