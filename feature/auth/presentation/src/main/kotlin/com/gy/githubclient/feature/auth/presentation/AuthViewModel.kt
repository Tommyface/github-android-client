/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.feature.auth.domain.model.AuthResult
import com.gy.githubclient.feature.auth.domain.model.AuthState
import com.gy.githubclient.feature.auth.domain.model.DeviceCodeChallenge
import com.gy.githubclient.feature.auth.domain.model.DeviceFlowPollResult
import com.gy.githubclient.feature.auth.domain.model.DeviceFlowStartResult
import com.gy.githubclient.feature.auth.domain.model.TokenChannel
import com.gy.githubclient.feature.auth.domain.usecase.BindNotificationTokenUseCase
import com.gy.githubclient.feature.auth.domain.usecase.ClearTotpUseCase
import com.gy.githubclient.feature.auth.domain.usecase.EnrollTotpUseCase
import com.gy.githubclient.feature.auth.domain.usecase.ObserveAuthStateUseCase
import com.gy.githubclient.feature.auth.domain.usecase.PollDeviceTokenUseCase
import com.gy.githubclient.feature.auth.domain.usecase.RestoreSessionUseCase
import com.gy.githubclient.feature.auth.domain.usecase.SignInWithOAuthUseCase
import com.gy.githubclient.feature.auth.domain.usecase.SignInWithPatUseCase
import com.gy.githubclient.feature.auth.domain.usecase.SignOutUseCase
import com.gy.githubclient.feature.auth.domain.usecase.StartDeviceFlowUseCase
import com.gy.githubclient.feature.auth.domain.usecase.TotpEnrollmentUseCase
import com.gy.githubclient.feature.auth.domain.usecase.VerifyTotpUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

/** 登录表单与一次性事件。 */
data class AuthUiState(
    val primaryToken: String = "",
    val notificationToken: String = "",
    val isSubmitting: Boolean = false,
    val isBindingNotification: Boolean = false,
    val deviceFlow: DeviceFlowUiState = DeviceFlowUiState.Idle,
    /** TOTP 第二因子是否已登记（登记后登录需先通过 2FA 挑战）。 */
    val totpEnrolled: Boolean = false,
    /** TOTP 登记表单可见性（手动输入 secret 或扫码）。 */
    val totpFormVisible: Boolean = false,
    val totpSecretInput: String = "",
    /** 2FA 挑战进行中：登录动作被挂起，等 6 位码验证通过后继续。 */
    val totpChallengeActive: Boolean = false,
    val totpCode: String = "",
    val isVerifyingTotp: Boolean = false,
    /**
     * Device Flow 因传输层问题发起失败或轮询中止后置 true。
     *
     * 界面据此把滚动位置与输入焦点送回 Token 卡片（`LoginScreen` 的 `LaunchedEffect`）。
     * 用户点的是"账号登录"，失败后只弹一条 Toast、让他在三张卡片之间自己找出口，
     * 正是真机反馈里"卡死"的观感来源之一。
     */
    val suggestTokenLogin: Boolean = false,
)

/** OAuth Device Flow 界面状态机。 */
sealed interface DeviceFlowUiState {
    data object Idle : DeviceFlowUiState

    data object Requesting : DeviceFlowUiState

    data class AwaitingAuthorization(
        val userCode: String,
        val verificationUri: String,
        val expiresAtMillis: Long,
    ) : DeviceFlowUiState

    data object Expired : DeviceFlowUiState

    data object Denied : DeviceFlowUiState
}

sealed interface AuthEvent {
    data class ShowMessage(
        val message: AuthMessage,
    ) : AuthEvent

    data object LoginSuccess : AuthEvent

    data object NotificationBound : AuthEvent
}

/**
 * 认证界面 ViewModel。
 * - [authState] 来自仓库的状态流（冷启动恢复后由 init 触发）。
 * - [uiState] 仅表单瞬时状态；token 明文只在内存停留到提交，随后交给安全存储。
 * - Device Flow：发起授权 → 展示 user_code → 按间隔轮询 → 复用 OAuth 登录管线入库。
 * - 一次性消息只发语义类型（[AuthMessage]），文案由界面层映射到字符串资源。
 */
