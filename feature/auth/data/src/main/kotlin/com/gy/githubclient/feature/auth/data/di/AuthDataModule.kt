/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.data.di

import com.gy.githubclient.core.data.network.GitHubHttpClientFactory
import com.gy.githubclient.core.data.network.NetworkConfig
import com.gy.githubclient.core.domain.network.AuthTokenProvider
import com.gy.githubclient.core.mutation.NoOpAuditSink
import com.gy.githubclient.feature.auth.data.AccountRegistry
import com.gy.githubclient.feature.auth.data.AccountStorage
import com.gy.githubclient.feature.auth.data.AuthRepositoryImpl
import com.gy.githubclient.feature.auth.data.AuthTokenProviderImpl
import com.gy.githubclient.feature.auth.data.OAuthDeviceFlowRepositoryImpl
import com.gy.githubclient.feature.auth.data.PermissionAuditRepositoryImpl
import com.gy.githubclient.feature.auth.data.TotpRepositoryImpl
import com.gy.githubclient.feature.auth.data.local.SecureTokenStore
import com.gy.githubclient.feature.auth.data.remote.GitHubAuthApi
import com.gy.githubclient.feature.auth.data.remote.GitHubOAuthApi
import com.gy.githubclient.feature.auth.data.remote.GitHubPermissionApi
import com.gy.githubclient.feature.auth.domain.repository.AuthRepository
import com.gy.githubclient.feature.auth.domain.repository.OAuthDeviceFlowRepository
import com.gy.githubclient.feature.auth.domain.repository.PermissionAuditRepository
import com.gy.githubclient.feature.auth.domain.repository.TotpRepository
import com.gy.githubclient.feature.auth.domain.usecase.AuditPermissionsUseCase
import com.gy.githubclient.feature.auth.domain.usecase.BindNotificationTokenUseCase
import com.gy.githubclient.feature.auth.domain.usecase.GetCurrentSessionUseCase
import com.gy.githubclient.feature.auth.domain.usecase.ObserveAuthStateUseCase
import com.gy.githubclient.feature.auth.domain.usecase.PollDeviceTokenUseCase
import com.gy.githubclient.feature.auth.domain.usecase.RestoreSessionUseCase
import com.gy.githubclient.feature.auth.domain.usecase.SignInWithOAuthUseCase
import com.gy.githubclient.feature.auth.domain.usecase.SignInWithPatUseCase
import com.gy.githubclient.feature.auth.domain.usecase.SignOutUseCase
import com.gy.githubclient.feature.auth.domain.usecase.StartDeviceFlowUseCase
import io.ktor.client.HttpClient
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module

/** 认证专用 HttpClient 的 Koin qualifier（与 core/download 的 client 隔离）。 */
const val AUTH_HTTP_CLIENT = "authHttpClient"

