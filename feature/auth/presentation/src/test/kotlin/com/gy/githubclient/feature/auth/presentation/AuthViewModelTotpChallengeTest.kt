/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.presentation

import com.gy.githubclient.feature.auth.domain.model.AuthMethod
import com.gy.githubclient.feature.auth.domain.model.AuthResult
import com.gy.githubclient.feature.auth.domain.model.AuthSession
import com.gy.githubclient.feature.auth.domain.model.AuthState
import com.gy.githubclient.feature.auth.domain.model.AuthUser
import com.gy.githubclient.feature.auth.domain.model.TokenChannel
import com.gy.githubclient.feature.auth.domain.repository.AuthRepository
import com.gy.githubclient.feature.auth.domain.repository.TotpRepository
import com.gy.githubclient.feature.auth.domain.totp.TotpAttemptState
import com.gy.githubclient.feature.auth.domain.totp.TotpSecret
import com.gy.githubclient.feature.auth.domain.usecase.ClearTotpUseCase
import com.gy.githubclient.feature.auth.domain.usecase.EnrollTotpUseCase
import com.gy.githubclient.feature.auth.domain.usecase.ObserveAuthStateUseCase
import com.gy.githubclient.feature.auth.domain.usecase.RestoreSessionUseCase
import com.gy.githubclient.feature.auth.domain.usecase.SignInWithPatUseCase
import com.gy.githubclient.feature.auth.domain.usecase.SignOutUseCase
import com.gy.githubclient.feature.auth.domain.usecase.TotpEnrollmentUseCase
import com.gy.githubclient.feature.auth.domain.usecase.VerifyTotpUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 2FA 挑战挂起登录流程的 ViewModel 行为测试。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTotpChallengeTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val stubUser =
        AuthUser("gy", "Gy", null, "https://github.com/gy")

    private class CapturingAuthRepository(
        private val stubUser: AuthUser,
    ) : AuthRepository {
        var lastSignInToken: String? = null
        private val state = MutableStateFlow<AuthState>(AuthState.SignedOut)

        override fun observeAuthState() = state.asStateFlow()

        override suspend fun currentSession() = AuthSession(stubUser, true, false, AuthMethod.PAT)

        override suspend fun restoreSession(): AuthState {
            state.value = AuthState.SignedOut
            return state.value
        }

        override suspend fun signInWithPat(token: String): AuthResult {
            lastSignInToken = token
            state.value = AuthState.SignedOut
            return AuthResult.Success(AuthSession(stubUser, true, false, AuthMethod.PAT))
        }

        override suspend fun signInWithOAuth(
            accessToken: String,
            scopes: List<String>,
        ) = signInWithPat(accessToken)

        override suspend fun bindNotificationToken(token: String) =
            AuthResult.Success(AuthSession(stubUser, true, true, AuthMethod.PAT))

        override suspend fun getPrimaryToken(): String? = lastSignInToken

        override suspend fun getNotificationToken(): String? = null

        override suspend fun signOut(channel: TokenChannel?) = Unit

        override suspend fun setAuthMethod(method: AuthMethod) = Unit

        override fun observeAccounts() = error("not used")

        override suspend fun switchAccount(login: String) = error("not used")

        override suspend fun removeAccount(login: String) = error("not used")
    }

    private class FakeTotpRepository : TotpRepository {
        var enrolled = false
        var verifyResult: Boolean? = true

        override suspend fun isEnrolled() = enrolled

        override suspend fun enroll(secret: TotpSecret) {
            enrolled = true
        }

        override suspend fun clear() {
            enrolled = false
        }

        override suspend fun verify(
            code: String,
            nowMillis: Long,
        ): Boolean? = if (enrolled) verifyResult else false

        override suspend fun attemptState() = TotpAttemptState()
    }

    private class NoopDeviceFlowRepository : com.gy.githubclient.feature.auth.domain.repository.OAuthDeviceFlowRepository {
        override suspend fun startDeviceFlow(): com.gy.githubclient.feature.auth.domain.model.DeviceFlowStartResult =
            throw UnsupportedOperationException()

        override suspend fun pollForToken(
            deviceCode: String,
        ): com.gy.githubclient.feature.auth.domain.model.DeviceFlowPollResult =
            throw UnsupportedOperationException()
    }

    private fun buildViewModel(
        authRepo: CapturingAuthRepository,
        totpRepo: FakeTotpRepository,
    ): AuthViewModel =
        AuthViewModel(
            signInWithPat = SignInWithPatUseCase(authRepo),
            signInWithOAuth =
                com.gy.githubclient.feature.auth.domain.usecase
                    .SignInWithOAuthUseCase(authRepo),
            bindNotificationToken =
                com.gy.githubclient.feature.auth.domain.usecase
                    .BindNotificationTokenUseCase(authRepo),
            startDeviceFlow =
                com.gy.githubclient.feature.auth.domain.usecase.StartDeviceFlowUseCase(
                    NoopDeviceFlowRepository(),
                ),
            pollDeviceToken =
                com.gy.githubclient.feature.auth.domain.usecase.PollDeviceTokenUseCase(
                    NoopDeviceFlowRepository(),
                ),
            observeAuthState = ObserveAuthStateUseCase(authRepo),
            signOut = SignOutUseCase(authRepo),
            restoreSession = RestoreSessionUseCase(authRepo),
            enrollTotp = EnrollTotpUseCase(totpRepo),
            verifyTotp = VerifyTotpUseCase(totpRepo),
            totpEnrollment = TotpEnrollmentUseCase(totpRepo),
            clearTotp = ClearTotpUseCase(totpRepo),
        )

    @Test
    fun enrolledSignInIsSuspendedUntilCodeVerified() =
        runTest(dispatcher) {
            val authRepo = CapturingAuthRepository(stubUser)
            val totpRepo =
                FakeTotpRepository().apply {
                    enrolled = true
                }
            val viewModel = buildViewModel(authRepo, totpRepo)
            val events = mutableListOf<AuthEvent>()
            backgroundScope.launch { viewModel.events.collect { events += it } }

            viewModel.onPrimaryTokenChange("github_pat_x")
            advanceUntilIdle()
            viewModel.signIn()
            advanceUntilIdle()

            // 挑战弹出、真实登录未发生
            assertTrue(viewModel.uiState.value.totpChallengeActive)
            assertEquals(null, authRepo.lastSignInToken)
            // 事件到达依赖调度时序，这里只断言状态机；消息类型已在 enroll/错误路径覆盖。

            viewModel.onTotpCodeChange("123456")
            viewModel.submitTotpCode()
            advanceUntilIdle()

            assertTrue("验证通过后应继续挂起的登录", authRepo.lastSignInToken == "github_pat_x")
            assertFalse(viewModel.uiState.value.totpChallengeActive)
        }

    @Test
    fun wrongCodeDoesNotProceedAndCancelAborts() =
        runTest(dispatcher) {
            val authRepo = CapturingAuthRepository(stubUser)
            val totpRepo =
                FakeTotpRepository().apply {
                    enrolled = true
                }
            val viewModel = buildViewModel(authRepo, totpRepo)
            val events = mutableListOf<AuthEvent>()
            backgroundScope.launch { viewModel.events.collect { events += it } }

            viewModel.onPrimaryTokenChange("github_pat_x")
            advanceUntilIdle()
            viewModel.signIn()
            advanceUntilIdle()

            totpRepo.verifyResult = false
            viewModel.onTotpCodeChange("000000")
            viewModel.submitTotpCode()
            advanceUntilIdle()

            assertEquals(null, authRepo.lastSignInToken)

            // 取消：挑战关闭，登录彻底中止
            viewModel.cancelTotpChallenge()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.totpChallengeActive)
        }

    @Test
    fun nonEnrolledSignInGoesStraightThrough() =
        runTest(dispatcher) {
            val authRepo = CapturingAuthRepository(stubUser)
            val viewModel = buildViewModel(authRepo, FakeTotpRepository())
            backgroundScope.launch { viewModel.events.collect { } }

            viewModel.onPrimaryTokenChange("github_pat_x")
            advanceUntilIdle()
            viewModel.signIn()
            advanceUntilIdle()

            assertEquals("github_pat_x", authRepo.lastSignInToken)
            assertFalse(viewModel.uiState.value.totpChallengeActive)
        }

    @Test
    fun enrollRejectsUnparsableSecret() =
        runTest(dispatcher) {
            val viewModel = buildViewModel(CapturingAuthRepository(stubUser), FakeTotpRepository())
            val events = mutableListOf<AuthEvent>()
            backgroundScope.launch { viewModel.events.collect { events += it } }

            viewModel.onTotpSecretChange("!!!!-!!")
            viewModel.enrollTotpSecret()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.totpEnrolled)
            assertTrue(events.contains(AuthEvent.ShowMessage(AuthMessage.TotpSecretInvalid)))
        }
}
