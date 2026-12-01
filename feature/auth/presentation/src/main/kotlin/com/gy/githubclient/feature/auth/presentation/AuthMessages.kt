/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/** 登录页一次性消息的语义分类：ViewModel 只发类型，文案由 UI 层映射到资源。 */
sealed interface AuthMessage {
    data object PrimaryTokenRequired : AuthMessage

    data object TokenInvalid : AuthMessage

    data object RateLimited : AuthMessage

    data class Network(
        val cause: String,
    ) : AuthMessage

    data object TokenScopeInsufficient : AuthMessage

    data object NotificationTokenRequired : AuthMessage

    data object NotificationTokenInvalid : AuthMessage

    data object DeviceCodeExpired : AuthMessage

    data object DeviceFlowDenied : AuthMessage

    data class DeviceFlowStartFailed(
        val rawError: String,
    ) : AuthMessage

    data class DeviceFlowAborted(
        val rawError: String,
    ) : AuthMessage

    data object OAuthTokenInvalid : AuthMessage

    data object OAuthScopeInsufficient : AuthMessage

    data class LoginFailed(
        val reason: AuthMessage,
    ) : AuthMessage

    data object NotificationBound : AuthMessage

    data object TotpCodeRequired : AuthMessage

    data object TotpCodeInvalid : AuthMessage

    data object TotpLocked : AuthMessage

    data object TotpSecretRequired : AuthMessage

    data object TotpSecretInvalid : AuthMessage

    data object TotpSecretEnrolled : AuthMessage

    data object TotpSecretCleared : AuthMessage

    data object TotpQrNotFound : AuthMessage
}

/** Device Flow 网络异常的语义分类（顶层便于单测）。 */
enum class DeviceFlowNetworkKind {
    TIMEOUT,
    DNS,
    CONNECTION_RESET,
}

/**
 * 把底层网络异常的英文原文归类成语义枚举；未识别的错误返回 null（原文透传）。
 *
 * 国内直连 github.com 常见失败形态：Socket timeout / 连接重置 / DNS 解析失败；
 * Device Flow 端点无法走文件镜像加速，只能引导用户切换网络或开代理。
 */
internal fun classifyDeviceFlowError(raw: String): DeviceFlowNetworkKind? {
    val lower = raw.lowercase()
    return when {
        "timeout" in lower -> DeviceFlowNetworkKind.TIMEOUT

        listOf("unable to resolve", "unknownhost", "no address").any { it in lower } ->
            DeviceFlowNetworkKind.DNS

        listOf(
            "reset",
            "failed to connect",
            "unexpected end",
            "connection closed",
            "econnreset",
            "broken pipe",
        ).any { it in lower } -> DeviceFlowNetworkKind.CONNECTION_RESET

        else -> null
    }
}

/** 语义消息 → 用户可读文案（Compose 上下文内取资源）。 */
@Composable
fun AuthMessage.asText(): String =
    when (this) {
        AuthMessage.PrimaryTokenRequired -> stringResource(R.string.auth_error_primary_token_required)
        AuthMessage.TokenInvalid -> stringResource(R.string.auth_error_token_invalid)
        AuthMessage.RateLimited -> stringResource(R.string.auth_error_rate_limited)
        is AuthMessage.Network -> stringResource(R.string.auth_error_network, cause)
        AuthMessage.TokenScopeInsufficient -> stringResource(R.string.auth_error_scope_insufficient)
        AuthMessage.NotificationTokenRequired, AuthMessage.NotificationTokenInvalid,
        AuthMessage.OAuthTokenInvalid, AuthMessage.OAuthScopeInsufficient,
        -> tokenText()
        AuthMessage.DeviceCodeExpired -> stringResource(R.string.auth_df_code_expired)
        AuthMessage.DeviceFlowDenied -> stringResource(R.string.auth_df_denied)
        is AuthMessage.DeviceFlowStartFailed, is AuthMessage.DeviceFlowAborted -> deviceFlowText()
        is AuthMessage.LoginFailed -> stringResource(R.string.auth_login_failed, reason.asText())
        AuthMessage.NotificationBound -> stringResource(R.string.login_notification_bound)
        // 其余均为 TOTP 族消息（主 when 已显式枚举全部非 TOTP 分支）。
        else -> totpText()
    }

/** TOTP 语义消息 → 文案；拆出以控主 when 复杂度（detekt ≤15）。 */
@Composable
private fun AuthMessage.totpText(): String =
    when (this) {
        AuthMessage.TotpCodeRequired -> stringResource(R.string.auth_totp_code_required)
        AuthMessage.TotpCodeInvalid -> stringResource(R.string.auth_totp_code_invalid)
        AuthMessage.TotpLocked -> stringResource(R.string.auth_totp_locked)
        AuthMessage.TotpSecretRequired -> stringResource(R.string.auth_totp_secret_required)
        AuthMessage.TotpSecretInvalid -> stringResource(R.string.auth_totp_secret_invalid)
        AuthMessage.TotpSecretEnrolled -> stringResource(R.string.auth_totp_secret_enrolled)
        AuthMessage.TotpSecretCleared -> stringResource(R.string.auth_totp_secret_cleared)
        AuthMessage.TotpQrNotFound -> stringResource(R.string.auth_totp_qr_not_found)
        else -> ""
    }

/** 底层网络异常原文 → 中文指引；未识别的错误原样透传。 */
@Composable
private fun AuthMessage.tokenText(): String =
    when (this) {
        AuthMessage.NotificationTokenRequired -> stringResource(R.string.auth_error_notif_token_required)
        AuthMessage.NotificationTokenInvalid -> stringResource(R.string.auth_error_notif_token_invalid)
        AuthMessage.OAuthTokenInvalid -> stringResource(R.string.auth_oauth_token_invalid)
        AuthMessage.OAuthScopeInsufficient -> stringResource(R.string.auth_oauth_scope_insufficient)
        else -> ""
    }

@Composable
private fun AuthMessage.deviceFlowText(): String =
    when (this) {
        is AuthMessage.DeviceFlowStartFailed -> authDeviceFlowDetailText(R.string.auth_df_start_failed, rawError)
        is AuthMessage.DeviceFlowAborted -> authDeviceFlowDetailText(R.string.auth_df_aborted, rawError)
        else -> ""
    }

@Composable
private fun authDeviceFlowDetailText(resId: Int, raw: String): String =
    stringResource(resId, deviceFlowNetworkDetail(raw))

@Composable
private fun deviceFlowNetworkDetail(raw: String): String =
    when (classifyDeviceFlowError(raw)) {
        DeviceFlowNetworkKind.TIMEOUT -> stringResource(R.string.auth_df_timeout)
        DeviceFlowNetworkKind.DNS -> stringResource(R.string.auth_df_dns)
        DeviceFlowNetworkKind.CONNECTION_RESET -> stringResource(R.string.auth_df_reset)
        null -> raw
    }
