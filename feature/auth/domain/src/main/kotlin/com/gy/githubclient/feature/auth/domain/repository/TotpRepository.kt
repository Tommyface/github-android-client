/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.domain.repository

import com.gy.githubclient.feature.auth.domain.totp.TotpAttemptState
import com.gy.githubclient.feature.auth.domain.totp.TotpSecret

/**
 * TOTP 第二因子仓库：secret 与失败计数都走加密存储，接口不暴露明文。
 */
interface TotpRepository {
    /** 是否已登记 TOTP 第二因子（登记后登录需通过 2FA 挑战）。 */
    suspend fun isEnrolled(): Boolean

    /** 登记 secret（覆盖旧的），失败计数清零。 */
    suspend fun enroll(secret: TotpSecret)

    /** 清除 TOTP 登记。 */
    suspend fun clear()

    /**
     * 校验用户输入的 6 位码；内部维护失败次数限制。
     * 返回 null 表示已锁定（未做验证）；false 表示码错误（计入失败）；true 表示通过。
     */
    suspend fun verify(
        code: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean?

    /** 当前失败/锁定状态（供 UI 提示剩余次数与锁定时长）。 */
    suspend fun attemptState(): TotpAttemptState
}
