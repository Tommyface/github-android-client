/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.data

import com.gy.githubclient.feature.auth.domain.model.AuthMethod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/**
 * 账号凭据的一条完整记录（data 层内部模型，含 token）。
 * 只允许存在于 data 层与加密存储之间；对外一律映射为不含 token 的领域画像。
 */
@Serializable
data class AccountRecord(
    val login: String,
    val displayName: String?,
    val avatarUrl: String?,
    val htmlUrl: String,
    val primaryToken: String,
    val notificationToken: String?,
    val method: AuthMethod?,
    val scopes: List<String>,
)

/**
 * 账号持久化契约：实现方（EncryptedSharedPreferences）负责落盘与旧版单 token 迁移。
 * 实现不得把 token 写入日志或非加密位置。
 */
interface AccountStorage {
    /** 读取全部账号记录（含 token）。 */
    fun loadAccounts(): List<AccountRecord>

    /** 全量覆写账号列表（含 token）。 */
    fun saveAccounts(records: List<AccountRecord>)

    /** 当前活跃账号 login；无活跃账号返回 null。 */
    fun loadActiveLogin(): String?

    /** 写入活跃账号 login。 */
    fun saveActiveLogin(login: String?)
}

/** 切换/移除的内部结果（注册表层，复用领域结果类型便于直接透传）。 */
sealed interface AccountRegistryResult {
    data class Switched(
        val login: String,
    ) : AccountRegistryResult

    data class RemovedSwitchedTo(
        val login: String,
    ) : AccountRegistryResult

    data object RemovedSignedOut : AccountRegistryResult

    data object RemovedOther : AccountRegistryResult

    data object NotFound : AccountRegistryResult
}

/**
 * 多账号注册表：账号列表 + 活跃账号的唯一样式来源。
 *
 * - 全部变更经 [mutex] 串行化，并发的切换/移除不会交错破坏列表一致性；
 * - 活跃 token 通过 [activePrimaryToken] / [activeNotificationToken] 读取，
 *   网络层与所有 Repository 经由 AuthRepository 间接受益于活跃账号切换；
 * - 移除活跃账号的降级策略：优先切到列表中下一个账号，列表为空则回到登出态；
 * - 变更后 [version] 自增，上层（AuthRepositoryImpl）据此重建并广播会话状态。
 */
