/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.data

import com.gy.githubclient.feature.auth.data.local.SecureTokenStore
import com.gy.githubclient.feature.auth.domain.repository.TotpRepository
import com.gy.githubclient.feature.auth.domain.totp.Base32
import com.gy.githubclient.feature.auth.domain.totp.TotpAttemptGuard
import com.gy.githubclient.feature.auth.domain.totp.TotpAttemptState
import com.gy.githubclient.feature.auth.domain.totp.TotpGenerator
import com.gy.githubclient.feature.auth.domain.totp.TotpSecret

/**
 * TOTP 第二因子仓库实现：secret 与失败状态都只经 [SecureTokenStore] 加密持久化，
 * secret 明文不进任何返回值与日志（验证只返回布尔）。
 */
class TotpRepositoryImpl(
    private val tokenStore: SecureTokenStore,
) : TotpRepository {
    override suspend fun isEnrolled(): Boolean = tokenStore.getTotpSecret() != null

    override suspend fun enroll(secret: TotpSecret) {
        tokenStore.saveTotpSecret(secret.base32)
        tokenStore.saveTotpAttemptState(TotpAttemptState())
    }

    override suspend fun clear() {
        tokenStore.clearTotpSecret()
        tokenStore.saveTotpAttemptState(TotpAttemptState())
    }

    override suspend fun verify(
        code: String,
        nowMillis: Long,
    ): Boolean? {
        val base32 = tokenStore.getTotpSecret() ?: return false
        val state = tokenStore.getTotpAttemptState()
        if (TotpAttemptGuard.isLocked(state, nowMillis)) return null
        val secret = Base32.decode(base32)
        // 存储内容损坏时不计入失败、直接按未配置处理（secret 永不落日志）。
        if (secret == null) {
            tokenStore.saveTotpAttemptState(TotpAttemptState())
            return false
        }
        val ok =
            TotpGenerator.verify(
                secret,
                code,
                nowMillis,
                window = TotpGenerator.DEFAULT_WINDOW,
                digits = TotpGenerator.DEFAULT_DIGITS,
            )
        tokenStore.saveTotpAttemptState(
            if (ok) TotpAttemptGuard.onSuccess(state) else TotpAttemptGuard.onFailure(state, nowMillis),
        )
        return ok
    }

    override suspend fun attemptState(): TotpAttemptState = tokenStore.getTotpAttemptState()
}
