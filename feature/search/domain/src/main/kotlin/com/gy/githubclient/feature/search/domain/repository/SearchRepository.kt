/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.search.domain.repository

import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.search.domain.model.SearchHit
import com.gy.githubclient.feature.search.domain.model.SearchQuery
import com.gy.githubclient.feature.search.domain.model.SearchResult

/**
 * 搜索仓库契约。搜索结果不做 Room 持久化（时效性优先 + Search 独立限流），
 * 由 ViewModel 在内存中维护分页与查询状态。
 */
interface SearchRepository {
    /** 按条件搜索，返回该页结果。 */
    suspend fun search(query: SearchQuery): NetworkResult<SearchResult<SearchHit>>

    /**
     * 续拉：直接请求 [SearchResult.nextPagePath] 给出的那一页。
     *
     * 与 [search] 的区别是**页码不再由调用方推算**——`page * perPage` 这类算术在服务端
     * 单页条数不等于 `perPage`（过滤、截断）时会错位，重复或跳过某一页。
     * [query] 只用于让结果携带查询语义（类型、关键字），不参与路径拼接。
     */
    suspend fun searchNext(
        path: String,
        query: SearchQuery,
    ): NetworkResult<SearchResult<SearchHit>>
}
