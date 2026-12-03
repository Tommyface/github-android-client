/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.ops

import com.gy.githubclient.core.domain.network.NetworkResult

/**
 * 当前 token 的 API 配额（M22）：`GET /rate_limit` 的 core 桶。
 *
 * 只暴露 core 桶：搜索、GraphQL 等桶各有独立额度，而用户在设置页真正关心的是
 * 「我今天还能刷多少次 API」。把四个桶全列出来反而是噪音。
 */
data class RateLimitInfo(
    val limit: Int,
    val remaining: Int,
    /** 额度重置的 Unix 秒。展示时按设备时区换算，不在这里格式化。 */
    val resetEpochSeconds: Long,
) {
    /** 已用比例 0f..1f；limit 为 0 时按已用尽处理，避免除零。 */
    val usedRatio: Float
        get() = if (limit <= 0) 1f else ((limit - remaining).toFloat() / limit).coerceIn(0f, 1f)

    /** 剩余比例 0f..1f。 */
    val remainingRatio: Float
        get() = 1f - usedRatio
}

/**
 * 配额读取端口。
 *
 * 之所以单独一个接口而不是塞进某个 Repository：
 * 它不归属任何业务域（不属于 repo / auth / download），且只需要一次 GET；
 * 设置页和未来的限流提示条都可以直接复用。
 */
interface RateLimitReader {
    suspend fun read(): NetworkResult<RateLimitInfo>
}
