/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.snapshot

import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.gy.githubclient.core.domain.share.ShareManager
import com.gy.githubclient.core.presentation.theme.GithubClientTheme
import com.gy.githubclient.core.presentation.theme.ThemeMode
import com.gy.githubclient.feature.auth.domain.model.AccountProfile
import com.gy.githubclient.feature.auth.domain.model.AccountRemovalResult
import com.gy.githubclient.feature.auth.domain.model.AccountSwitchResult
import com.gy.githubclient.feature.auth.domain.model.AuthMethod
import com.gy.githubclient.feature.auth.domain.model.AuthResult
import com.gy.githubclient.feature.auth.domain.model.AuthSession
import com.gy.githubclient.feature.auth.domain.model.AuthState
import com.gy.githubclient.feature.auth.domain.model.TokenChannel
import com.gy.githubclient.feature.auth.domain.repository.AuthRepository
import com.gy.githubclient.feature.auth.domain.usecase.ObserveAccountsUseCase
import com.gy.githubclient.feature.auth.domain.usecase.RemoveAccountUseCase
import com.gy.githubclient.feature.auth.domain.usecase.SwitchAccountUseCase
import com.gy.githubclient.feature.auth.presentation.AccountManagerViewModel
import com.gy.githubclient.settings.AppSettingsStore
import com.gy.githubclient.settings.SettingsScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

/**
 * 设置页 Paparazzi 快照（视觉回归试点 5 屏之一）。
 *
 * 纯 JVM 渲染（layoutlib），无真机/模拟器依赖，CI 可跑。
 * 基线通过 `recordPaparazziDebug` 生成，提交进 src/test/snapshot；
 * 日常门禁用 `verifyPaparazziDebug`（或直接 testDebugUnitTest）比对。
 *
 * SettingsScreen 组合了 AccountManagerSection（koinViewModel）与崩溃导出（koinInject），
 * 这里提供最小 Koin 容器（空账号的 AccountManagerViewModel）与空 ViewModelStoreOwner，
 * 其余依赖（AppSettingsStore）走真实实现。
 */
class SettingsScreenSnapshotTest {
    @get:Rule
    val paparazzi =
        Paparazzi(
            deviceConfig = DeviceConfig.PIXEL_5,
            theme = "android:Theme.Material.Light.NoActionBar",
        )

    /** 快照不关心分享/账号行为：给最小空实现。 */
    private val noopShareManager =
        object : ShareManager {
            override fun shareText(text: String) = Unit

            override fun shareFile(
                fileName: String,
                content: String,
                mimeType: String,
            ) = Unit

            override fun pickFile(
                mimeType: String,
                onResult: (String?) -> Unit,
            ) = Unit
        }

    private class FakeAuthRepository : AuthRepository {
        val accounts = MutableStateFlow<List<AccountProfile>>(emptyList())

        override fun observeAuthState(): Flow<AuthState> = flowOf(AuthState.SignedOut)

        override suspend fun currentSession(): AuthSession = throw UnsupportedOperationException()

        override suspend fun restoreSession(): AuthState = AuthState.SignedOut

        override suspend fun signInWithPat(token: String): AuthResult = throw UnsupportedOperationException()

        override suspend fun signInWithOAuth(
            accessToken: String,
            scopes: List<String>,
        ): AuthResult = throw UnsupportedOperationException()

        override suspend fun bindNotificationToken(token: String): AuthResult = throw UnsupportedOperationException()

        override suspend fun getPrimaryToken(): String? = null

        override suspend fun getNotificationToken(): String? = null

        override suspend fun signOut(channel: TokenChannel?) = Unit

        override suspend fun setAuthMethod(method: AuthMethod) = Unit

        override fun observeAccounts(): Flow<List<AccountProfile>> = accounts

        override suspend fun switchAccount(login: String): AccountSwitchResult = throw UnsupportedOperationException()

        override suspend fun removeAccount(login: String): AccountRemovalResult = throw UnsupportedOperationException()
    }

    private val fakeRepo = FakeAuthRepository()

    @Before
    fun setUp() {
        startKoin {
            modules(
                module {
                    single<ShareManager> { noopShareManager }
                    single { ObserveAccountsUseCase(fakeRepo) }
                    single { SwitchAccountUseCase(fakeRepo) }
                    single { RemoveAccountUseCase(fakeRepo) }
                    single { AccountManagerViewModel(get(), get(), get()) }
                },
            )
        }
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun settingsScreenDefaults() {
        paparazzi.snapshot {
            GithubClientTheme(themeMode = ThemeMode.LIGHT) {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides
                        object : ViewModelStoreOwner {
                            override val viewModelStore: ViewModelStore = ViewModelStore()
                        },
                ) {
                    SettingsScreen(
                        onBack = {},
                        store = AppSettingsStore(paparazzi.context),
                    )
                }
            }
        }
    }
}
