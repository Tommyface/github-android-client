/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.auth.domain.model.AuthState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel

/**
 * 登录路由。
 *
 * 卡片顺序即优先级：**Token 登录排第一**（Token 走 `api.github.com`，国内通常可达），
 * Device Flow 排第二（端点固定在 `github.com`，国内常被阻断）。
 *
 * 这个顺序是 v0.19.3 按真机反馈调整的：原来 Device Flow 是第一张卡且标题写"GitHub 账号登录"，
 * 用户点了它就一直停在「正在获取授权码」——可达的通道被放在第二屏，不可达的通道占着首屏。
 * 把能用的入口放第一位，比给不能用的入口继续加进度条更有用。
 */
@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    viewModel: AuthViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<AuthMessage?>(null) }
    val scrollState = rememberScrollState()
    val tokenFocus = remember { FocusRequester() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 相册导入二维码：系统 Photo Picker（无需相机权限），选图后走 ZXing 纯解码。
    val qrImagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                // 解码放 IO 线程：大图 Bitmap 解码不应阻塞主线程。
                scope.launch(Dispatchers.IO) {
                    val decoded = QrImageDecoder.decode(context, uri)
                    withContext(Dispatchers.Main) { viewModel.onTotpQrDecoded(decoded) }
                }
            }
        }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                AuthEvent.LoginSuccess -> onLoginSuccess()
                is AuthEvent.ShowMessage -> message = event.message
                AuthEvent.NotificationBound -> message = AuthMessage.NotificationBound
            }
        }
    }

    // Device Flow 因传输层问题发起失败或轮询中止时，把用户送回 Token 卡：
    // 滚回顶部（Token 卡是第一张）+ 聚焦输入框，键盘直接弹出，用户只需粘贴。
    // 只弹一条错误提示、让用户自己在三张卡之间找出口，是上一版最招人烦的地方。
    LaunchedEffect(uiState.suggestTokenLogin) {
        if (uiState.suggestTokenLogin) {
            scrollState.animateScrollTo(0)
            tokenFocus.requestFocus()
        }
    }

    if (authState is AuthState.SignedIn) {
        LaunchedEffect(authState) { onLoginSuccess() }
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 三张卡片（Token / Device Flow / 通知通道）在多数手机上超过一屏：
                // 原实现没有滚动容器，底部卡片和「绑定通知通道」会被直接裁掉——功能因此不可达。
                // 加 verticalScroll 后高度仍由 fillMaxSize 定，内容不足一屏时 Arrangement.Center 照旧生效。
                .verticalScroll(scrollState)
                .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "GitHub Client",
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = stringResource(R.string.login_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalFrostColors.current.textTertiary,
        )

        // 错误提示提到页面级：Token 校验失败、通知通道绑定失败、Device Flow 中止都会走到这里。
        // 原先它挂在 Token 卡片内部，导致"通知通道 Token 无效"也显示在 Token 卡里，指向错误。
        // 2FA 挑战：TOTP 已登记时登录被挂起，弹 6 位码输入。
        if (uiState.totpChallengeActive) {
            TotpChallengeDialog(
                code = uiState.totpCode,
                isVerifying = uiState.isVerifyingTotp,
                onCodeChange = viewModel::onTotpCodeChange,
                onSubmit = viewModel::submitTotpCode,
                onCancel = viewModel::cancelTotpChallenge,
            )
        }

        if (message != null) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = message?.asText().orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = LocalFrostColors.current.danger,
                // 错误信息是**状态更新**：必须主动朗读，否则弱视用户完全感知不到失败。
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        Spacer(Modifier.height(32.dp))

        FrostCard {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.login_token_card_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.login_token_card_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalFrostColors.current.textTertiary,
                )
                Spacer(Modifier.height(8.dp))
                val tokenFieldDesc = stringResource(R.string.login_token_field_desc)
                OutlinedTextField(
                    value = uiState.primaryToken,
                    onValueChange = viewModel::onPrimaryTokenChange,
                    label = { Text("github_pat_...") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            // 读屏时说明这是什么凭证、粘在哪里（label 只是占位示例）。
                            .semantics { contentDescription = tokenFieldDesc }
                            .focusRequester(tokenFocus),
                    enabled = !uiState.isSubmitting,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        message = null
                        viewModel.signIn()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !uiState.isSubmitting,
                ) {
                    if (uiState.isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.height(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(R.string.login_sign_in))
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        OAuthDeviceFlowCard(
            deviceFlow = uiState.deviceFlow,
            onStart = {
                message = null
                viewModel.beginDeviceFlow()
            },
            onCancel = viewModel::cancelDeviceFlow,
        )

        Spacer(Modifier.height(16.dp))

        TotpCard(
            uiState = uiState,
            onShowForm = viewModel::showTotpForm,
            onDismissForm = viewModel::dismissTotpForm,
            onSecretChange = viewModel::onTotpSecretChange,
            onEnroll = viewModel::enrollTotpSecret,
            onRemove = viewModel::removeTotp,
            onPickImage = { qrImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        )

        Spacer(Modifier.height(16.dp))

        FrostCard {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.login_notif_card_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.login_notif_card_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalFrostColors.current.textTertiary,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = uiState.notificationToken,
                    onValueChange = viewModel::onNotificationTokenChange,
                    label = { Text("ghp_...") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !uiState.isBindingNotification,
                )
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = {
                            message = null
                            viewModel.bindNotification()
                        },
                    ) {
                        Text(stringResource(R.string.login_bind_notification))
                    }
                }
            }
        }
    }
}