/** auth data 层 DI：安全存储 + 远程 API + 仓库 + 用例。 */
val authDataModule =
    module {
        // 同时绑定接口别名：AccountRegistry 的构造参数类型是 AccountStorage，
        // koin-test verify 按参数类型匹配，缺接口绑定会在 DI 图测试里误报缺绑定。
        single { SecureTokenStore(androidContext()) }
        single<AccountStorage> { get<SecureTokenStore>() }

        // 认证专用 client：不注入 token（token 按调用显式传入以校验）。
        // 超时与 JSON 配置走统一工厂（T3），不再在本模块重复一遍。
        // 必须带 qualifier：Koin 4 对重复定义后写者胜（不报错）。此前本模块的
        // 无限定 client 与 download 的镜像测速 client（无任何超时）同名互相覆盖，
        // 导致这里收紧的认证超时被静默吞掉，登录/恢复会话可能无限等待。
        single(named(AUTH_HTTP_CLIENT)) {
            // 认证端点分两个域名：Device Flow 走 github.com（国内常被阻断），
            // token 校验走 api.github.com（通常可达）。超时按前者收紧：
            // 原 30s×3 次 = 最坏 96s 才报错，界面只有一个转圈，用户以为"卡死"。
            // T3 把这三档超时参数化后，收紧值直接作为配置传入统一工厂，不再在本模块
            // 另写一份 HttpClient 构造。
            GitHubHttpClientFactory.create(
                NetworkConfig(
                    connectTimeoutMillis = 8_000,
                    socketTimeoutMillis = 12_000,
                    requestTimeoutMillis = 12_000,
                    installJson = true,
                ),
            )
        }

        single { GitHubAuthApi(get<HttpClient>(named(AUTH_HTTP_CLIENT))) }
        single { GitHubPermissionApi(get<HttpClient>(named(AUTH_HTTP_CLIENT))) }
        single<PermissionAuditRepository> { PermissionAuditRepositoryImpl(authRepository = get(), api = get()) }

        single { GitHubOAuthApi(get<HttpClient>(named(AUTH_HTTP_CLIENT))) }

        single<AuthRepository> {
            AuthRepositoryImpl(
                api = get(),
                registry = get(),
                // 审计 sink 由 core:audit 提供；测试/独立加载时退化为空实现。
                auditSink = getOrNull() ?: NoOpAuditSink,
            )
        }

        // 多账号注册表：账号列表 + 活跃账号唯一样式来源（token 全走加密存储）。
        single { AccountRegistry(get<SecureTokenStore>()) }

        single<TotpRepository> { TotpRepositoryImpl(tokenStore = get()) }

        // client_id 由 app 模块 BuildConfig 经 Koin properties 注入；缺省兜底保证单测可构造。
        single<OAuthDeviceFlowRepository> {
            OAuthDeviceFlowRepositoryImpl(
                api = get(),
                clientId = getProperty("oauth.clientId", GitHubOAuthApi.DEFAULT_CLIENT_ID),
            )
        }

        // 依赖倒置：向 core 网络层提供 token 来源（主/通知双通道）。
        single<AuthTokenProvider> { AuthTokenProviderImpl(get<AuthRepository>()) }

        factory { SignInWithPatUseCase(get<AuthRepository>()) }
        factory { SignInWithOAuthUseCase(get<AuthRepository>()) }
        factory { BindNotificationTokenUseCase(get<AuthRepository>()) }
        factory { ObserveAuthStateUseCase(get<AuthRepository>()) }
        factory { RestoreSessionUseCase(get<AuthRepository>()) }
        factory { GetCurrentSessionUseCase(get<AuthRepository>()) }
        factory { SignOutUseCase(get<AuthRepository>()) }
        factory {
            com.gy.githubclient.feature.auth.domain.usecase
                .ObserveAccountsUseCase(get<AuthRepository>())
        }
        factory {
            com.gy.githubclient.feature.auth.domain.usecase
                .SwitchAccountUseCase(get<AuthRepository>())
        }
        factory {
            com.gy.githubclient.feature.auth.domain.usecase
                .RemoveAccountUseCase(get<AuthRepository>())
        }
        factory { StartDeviceFlowUseCase(get<OAuthDeviceFlowRepository>()) }
        factory { PollDeviceTokenUseCase(get<OAuthDeviceFlowRepository>()) }
        factory { AuditPermissionsUseCase(get<PermissionAuditRepository>()) }
        factory {
            com.gy.githubclient.feature.auth.domain.usecase
                .EnrollTotpUseCase(get<TotpRepository>())
        }
        factory {
            com.gy.githubclient.feature.auth.domain.usecase
                .VerifyTotpUseCase(get<TotpRepository>())
        }
        factory {
            com.gy.githubclient.feature.auth.domain.usecase
                .TotpEnrollmentUseCase(get<TotpRepository>())
        }
        factory {
            com.gy.githubclient.feature.auth.domain.usecase
                .ClearTotpUseCase(get<TotpRepository>())
        }
    }
