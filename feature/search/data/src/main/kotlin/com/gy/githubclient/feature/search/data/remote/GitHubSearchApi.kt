/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.search.data.remote

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.data.network.GitHubJson
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.search.domain.model.SearchHit
import com.gy.githubclient.feature.search.domain.model.SearchQuery
import com.gy.githubclient.feature.search.domain.model.SearchResult
import com.gy.githubclient.feature.search.domain.model.SearchType
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText

/**
 * GitHub Search REST API。
 * 所有认证、限流退避由统一 [GitHubApiClient] 处理；Search 有独立限流额度。
 * 按 [SearchType] 分派到不同的 DTO 反序列化目标，统一产出 [SearchResult]。
 */
class GitHubSearchApi(
    private val client: GitHubApiClient,
) {
    /**
     * 单页搜索（`maxPages = 1`）：「还有下一页」以 `Link` 头为准（`total_count` 是全量命中数，
     * 与"服务端还能给出下一页"不是一回事，旧实现因此会点到空页或该显示时不显示）。
     *
     * 响应体里除了 `items` 还有 `total_count` / `incomplete_results`，只能从 mapper 里带出来。
     */
    suspend fun search(query: SearchQuery): NetworkResult<SearchResult<SearchHit>> = searchAt(searchPath(query), query)

    /**
     * 续拉下一页：路径直接来自上一页的 `Link: rel="next"`，**不重算页码**。
     *
     * 旧实现用 `hits.size / PAGE_SIZE + 1` 反推页码，一旦某页条数不等于 `PAGE_SIZE`
     * （服务端过滤/截断），就会重复请求同一页或跳过一页。
     */
    suspend fun searchNext(
        path: String,
        query: SearchQuery,
    ): NetworkResult<SearchResult<SearchHit>> = searchAt(path, query)

    private suspend fun searchAt(
        path: String,
        query: SearchQuery,
    ): NetworkResult<SearchResult<SearchHit>> {
        var totalCount = 0
        var incomplete = false
        val result =
            client.requestAllPages(
                path = path,
                maxPages = 1,
                mapper = { response: HttpResponse ->
                    val page = parse(response, query)
                    totalCount = page.totalCount
                    incomplete = page.incompleteResults
                    page.items
                },
            )
        return when (result) {
            is NetworkResult.Failure -> result

            is NetworkResult.Success ->
                NetworkResult.Success(
                    SearchResult(
                        totalCount = totalCount,
                        incompleteResults = incomplete,
                        items = result.data.items,
                        query = query,
                        nextPagePath = result.data.nextPath,
                    ),
                )
        }
    }

    private suspend fun parse(
        response: HttpResponse,
        query: SearchQuery,
    ): SearchResult<SearchHit> =
        when (query.type) {
            SearchType.REPOSITORY -> {
                val dto = GitHubJson.decode(SearchResponseDto.serializer(RepoSearchItemDto.serializer()), response.bodyAsText())
                buildResult(dto, query) { it.toHit() }
            }

            SearchType.CODE -> {
                val dto = GitHubJson.decode(SearchResponseDto.serializer(CodeSearchItemDto.serializer()), response.bodyAsText())
                buildResult(dto, query) { it.toHit() }
            }

            SearchType.ISSUE -> {
                val dto = GitHubJson.decode(SearchResponseDto.serializer(IssueSearchItemDto.serializer()), response.bodyAsText())
                buildResult(dto, query) { it.toHit() }
            }

            SearchType.USER -> {
                val dto = GitHubJson.decode(SearchResponseDto.serializer(UserSearchItemDto.serializer()), response.bodyAsText())
                buildResult(dto, query) { it.toHit() }
            }

            SearchType.COMMIT -> {
                val dto = GitHubJson.decode(SearchResponseDto.serializer(CommitSearchItemDto.serializer()), response.bodyAsText())
                buildResult(dto, query) { it.toHit() }
            }
        }

    private fun <T, R : SearchHit> buildResult(
        dto: SearchResponseDto<T>,
        query: SearchQuery,
        map: (T) -> R,
    ): SearchResult<SearchHit> =
        SearchResult(
            totalCount = dto.totalCount,
            incompleteResults = dto.incompleteResults,
            items = dto.items.map(map),
            query = query,
        )

    private fun searchPath(query: SearchQuery): String {
        val term = encode(query.term.trim())
        val base = "/search/${query.type.endpoint}?q=$term&page=${query.page}&per_page=${query.perPage}"
        val sortPart = query.sort?.let { "&sort=$it" }.orEmpty()
        val orderPart = "&order=${query.order.value}"
        return base + sortPart + orderPart
    }

    /** 轻量 URL 编码：保留字母数字与常见符号，其余转百分号编码。 */
    private fun encode(value: String): String =
        value
            .map { char ->
                when (char) {
                    in 'a'..'z', in 'A'..'Z', in '0'..'9', '-', '_', '.', '~' -> char.toString()
                    ' ' -> "+"
                    else ->
                        char.toString().toByteArray().joinToString("") { byte ->
                            "%" + (byte.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0')
                        }
                }
            }.joinToString("")
}