/** OAuth Device Flow 卡片：发起 → 展示 8 位授权码 → 等待浏览器授权 → 自动完成登录。 */
@Composable
internal fun OAuthDeviceFlowCard(
    deviceFlow: DeviceFlowUiState,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    FrostCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.login_df_card_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.login_df_card_hint),
                style = MaterialTheme.typography.bodySmall,
                color = LocalFrostColors.current.textTertiary,
            )
            Spacer(Modifier.height(12.dp))

            when (deviceFlow) {
                DeviceFlowUiState.Idle -> {
                    Button(
                        onClick = onStart,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.login_df_start))
                    }
                }

                DeviceFlowUiState.Requesting -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.height(20.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                stringResource(R.string.login_df_requesting),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        // 之前这里只有一个转圈：失败前最长要等 96 秒，期间既没有进度也没有出口，
                        // 观感就是"卡死"。现在把预算（约 26 秒）与退路（取消 / 改用 Token）写在界面上。
                        Text(
                            text = stringResource(R.string.login_df_requesting_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalFrostColors.current.textTertiary,
                        )
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) }
                    }
                }

                is DeviceFlowUiState.AwaitingAuthorization -> {
                    var remainingSeconds by remember(deviceFlow) {
                        mutableLongStateOf(
                            ((deviceFlow.expiresAtMillis - System.currentTimeMillis()) / 1000L)
                                .coerceAtLeast(0L),
                        )
                    }
                    LaunchedEffect(deviceFlow) {
                        while (remainingSeconds > 0L) {
                            kotlinx.coroutines.delay(1000L)
                            remainingSeconds =
                                ((deviceFlow.expiresAtMillis - System.currentTimeMillis()) / 1000L)
                                    .coerceAtLeast(0L)
                        }
                    }

                    Text(
                        text = stringResource(R.string.login_df_step1),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = deviceFlow.verificationUri,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        color = LocalFrostColors.current.primaryInk,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.login_df_step2),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = deviceFlow.userCode,
                        style = MaterialTheme.typography.headlineLarge,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 6.sp,
                        color = LocalFrostColors.current.textPrimary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(deviceFlow.userCode)) },
                        ) {
                            Text(stringResource(R.string.login_df_copy))
                        }
                        OutlinedButton(
                            onClick = { uriHandler.openUri(deviceFlow.verificationUri) },
                        ) {
                            Text(stringResource(R.string.login_df_open))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.height(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text =
                                if (remainingSeconds > 0L) {
                                    stringResource(
                                        R.string.login_df_awaiting,
                                        (remainingSeconds / 60).toInt(),
                                        (remainingSeconds % 60).toInt(),
                                    )
                                } else {
                                    stringResource(R.string.login_df_expired_short)
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalFrostColors.current.textTertiary,
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) }
                    }
                }

                DeviceFlowUiState.Expired -> {
                    Text(
                        text = stringResource(R.string.login_df_expired),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalFrostColors.current.danger,
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.login_restart))
                    }
                }

                DeviceFlowUiState.Denied -> {
                    Text(
                        text = stringResource(R.string.login_df_denied),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalFrostColors.current.danger,
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.login_restart))
                    }
                }
            }
        }
    }
}

