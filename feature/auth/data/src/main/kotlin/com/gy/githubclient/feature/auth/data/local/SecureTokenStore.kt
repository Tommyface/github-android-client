/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.gy.githubclient.feature.auth.data.AccountRecord
import com.gy.githubclient.feature.auth.data.AccountStorage
import com.gy.githubclient.feature.auth.data.LegacyTokenMigratable
import com.gy.githubclient.feature.auth.domain.model.AuthMethod
import com.gy.githubclient.feature.auth.domain.model.TokenChannel
import com.gy.githubclient.feature.auth.domain.totp.TotpAttemptState
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * 基于 EncryptedSharedPreferences 的 token 安全存储。
 * 主通道与通知通道分字段存放，token 明文永不进入 domain 模型或日志。
 */
class SecureTokenStore(
    context: Context,
) : AccountStorage,
    LegacyTokenMigratable {
    private val masterKey: MasterKey =
        MasterKey
            .Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

    private val prefs: SharedPreferences =
        EncryptedSharedPreferences.create(
            context,
            PREF_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )

    fun getToken(channel: TokenChannel): String? =
        prefs.getString(keyFor(channel), null)?.takeIf { it.isNotEmpty() }

    fun saveToken(
        channel: TokenChannel,
        token: String,
    ) {
        prefs.edit().putString(keyFor(channel), token).apply()
    }

    fun clearToken(channel: TokenChannel) {
        prefs.edit().remove(keyFor(channel)).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    fun getAuthMethod(): AuthMethod? =
        prefs.getString(KEY_AUTH_METHOD, null)?.let { runCatching { AuthMethod.valueOf(it) }.getOrNull() }

    fun setAuthMethod(method: AuthMethod) {
        prefs.edit().putString(KEY_AUTH_METHOD, method.name).apply()
    }

    /**
     * TOTP 第二因子：secret 以标准 Base32 存入加密偏好（同 token 走 Keystore 主密钥加密），
     * 失败计数与锁定时间一并存储以支撑登录时 2FA 挑战的次数限制。
     */
    fun getTotpSecret(): String? = prefs.getString(KEY_TOTP_SECRET, null)?.takeIf { it.isNotEmpty() }

    fun saveTotpSecret(base32: String) {
        prefs.edit().putString(KEY_TOTP_SECRET, base32).apply()
    }

    fun clearTotpSecret() {
        prefs.edit().remove(KEY_TOTP_SECRET).apply()
    }

    fun getTotpAttemptState(): TotpAttemptState =
        TotpAttemptState(
            consecutiveFailures = prefs.getInt(KEY_TOTP_FAILURES, 0),
            lockedUntilMillis = prefs.getLong(KEY_TOTP_LOCKED_UNTIL, 0L),
        )

    fun saveTotpAttemptState(state: TotpAttemptState) {
        prefs
            .edit()
            .putInt(KEY_TOTP_FAILURES, state.consecutiveFailures)
            .putLong(KEY_TOTP_LOCKED_UNTIL, state.lockedUntilMillis)
            .apply()
    }

    /** OAuth 实际授予的 scope（空格分隔原文），PAT 登录不保存。 */
    fun getScopes(): List<String> =
        prefs
            .getString(KEY_SCOPES, null)
            ?.split(' ')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

    fun saveScopes(scopes: List<String>) {
        prefs.edit().putString(KEY_SCOPES, scopes.joinToString(" ")).apply()
    }

    private fun keyFor(channel: TokenChannel): String =
        when (channel) {
            TokenChannel.PRIMARY -> KEY_PRIMARY_TOKEN
            TokenChannel.NOTIFICATION -> KEY_NOTIFICATION_TOKEN
        }

    // ── 多账号存储（AccountStorage）：账号列表整体以 JSON 存入同一加密偏好文件，
    //    token 依旧受 Keystore 主密钥加密，明文不落任何非加密位置。

    private val accountJson = Json { ignoreUnknownKeys = true }

    override fun loadAccounts(): List<AccountRecord> =
        prefs
            .getString(KEY_ACCOUNTS_JSON, null)
            ?.takeIf { it.isNotEmpty() }
            ?.let { raw ->
                runCatching { accountJson.decodeFromString<List<AccountRecord>>(raw) }.getOrNull()
            }.orEmpty()

    override fun saveAccounts(records: List<AccountRecord>) {
        prefs
            .edit()
            .putString(
                KEY_ACCOUNTS_JSON,
                accountJson.encodeToString(ListSerializer(AccountRecord.serializer()), records),
            ).apply()
    }

    override fun loadActiveLogin(): String? =
        prefs.getString(KEY_ACTIVE_LOGIN, null)?.takeIf { it.isNotEmpty() }

    override fun saveActiveLogin(login: String?) {
        prefs.edit().putString(KEY_ACTIVE_LOGIN, login).apply()
    }

    override fun migrateLegacyPrimaryToken(): AccountRecord? {
        val legacyToken = getToken(TokenChannel.PRIMARY) ?: return null
        val method = getAuthMethod()
        val scopes = getScopes()
        val record =
            AccountRecord(
                login = LEGACY_UNKNOWN_LOGIN,
                displayName = null,
                avatarUrl = null,
                htmlUrl = "",
                primaryToken = legacyToken,
                notificationToken = getToken(TokenChannel.NOTIFICATION),
                method = method,
                scopes = scopes,
            )
        // 迁移后清除旧键，避免同一 token 双份存放。
        clearToken(TokenChannel.PRIMARY)
        clearToken(TokenChannel.NOTIFICATION)
        clearAllLegacyMeta()
        return record
    }

    /** 清除旧版单账号元数据（method/scopes），迁移到账号记录后调用。 */
    private fun clearAllLegacyMeta() {
        prefs
            .edit()
            .remove(KEY_AUTH_METHOD)
            .remove(KEY_SCOPES)
            .apply()
    }

    private companion object {
        const val PREF_NAME = "auth_secure_prefs"
        const val KEY_PRIMARY_TOKEN = "primary_token"
        const val KEY_NOTIFICATION_TOKEN = "notification_token"
        const val KEY_AUTH_METHOD = "auth_method"
        const val KEY_SCOPES = "oauth_scopes"
        const val KEY_TOTP_SECRET = "totp_secret"
        const val KEY_TOTP_FAILURES = "totp_failures"
        const val KEY_TOTP_LOCKED_UNTIL = "totp_locked_until"
        const val KEY_ACCOUNTS_JSON = "accounts_json"
        const val KEY_ACTIVE_LOGIN = "active_login"

        /** 迁移占位 login：恢复会话拿到真实用户后回填。 */
        const val LEGACY_UNKNOWN_LOGIN = "@legacy"
    }
}
