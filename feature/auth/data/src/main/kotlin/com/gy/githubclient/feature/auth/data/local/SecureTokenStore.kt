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
import com.gy.githubclient.platform.diagnostics.CrashRecorder
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 基于 EncryptedSharedPreferences 的 token 安全存储。
 * 主通道与通知通道分字段存放，token 明文永不进入 domain 模型或日志。
 *
 * 崩溃兜底（v0.19.6 启动闪退修复）：
 * EncryptedSharedPreferences 依赖 Keystore 主密钥做 AEAD 校验。设备换机恢复 /
 * 系统重置 Keystore / 厂商 ROM 差异都会让旧密文无法通过 GCM 校验（AEADBadTagException），
 * 此时任何一次 `prefs` 读写在主线程抛异常 = 启动即崩（本类在 Koin 首次解析时构造）。
 * 取舍：**可用性优先于旧 token**——解密失败一律清空存储、按未登录空态处理并经
 * [CrashRecorder] 留痕；旧 token 丢失的代价只是重新登录一次，而崩溃会让应用完全不可用。
 */
class SecureTokenStore(
    context: Context,
) : AccountStorage,
    LegacyTokenMigratable {
    // Robolectric 的 Application.getApplicationContext() 返回 null，做非空兜底。
    private val appContext: Context = context.applicationContext ?: context

    /** 已在本进程内留痕过一次（避免同一种损坏刷屏写崩溃文件）。先于 prefs 初始化。 */
    private val reportedCorruption = AtomicBoolean(false)

    private val prefs: SharedPreferences = createPrefsResilient()

    /**
     * 三级兜底：
     * 1. 正常打开加密 prefs；
     * 2. 失败（Keystore/密文损坏）→ CrashRecorder 留痕 + 删除损坏文件重建 → 再试一次；
     * 3. 仍失败（极端：Keystore 服务本身异常）→ 内存 prefs 空态，本进程可运行、
     *    不落任何明文 token，重启后重走兜底链。
     */
    private fun createPrefsResilient(): SharedPreferences =
        runCatching { openEncryptedPrefs() }
            .recoverCatching { failure ->
                reportCorruption("create", failure)
                deletePrefsFile()
                openEncryptedPrefs()
            }.getOrElse { failure ->
                reportCorruption("create-retry", failure)
                InMemorySharedPreferences()
            }

    private fun openEncryptedPrefs(): SharedPreferences {
        val masterKey =
            MasterKey
                .Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
        return EncryptedSharedPreferences.create(
            appContext,
            PREF_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private fun deletePrefsFile() {
        runCatching {
            if (!appContext.deleteSharedPreferences(PREF_NAME)) {
                File(appContext.filesDir.parentFile, "shared_prefs/$PREF_NAME.xml").delete()
            }
        }
    }

    /**
     * 单键读兜底：加密值在创建成功后仍可能因个别密文损坏在 get 时抛 AEAD 异常，
     * 统一转成空态并清空整个文件（文件级损坏无法只救单键）。
     */
    private fun <T> readOrEmptyState(
        tag: String,
        default: T,
        read: () -> T,
    ): T =
        runCatching(read).getOrElse { failure ->
            reportCorruption(tag, failure)
            clearAll()
            default
        }

    private fun reportCorruption(
        tag: String,
        failure: Throwable,
    ) {
        if (!reportedCorruption.compareAndSet(false, true)) return
        CrashRecorder.record(
            appContext,
            CrashRecorder.CrashRecord(
                timeMillis = System.currentTimeMillis(),
                threadName = Thread.currentThread().name,
                exception = failure::class.java.name,
                message = "secure-token-store corrupt → reset to signed-out empty state ($tag)",
                stackTrace = failure.stackTraceToString(),
            ),
        )
    }

    fun getToken(channel: TokenChannel): String? =
        readOrEmptyState("get-${keyFor(channel)}", null) {
            prefs.getString(keyFor(channel), null)?.takeIf { it.isNotEmpty() }
        }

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
        readOrEmptyState("get-auth-method", null) {
            prefs.getString(KEY_AUTH_METHOD, null)?.let { runCatching { AuthMethod.valueOf(it) }.getOrNull() }
        }

    fun setAuthMethod(method: AuthMethod) {
        prefs.edit().putString(KEY_AUTH_METHOD, method.name).apply()
    }

    /**
     * TOTP 第二因子：secret 以标准 Base32 存入加密偏好（同 token 走 Keystore 主密钥加密），
     * 失败计数与锁定时间一并存储以支撑登录时 2FA 挑战的次数限制。
     */
    fun getTotpSecret(): String? =
        readOrEmptyState("get-totp-secret", null) {
            prefs.getString(KEY_TOTP_SECRET, null)?.takeIf { it.isNotEmpty() }
        }

    fun saveTotpSecret(base32: String) {
        prefs.edit().putString(KEY_TOTP_SECRET, base32).apply()
    }

    fun clearTotpSecret() {
        prefs.edit().remove(KEY_TOTP_SECRET).apply()
    }

    fun getTotpAttemptState(): TotpAttemptState =
        readOrEmptyState("get-totp-state", TotpAttemptState()) {
            TotpAttemptState(
                consecutiveFailures = prefs.getInt(KEY_TOTP_FAILURES, 0),
                lockedUntilMillis = prefs.getLong(KEY_TOTP_LOCKED_UNTIL, 0L),
            )
        }

    fun saveTotpAttemptState(state: TotpAttemptState) {
        prefs
            .edit()
            .putInt(KEY_TOTP_FAILURES, state.consecutiveFailures)
            .putLong(KEY_TOTP_LOCKED_UNTIL, state.lockedUntilMillis)
            .apply()
    }

    /** OAuth 实际授予的 scope（空格分隔原文），PAT 登录不保存。 */
    fun getScopes(): List<String> =
        readOrEmptyState("get-scopes", emptyList()) {
            prefs
                .getString(KEY_SCOPES, null)
                ?.split(' ')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
        }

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
        readOrEmptyState("load-accounts", emptyList()) {
            prefs
                .getString(KEY_ACCOUNTS_JSON, null)
                ?.takeIf { it.isNotEmpty() }
                ?.let { raw ->
                    runCatching { accountJson.decodeFromString<List<AccountRecord>>(raw) }.getOrNull()
                }.orEmpty()
        }

    override fun saveAccounts(records: List<AccountRecord>) {
        prefs
            .edit()
            .putString(
                KEY_ACCOUNTS_JSON,
                accountJson.encodeToString(ListSerializer(AccountRecord.serializer()), records),
            ).apply()
    }

    override fun loadActiveLogin(): String? =
        readOrEmptyState("load-active-login", null) {
            prefs.getString(KEY_ACTIVE_LOGIN, null)?.takeIf { it.isNotEmpty() }
        }

    override fun saveActiveLogin(login: String?) {
        prefs.edit().putString(KEY_ACTIVE_LOGIN, login).apply()
    }

    /**
     * 旧版单 token 迁移兜底：迁移链路里任何解密失败都被上层读兜底转成空态，
     * 迁移"读不到旧 token"只会得到空账号列表（未登录），绝不抛异常阻断启动。
     */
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

/**
 * 终极兜底用的内存 SharedPreferences：接口行为覆盖本类实际用到的子集，
 * 数据不落盘——进程内可正常读写（登录新 token），重启即回未登录空态。
 */
private class InMemorySharedPreferences : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()

    override fun getAll(): Map<String, *> = values.toMap()

    override fun getString(key: String, defValue: String?): String? = values[key] as? String ?: defValue

    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
        (values[key] as? Set<*>)?.mapTo(mutableSetOf()) { it as String } ?: defValues

    override fun getInt(key: String, defValue: Int): Int = values[key] as? Int ?: defValue

    override fun getLong(key: String, defValue: Long): Long = values[key] as? Long ?: defValue

    override fun getFloat(key: String, defValue: Float): Float = values[key] as? Float ?: defValue

    override fun getBoolean(key: String, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue

    override fun contains(key: String): Boolean = values.containsKey(key)

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

    private inner class Editor : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        private val removals = mutableSetOf<String>()
        private var clear = false

        override fun putString(
            key: String,
            value: String?,
        ): SharedPreferences.Editor = apply { pending[key] = value }

        override fun putStringSet(
            key: String,
            values: MutableSet<String>?,
        ): SharedPreferences.Editor = apply { pending[key] = values }

        override fun putInt(
            key: String,
            value: Int,
        ): SharedPreferences.Editor = apply { pending[key] = value }

        override fun putLong(
            key: String,
            value: Long,
        ): SharedPreferences.Editor = apply { pending[key] = value }

        override fun putFloat(
            key: String,
            value: Float,
        ): SharedPreferences.Editor = apply { pending[key] = value }

        override fun putBoolean(
            key: String,
            value: Boolean,
        ): SharedPreferences.Editor = apply { pending[key] = value }

        override fun remove(key: String): SharedPreferences.Editor = apply { removals += key }

        override fun clear(): SharedPreferences.Editor = apply { clear = true }

        override fun apply() {
            commit()
        }

        override fun commit(): Boolean {
            if (clear) values.clear()
            removals.forEach { values.remove(it) }
            values.putAll(pending)
            return true
        }
    }
}