@Suppress("LongParameterList") // 用例逐一显式注入（Koin 构造式 DI），超出阈值属预期
class AuthViewModel(
    private val signInWithPat: SignInWithPatUseCase,
    private val signInWithOAuth: SignInWithOAuthUseCase,
    private val bindNotificationToken: BindNotificationTokenUseCase,
    private val startDeviceFlow: StartDeviceFlowUseCase,
    private val pollDeviceToken: PollDeviceTokenUseCase,
    observeAuthState: ObserveAuthStateUseCase,
    private val signOut: SignOutUseCase,
    private val restoreSession: RestoreSessionUseCase,
    private val enrollTotp: EnrollTotpUseCase,
    private val verifyTotp: VerifyTotpUseCase,
    private val totpEnrollment: TotpEnrollmentUseCase,
    private val clearTotp: ClearTotpUseCase,
) : ViewModel() {
    val authState: StateFlow<AuthState> =
        observeAuthState()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = AuthState.Loading,
            )

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _events = Channel<AuthEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var deviceFlowJob: Job? = null

    /** 2FA 挑战挂起期间暂存的待登录 token（只留在内存，不落盘不落日志）。 */
    private var pendingPrimaryToken: String? = null
    private var pendingOAuthAccessToken: String? = null
    private var pendingOAuthScopes: List<String> = emptyList()

    init {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(totpEnrolled = totpEnrollment())
            restoreSession()
        }
    }

    fun onPrimaryTokenChange(value: String) {
        _uiState.value =
            _uiState.value.copy(
                primaryToken = value,
                // 用户已经在粘贴了：提示使命结束，再留着会让卡片一直带红字。
                // 清空输入（value 为空）时保留原提示，避免"删完字提示又蹦出来"。
                suggestTokenLogin = if (value.isBlank()) _uiState.value.suggestTokenLogin else false,
            )
    }

    fun onNotificationTokenChange(value: String) {
        _uiState.value = _uiState.value.copy(notificationToken = value)
    }

    fun signIn() {
        // 粘贴来源常带首尾空白/换行：原值直接拼进 Authorization 头会让请求头非法，
        // Ktor 抛异常后被网络兜底吞成「网络错误」，用户看到的却是「点了没反应」。
        val token = _uiState.value.primaryToken.trim()
        if (token.isBlank()) {
            _events.trySend(AuthEvent.ShowMessage(AuthMessage.PrimaryTokenRequired))
            return
        }
        if (token != _uiState.value.primaryToken) {
            _uiState.value = _uiState.value.copy(primaryToken = token)
        }
        // 已登记 TOTP 第二因子：先挂起登录动作、弹 2FA 挑战，验证通过后再继续。
        if (_uiState.value.totpEnrolled && !_uiState.value.totpChallengeActive) {
            pendingPrimaryToken = token
            _uiState.value = _uiState.value.copy(totpChallengeActive = true, totpCode = "")
            _events.trySend(AuthEvent.ShowMessage(AuthMessage.TotpCodeRequired))
            return
        }
        viewModelScope.launch { doSignInWithPat(token) }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun doSignInWithPat(token: String) {
        _uiState.value = _uiState.value.copy(isSubmitting = true)
        try {
            when (val result = signInWithPat(token)) {
                is AuthResult.Success -> {
                    _events.trySend(AuthEvent.LoginSuccess)
                    _uiState.value = _uiState.value.copy(primaryToken = "")
                }

                is AuthResult.Failure.InvalidToken ->
                    _events.trySend(AuthEvent.ShowMessage(AuthMessage.TokenInvalid))

                is AuthResult.Failure.RateLimited ->
                    _events.trySend(AuthEvent.ShowMessage(AuthMessage.RateLimited))

                is AuthResult.Failure.Network ->
                    _events.trySend(AuthEvent.ShowMessage(AuthMessage.Network(result.cause.toString())))

                is AuthResult.Failure.UnsupportedScope ->
                    _events.trySend(AuthEvent.ShowMessage(AuthMessage.TokenScopeInsufficient))
            }
        } catch (cancellation: CancellationException) {
            // 取消要走 finally 复位，但不能当成失败提示，也不能吞掉取消语义。
            throw cancellation
        } catch (error: Throwable) {
            // 仓储层意外异常（安全存储写入失败、序列化异常等）原会直接冒泡，
            // 而 isSubmitting 的复位写在 when 之后 —— 一旦抛出就再也不会执行，
            // 输入框与按钮同时被置灰，此后再点「登录」毫无反应。
            _events.trySend(AuthEvent.ShowMessage(AuthMessage.Network(error.message ?: error.toString())))
        } finally {
            _uiState.value = _uiState.value.copy(isSubmitting = false)
        }
    }

    /** 2FA 挑战：输入 6 位码。验证通过后继续挂起的登录；失败计入次数限制。 */
    fun submitTotpCode() {
        val code = _uiState.value.totpCode.trim()
        if (code.length != TOTP_CODE_LENGTH) {
            _events.trySend(AuthEvent.ShowMessage(AuthMessage.TotpCodeInvalid))
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isVerifyingTotp = true)
            when (verifyTotp(code)) {
                // 已锁定：保持挑战界面，用户等待锁定窗口结束。
                null -> _events.trySend(AuthEvent.ShowMessage(AuthMessage.TotpLocked))
                false -> _events.trySend(AuthEvent.ShowMessage(AuthMessage.TotpCodeInvalid))
                true -> {
                    val pending = pendingPrimaryToken
                    val scopes = pendingOAuthScopes
                    clearTotpChallenge()
                    pendingPrimaryToken = null
                    pendingOAuthScopes = emptyList()
                    if (pending != null) {
                        doSignInWithPat(pending)
                    } else if (scopes.isNotEmpty() || pendingOAuthAccessToken != null) {
                        completeOAuthSignIn(pendingOAuthAccessToken.orEmpty(), scopes)
                    }
                }
            }
            _uiState.value = _uiState.value.copy(isVerifyingTotp = false)
        }
    }

    private fun clearTotpChallenge() {
        _uiState.value = _uiState.value.copy(totpChallengeActive = false, totpCode = "")
    }

    fun onTotpCodeChange(value: String) {
        if (value.length > TOTP_CODE_LENGTH) return
        _uiState.value = _uiState.value.copy(totpCode = value.filter { it.isDigit() })
    }

    fun cancelTotpChallenge() {
        pendingPrimaryToken = null
        pendingOAuthAccessToken = null
        pendingOAuthScopes = emptyList()
        clearTotpChallenge()
    }

    fun showTotpForm() {
        _uiState.value = _uiState.value.copy(totpFormVisible = true)
    }

    fun dismissTotpForm() {
        _uiState.value = _uiState.value.copy(totpFormVisible = false, totpSecretInput = "")
    }

    fun onTotpSecretChange(value: String) {
        _uiState.value = _uiState.value.copy(totpSecretInput = value)
    }

    /** 登记 TOTP secret：扫码或手动输入后调用；解析失败给出错误提示。 */
    fun enrollTotpSecret() {
        val raw = _uiState.value.totpSecretInput
        if (raw.isBlank()) {
            _events.trySend(AuthEvent.ShowMessage(AuthMessage.TotpSecretRequired))
            return
        }
        viewModelScope.launch {
            if (enrollTotp(raw)) {
                _uiState.value = _uiState.value.copy(totpEnrolled = true, totpFormVisible = false, totpSecretInput = "")
                _events.trySend(AuthEvent.ShowMessage(AuthMessage.TotpSecretEnrolled))
            } else {
                _events.trySend(AuthEvent.ShowMessage(AuthMessage.TotpSecretInvalid))
            }
        }
    }

    /** 扫码结果回填（相册导入二维码解析出的 otpauth:// URI 或裸 secret）。 */
    fun onTotpQrDecoded(raw: String?) {
        if (raw.isNullOrBlank()) {
            _events.trySend(AuthEvent.ShowMessage(AuthMessage.TotpQrNotFound))
            return
        }
        onTotpSecretChange(raw)
        enrollTotpSecret()
    }

    fun removeTotp() {
        viewModelScope.launch {
            clearTotp()
            _uiState.value = _uiState.value.copy(totpEnrolled = false)
            _events.trySend(AuthEvent.ShowMessage(AuthMessage.TotpSecretCleared))
        }
    }

    /**
     * 发起 OAuth Device Flow：请求 user_code 并进入轮询。
     * 注意：方法名不可与构造参数 [startDeviceFlow] 同名，否则递归自调用导致状态卡死。
     */
    fun beginDeviceFlow() {
        if (deviceFlowJob?.isActive == true) return
        deviceFlowJob =
            viewModelScope.launch {
                try {
                    _uiState.value = _uiState.value.copy(deviceFlow = DeviceFlowUiState.Requesting)
                    when (val result = startDeviceFlow()) {
                        is DeviceFlowStartResult.Error -> {
                            // 发起失败基本都是传输层问题（github.com 不可达）：直接把用户
                            // 送回 Token 卡，而不是只丢一句提示让他在页面上自己找。
                            _uiState.value =
                                _uiState.value.copy(
                                    deviceFlow = DeviceFlowUiState.Idle,
                                    suggestTokenLogin = true,
                                )
                            _events.trySend(
                                AuthEvent.ShowMessage(
                                    AuthMessage.DeviceFlowStartFailed(result.message),
                                ),
                            )
                        }

                        is DeviceFlowStartResult.Success -> {
                            val challenge = result.challenge
                            _uiState.value =
                                _uiState.value.copy(
                                    deviceFlow =
                                        DeviceFlowUiState.AwaitingAuthorization(
                                            userCode = challenge.userCode,
                                            verificationUri = challenge.verificationUri,
                                            expiresAtMillis =
                                                System.currentTimeMillis() + challenge.expiresInMillis,
                                        ),
                                )
                            runPollLoop(challenge)
                        }
                    }
                } finally {
                    // 无论成功、失败还是取消都要释放引用：否则一次超时把状态留在 Requesting、
                    // job 仍 isActive，后续每次点击都会被开头的 isActive 判断拦掉，只能重启应用。
                    deviceFlowJob = null
                }
            }
    }

    /** 取消 Device Flow（轮询停止，界面复位）。 */
    fun cancelDeviceFlow() {
        deviceFlowJob?.cancel()
        deviceFlowJob = null
        _uiState.value = _uiState.value.copy(deviceFlow = DeviceFlowUiState.Idle)
    }

    /**
     * 轮询主循环：按 GitHub 建议间隔请求令牌端点。
     * - Pending：静默继续；SlowDown：间隔 +5 秒。
     * - 单次网络错误不中断（直连 github.com 不稳），连续超限才中止。
     * - deadline 由 device_code 的 expires_in 决定，到期置 Expired。
     */
    private suspend fun runPollLoop(challenge: DeviceCodeChallenge) {
        var interval = challenge.intervalSeconds.coerceAtLeast(MIN_INTERVAL_SECONDS)
        var consecutiveErrors = 0
        val deadline = System.currentTimeMillis() + challenge.expiresInMillis
        while (System.currentTimeMillis() < deadline && coroutineContext.isActive) {
            delay(interval * MILLIS_PER_SECOND)
            when (val result = pollDeviceToken(challenge.deviceCode)) {
                is DeviceFlowPollResult.Authorized -> {
                    completeOAuthSignIn(result.accessToken, result.scopes)
                    return
                }

                DeviceFlowPollResult.Pending -> consecutiveErrors = 0
                DeviceFlowPollResult.SlowDown -> {
                    interval += SLOW_DOWN_EXTRA_SECONDS
                    consecutiveErrors = 0
                }

                DeviceFlowPollResult.Expired -> {
                    _uiState.value = _uiState.value.copy(deviceFlow = DeviceFlowUiState.Expired)
                    _events.trySend(AuthEvent.ShowMessage(AuthMessage.DeviceCodeExpired))
                    return
                }

                DeviceFlowPollResult.Denied -> {
                    _uiState.value = _uiState.value.copy(deviceFlow = DeviceFlowUiState.Denied)
                    _events.trySend(AuthEvent.ShowMessage(AuthMessage.DeviceFlowDenied))
                    return
                }

                is DeviceFlowPollResult.NetworkError -> {
                    consecutiveErrors++
                    if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
                        // 轮询连续失败同样是"网络走不通"，一并引导去 Token 卡。
                        _uiState.value =
                            _uiState.value.copy(
                                deviceFlow = DeviceFlowUiState.Idle,
                                suggestTokenLogin = true,
                            )
                        _events.trySend(
                            AuthEvent.ShowMessage(
                                AuthMessage.DeviceFlowAborted(result.message),
                            ),
                        )
                        return
                    }
                }
            }
        }
        _uiState.value = _uiState.value.copy(deviceFlow = DeviceFlowUiState.Expired)
        _events.trySend(AuthEvent.ShowMessage(AuthMessage.DeviceCodeExpired))
    }

    /** 拿到 access_token 后复用 OAuth 登录管线（/user 校验 + 安全存储 + 状态发布）。 */
    private suspend fun completeOAuthSignIn(
        accessToken: String,
        scopes: List<String> = emptyList(),
    ) {
        // OAuth 完成端同样过 2FA 挑战：挂起 token，验证通过后继续入库。
        if (_uiState.value.totpEnrolled && !_uiState.value.totpChallengeActive) {
            pendingOAuthAccessToken = accessToken
            pendingOAuthScopes = scopes
            _uiState.value = _uiState.value.copy(deviceFlow = DeviceFlowUiState.Idle, totpChallengeActive = true, totpCode = "")
            _events.trySend(AuthEvent.ShowMessage(AuthMessage.TotpCodeRequired))
            return
        }
        when (val result = signInWithOAuth(accessToken, scopes)) {
            is AuthResult.Success -> {
                _uiState.value = _uiState.value.copy(deviceFlow = DeviceFlowUiState.Idle)
                _events.trySend(AuthEvent.LoginSuccess)
            }

            is AuthResult.Failure.InvalidToken ->
                deviceFlowFailure(AuthMessage.OAuthTokenInvalid)

            is AuthResult.Failure.RateLimited ->
                deviceFlowFailure(AuthMessage.RateLimited)

            is AuthResult.Failure.Network ->
                deviceFlowFailure(AuthMessage.Network(result.cause.toString()))

            is AuthResult.Failure.UnsupportedScope ->
                deviceFlowFailure(AuthMessage.OAuthScopeInsufficient)
        }
    }

    private fun deviceFlowFailure(reason: AuthMessage) {
        _uiState.value = _uiState.value.copy(deviceFlow = DeviceFlowUiState.Idle)
        _events.trySend(AuthEvent.ShowMessage(AuthMessage.LoginFailed(reason)))
    }

    fun bindNotification() {
        val token = _uiState.value.notificationToken
        if (token.isBlank()) {
            _events.trySend(AuthEvent.ShowMessage(AuthMessage.NotificationTokenRequired))
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBindingNotification = true)
            when (val result = bindNotificationToken(token)) {
                is AuthResult.Success -> {
                    _events.trySend(AuthEvent.NotificationBound)
                    _uiState.value = _uiState.value.copy(notificationToken = "")
                }

                is AuthResult.Failure.InvalidToken ->
                    _events.trySend(AuthEvent.ShowMessage(AuthMessage.NotificationTokenInvalid))

                is AuthResult.Failure.RateLimited ->
                    _events.trySend(AuthEvent.ShowMessage(AuthMessage.RateLimited))

                is AuthResult.Failure.Network ->
                    _events.trySend(AuthEvent.ShowMessage(AuthMessage.Network(result.cause.toString())))

                is AuthResult.Failure.UnsupportedScope ->
                    _events.trySend(AuthEvent.ShowMessage(AuthMessage.TokenScopeInsufficient))
            }
            _uiState.value = _uiState.value.copy(isBindingNotification = false)
        }
    }

    fun signOut(channel: TokenChannel? = null) {
        viewModelScope.launch { signOut(channel) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val MILLIS_PER_SECOND = 1000L
        const val MIN_INTERVAL_SECONDS = 2
        const val SLOW_DOWN_EXTRA_SECONDS = 5
        const val MAX_CONSECUTIVE_ERRORS = 3
        const val TOTP_CODE_LENGTH = 6
    }
}