/** TOTP 第二因子卡片：登记（扫码 / 手动输入）与解除登记。 */
@Composable
@Suppress("LongParameterList") // Composable 事件回调按既有组件先例保留平铺签名
private fun TotpCard(
    uiState: AuthUiState,
    onShowForm: () -> Unit,
    onDismissForm: () -> Unit,
    onSecretChange: (String) -> Unit,
    onEnroll: () -> Unit,
    onRemove: () -> Unit,
    onPickImage: () -> Unit,
) {
    FrostCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.login_totp_card_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.login_totp_card_hint),
                style = MaterialTheme.typography.bodySmall,
                color = LocalFrostColors.current.textTertiary,
            )
            Spacer(Modifier.height(8.dp))

            if (!uiState.totpEnrolled && !uiState.totpFormVisible) {
                Button(onClick = onShowForm, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.login_totp_setup))
                }
            }

            if (uiState.totpFormVisible) {
                val secretFieldDesc = stringResource(R.string.login_totp_secret_field_desc)
                OutlinedTextField(
                    value = uiState.totpSecretInput,
                    onValueChange = onSecretChange,
                    label = { Text(stringResource(R.string.login_totp_secret_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = secretFieldDesc },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.login_totp_qr_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalFrostColors.current.textTertiary,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPickImage) {
                        Text(stringResource(R.string.login_totp_pick_qr))
                    }
                    TextButton(onClick = onDismissForm) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = onEnroll, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.login_totp_enroll))
                }
            }

            if (uiState.totpEnrolled) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.login_totp_enabled),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalFrostColors.current.primaryInk,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.login_totp_remove))
                    }
                }
            }
        }
    }
}

/** 登录时的 2FA 挑战对话框：6 位码输入（自动填充友好，otp-type）。 */
@Composable
private fun TotpChallengeDialog(
    code: String,
    isVerifying: Boolean,
    onCodeChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    val codeFieldDesc = stringResource(R.string.login_totp_code_field_desc)
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.login_totp_challenge_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.login_totp_challenge_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalFrostColors.current.textTertiary,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = onCodeChange,
                    label = { Text(stringResource(R.string.login_totp_code_label)) },
                    singleLine = true,
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                        ),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .semantics {
                                contentDescription = codeFieldDesc
                                // 自动填充：Compose 1.7（BOM 2024.12.01）的 ContentType/
                                // contentType 语义属性仍是 internal（1.8 起公开），无法直接
                                // 声明 otp-type；先用纯数字键盘 + 明确的 contentDescription
                                // 保持自动填充友好，升级 BOM 后改回 ContentType.SmsOtpCode。
                            },
                    enabled = !isVerifying,
                )
            }
        },
        confirmButton = {
            Button(onClick = onSubmit, enabled = code.length == TOTP_CODE_LENGTH && !isVerifying) {
                if (isVerifying) {
                    CircularProgressIndicator(modifier = Modifier.height(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.login_totp_challenge_verify))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

private const val TOTP_CODE_LENGTH = 6