class AccountRegistry(
    private val storage: AccountStorage,
) {
    private val mutex = Mutex()

    /**
     * 首次磁盘读取移出主线程：本类经 Koin 在主线程首次解析（v0.19.6 启动闪退的次因），
     * 构造函数不再做任何磁盘 IO——加密 prefs 的读/迁移全部走 [initialLoad]，
     * 在 IO 调度器上异步执行；所有写操作入口先 [ensureLoaded] 保证时序正确。
     */
    private val initialLoadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var loaded = false

    private val mutableAccounts = MutableStateFlow(emptyList<AccountRecord>())

    private val mutableActiveLogin = MutableStateFlow<String?>(null)

    /** 变更计数：任一账号/活跃状态变化后自增，驱动会话状态重建。 */
    private val mutableVersion = MutableStateFlow(0)

    init {
        // 构造即预热：IO 线程上异步首读，主线程解析零磁盘 IO。
        initialLoadScope.launch { initialLoadLocked() }
    }

    /**
     * 等待首次磁盘读取完成（测试/需要确定性读态的调用方使用）。
     * 任何挂起操作（upsert/switch/remove/…）内部都会先确保首读完成，通常无需显式调用。
     */
    suspend fun warmUp() {
        mutex.withLock { ensureLoadedLocked() }
    }

    val accounts: Flow<List<AccountRecord>> = mutableAccounts.asStateFlow()

    val activeLogin: Flow<String?> = mutableActiveLogin.asStateFlow()

    val version: Flow<Int> = mutableVersion.asStateFlow()

    /**
     * 首次磁盘读取是否完成。
     *
     * 冷启动时 [mutableAccounts] 还是空的，此时任何「有 token 吗」的判断都会得到否 ——
     * 上层必须靠这个标志区分「真的没账号」和「还没读完」。
     */
    val isLoaded: Boolean get() = loaded

    fun currentAccounts(): List<AccountRecord> = mutableAccounts.value

    fun currentActiveLogin(): String? = mutableActiveLogin.value

    /** 活跃账号的主通道 token；未登录返回 null。 */
    fun activePrimaryToken(): String? = activeRecord()?.primaryToken

    /** 活跃账号的通知通道 token。 */
    fun activeNotificationToken(): String? = activeRecord()?.notificationToken

    /** 首次磁盘读取：锁内执行，加载/迁移一次后置位，后续调用直通。 */
    private suspend fun initialLoadLocked() {
        if (loaded) return
        val accounts = storage.loadAccounts().ifEmpty { migrateLegacyToken() }
        val active = storage.loadActiveLogin()
        mutableAccounts.value = accounts
        mutableActiveLogin.value = active
        loaded = true
    }

    /** 写路径入口：保证首读完成后才落盘/变更，避免异步首读覆盖新写入。 */
    private suspend fun ensureLoadedLocked() {
        if (!loaded) initialLoadLocked()
    }

    /**
     * 新增或更新账号（登录成功或通知 token 绑定时调用）。
     * [makeActive] 为 true 时把该账号置为活跃（登录页产出的 token 直接入列并生效）。
     */
    suspend fun upsert(
        record: AccountRecord,
        makeActive: Boolean,
    ) {
        mutex.withLock {
            ensureLoadedLocked()
            val existing = mutableAccounts.value.filterNot { it.login == record.login }
            mutableAccounts.value = existing + record
            if (makeActive || mutableActiveLogin.value == null) {
                mutableActiveLogin.value = record.login
                storage.saveActiveLogin(record.login)
            }
            storage.saveAccounts(mutableAccounts.value)
            mutableVersion.value++
        }
    }

    /** 切换活跃账号；其它账号凭据保持不变。 */
    suspend fun switch(login: String): AccountRegistryResult =
        mutex.withLock {
            ensureLoadedLocked()
            if (mutableAccounts.value.none { it.login == login }) {
                return@withLock AccountRegistryResult.NotFound
            }
            mutableActiveLogin.value = login
            storage.saveActiveLogin(login)
            mutableVersion.value++
            AccountRegistryResult.Switched(login)
        }

    /** 移除指定账号；活跃账号被移除时按降级策略切换或登出。 */
    suspend fun remove(login: String): AccountRegistryResult =
        mutex.withLock {
            ensureLoadedLocked()
            val remaining = mutableAccounts.value.filterNot { it.login == login }
            if (remaining.size == mutableAccounts.value.size) {
                return@withLock AccountRegistryResult.NotFound
            }
            mutableAccounts.value = remaining
            storage.saveAccounts(remaining)
            val activeWasRemoved = mutableActiveLogin.value == login
            val fallback =
                if (activeWasRemoved) {
                    pickFallbackLocked(remaining)
                } else {
                    mutableActiveLogin.value
                }
            mutableActiveLogin.value = fallback
            storage.saveActiveLogin(fallback)
            mutableVersion.value++
            return@withLock when {
                activeWasRemoved && remaining.isNotEmpty() ->
                    AccountRegistryResult.RemovedSwitchedTo(fallback!!)

                remaining.isEmpty() -> AccountRegistryResult.RemovedSignedOut

                else -> AccountRegistryResult.RemovedOther
            }
        }

    /** 清除某账号的通知通道 token（classic PAT 失效时）。 */
    suspend fun clearNotificationToken(login: String) {
        mutex.withLock {
            ensureLoadedLocked()
            val updated =
                mutableAccounts.value.map {
                    if (it.login == login) it.copy(notificationToken = null) else it
                }
            mutableAccounts.value = updated
            storage.saveAccounts(updated)
            mutableVersion.value++
        }
    }

    /** 降级策略：活跃账号被移除时优先切到列表首个（保持稳定顺序）。 */
    private fun pickFallbackLocked(remaining: List<AccountRecord>): String? = remaining.firstOrNull()?.login

    private fun activeRecord(): AccountRecord? =
        mutableActiveLogin.value?.let { active ->
            mutableAccounts.value.firstOrNull { it.login == active }
        }

    /**
     * 旧版单账号迁移：存储里只有 legacy 主 token 而无账号列表时，
     * 以该 token 建立首个账号记录并置为活跃（login 未知，先用占位，恢复会话时回填）。
     */
    private fun migrateLegacyToken(): List<AccountRecord> =
        (storage as? LegacyTokenMigratable)
            ?.migrateLegacyPrimaryToken()
            ?.let { listOf(it) }
            .orEmpty()
            .also {
                if (it.isNotEmpty()) {
                    storage.saveAccounts(it)
                    storage.saveActiveLogin(it.first().login)
                }
            }
}

/** 旧版单 token 存储的迁移钩子：仅 SecureTokenStore 实现。 */
interface LegacyTokenMigratable {
    /** 若存在旧版主 token，包装成账号记录并清除旧键；否则返回 null。 */
    fun migrateLegacyPrimaryToken(): AccountRecord?
}
