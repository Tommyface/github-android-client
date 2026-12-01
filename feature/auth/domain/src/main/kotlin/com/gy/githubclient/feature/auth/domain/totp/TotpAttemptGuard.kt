/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.domain.totp

/**
 * TOTP 验证失败次数限制（纯逻辑，状态由仓库持久化注入）。
 *
 * 连续失败 [MAX_ATTEMPTS] 次后锁定 [LOCK_MILLIS]；成功验证即清零。
 * 时间由调用方传入（毫秒），便于单测与不依赖真实时钟。
 */
data class TotpAttemptState(
    val consecutiveFailures: Int = 0,
    val lockedUntilMillis: Long = 0L,
)

object TotpAttemptGuard {
    const val MAX_ATTEMPTS = 5
    const val LOCK_MILLIS = 5 * 60 * 1000L

    fun isLocked(
        state: TotpAttemptState,
        nowMillis: Long,
    ): Boolean = nowMillis < state.lockedUntilMillis

    /** 记录一次失败；达到上限则进入锁定窗口。 */
    fun onFailure(
        state: TotpAttemptState,
        nowMillis: Long,
    ): TotpAttemptState {
        val failures = state.consecutiveFailures + 1
        return if (failures >= MAX_ATTEMPTS) {
            TotpAttemptState(consecutiveFailures = 0, lockedUntilMillis = nowMillis + LOCK_MILLIS)
        } else {
            state.copy(consecutiveFailures = failures)
        }
    }

    /** 验证成功：清零计数与锁。 */
    fun onSuccess(
        // 语义上成功即清零重置，state 被有意丢弃；参数保留以维持 API 对称性。
        @Suppress("UnusedParameter") state: TotpAttemptState,
    ): TotpAttemptState = TotpAttemptState()
}
