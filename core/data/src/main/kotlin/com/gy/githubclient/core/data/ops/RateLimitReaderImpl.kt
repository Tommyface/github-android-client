/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.ops

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.data.network.GitHubJson
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.domain.ops.RateLimitInfo
import com.gy.githubclient.core.domain.ops.RateLimitReader
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `/rate_limit` 的响应：只需要 `resources.core`，其余桶（search / graphql / integration_manifest）
 * 解析时忽略——GitHub 会随产品迭代加桶，忽略未知字段比穷举更稳。
 */
@Serializable
private data class RateLimitResponseDto(
    val resources: RateLimitResourcesDto = RateLimitResourcesDto(),
)

@Serializable
private data class RateLimitResourcesDto(
    val core: RateLimitBucketDto = RateLimitBucketDto(),
)

@Serializable
private data class RateLimitBucketDto(
    val limit: Int = 0,
    val remaining: Int = 0,
    @SerialName("reset") val resetEpochSeconds: Long = 0L,
)

/** 配额读取实现（M22）：一次 GET，不做缓存——用户点「刷新」就是要看实时值。 */
class RateLimitReaderImpl(
    private val client: GitHubApiClient,
) : RateLimitReader {
    override suspend fun read(): NetworkResult<RateLimitInfo> =
        client.request(
            path = "/rate_limit",
            mapper = { response: HttpResponse ->
                val dto = GitHubJson.decode(RateLimitResponseDto.serializer(), response.bodyAsText())
                RateLimitInfo(
                    limit = dto.resources.core.limit,
                    remaining = dto.resources.core.remaining,
                    resetEpochSeconds = dto.resources.core.resetEpochSeconds,
                )
            },
        )
}
