/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.domain.usecase

import com.gy.githubclient.feature.auth.domain.repository.TotpRepository
import com.gy.githubclient.feature.auth.domain.totp.TotpSecretParser

/** 登记 TOTP secret（扫码或手动输入解析后调用）；输入无法解析返回 null。 */
class EnrollTotpUseCase(
    private val repository: TotpRepository,
) {
    suspend operator fun invoke(rawInput: String): Boolean {
        val secret = TotpSecretParser.parse(rawInput) ?: return false
        repository.enroll(secret)
        return true
    }
}

/** 通过 2FA 挑战：验证 6 位码（次数限制在仓库内）。 */
class VerifyTotpUseCase(
    private val repository: TotpRepository,
) {
    suspend operator fun invoke(
        code: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean? = repository.verify(code, nowMillis)
}

/** 查询是否已登记 TOTP（决定登录是否需要先过 2FA 挑战）。 */
class TotpEnrollmentUseCase(
    private val repository: TotpRepository,
) {
    suspend operator fun invoke(): Boolean = repository.isEnrolled()
}

/** 解除 TOTP 登记。 */
class ClearTotpUseCase(
    private val repository: TotpRepository,
) {
    suspend operator fun invoke() = repository.clear()
}
