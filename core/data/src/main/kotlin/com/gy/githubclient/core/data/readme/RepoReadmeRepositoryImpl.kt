/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.readme

import android.util.Base64
import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.domain.readme.RepoReadmeRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * README 仓库实现：GET /repos/{owner}/{repo}/readme（JSON 形式，content 为 base64）。
 *
 * 为什么不用 `Accept: application/vnd.github.raw`：统一客户端 [GitHubApiClient.request]
 * 不接受自定义请求头，而 readme 的 JSON 响应本身就有 content 字段，解析成本更低。
 *
 * 缓存策略：内存 LRU + 上限 [CACHE_LIMIT]。README 在会话期内几乎不变，
 * 列表反复滚动不该重复打接口（未认证额度 60 次/小时，很容易被打空）。
 */
class RepoReadmeRepositoryImpl(
    private val client: GitHubApiClient,
    private val httpClient: HttpClient,
) : RepoReadmeRepository {
    private val json = Json { ignoreUnknownKeys = true }

    // 列表一屏可能同时挂 20+ 张卡片；限 4 路并发，避免首屏把 API 额度打成尖峰。
    private val gate = Semaphore(4)
    private val cache =
        object : LinkedHashMap<String, String?>(CACHE_LIMIT, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>?): Boolean = size > CACHE_LIMIT
        }

    override suspend fun readme(
        owner: String,
        repo: String,
    ): String? {
        val key = "$owner/$repo".lowercase()
        synchronized(cache) { cache[key]?.let { return it } }
        // 命中"没有 README"的空值也算命中，避免反复撞 404。
        synchronized(cache) { if (cache.containsKey(key)) return cache[key] }

        val text = gate.withPermit { fetch(owner, repo) }
        synchronized(cache) { cache[key] = text }
        return text
    }

    private suspend fun fetch(
        owner: String,
        repo: String,
    ): String? =
        when (
            val result =
                client.request(
                    path = "/repos/$owner/$repo/readme",
                    mapper = { response -> response.bodyAsText() },
                )
        ) {
            is NetworkResult.Success -> decode(result.data, owner, repo)
            is NetworkResult.Failure -> null
        }

    private suspend fun decode(
        body: String,
        owner: String,
        repo: String,
    ): String? = decodeOrNull(body) ?: fetchRaw(owner, repo)

    /** JSON 里拿不到正文（>1MB 的 blob 会返回 encoding=none、content 为空）时走 raw 端点。 */
    private suspend fun fetchRaw(
        owner: String,
        repo: String,
    ): String? =
        runCatching {
            httpClient
                .get("https://raw.githubusercontent.com/$owner/$repo/HEAD/README.md")
                .bodyAsText()
        }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun decodeOrNull(body: String): String? {
        val payload =
            runCatching { json.decodeFromString(ReadmePayload.serializer(), body) }.getOrNull()
                ?: return null
        if (payload.content.isBlank()) return null
        if (payload.encoding != "base64") return payload.content
        val compact = payload.content.filterNot { it.isWhitespace() }
        val bytes =
            runCatching { Base64.decode(compact, Base64.DEFAULT) }.getOrNull() ?: return null
        return runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()
    }

    private companion object {
        const val CACHE_LIMIT = 200
    }
}

@Serializable
private data class ReadmePayload(
    @SerialName("content") val content: String = "",
    @SerialName("encoding") val encoding: String = "base64",
    @SerialName("name") val name: String = "",
)
