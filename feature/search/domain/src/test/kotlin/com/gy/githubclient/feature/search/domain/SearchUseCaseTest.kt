/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.search.domain

import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.search.domain.model.SearchQuery
import com.gy.githubclient.feature.search.domain.model.SearchResult
import com.gy.githubclient.feature.search.domain.model.SearchType
import com.gy.githubclient.feature.search.domain.repository.SearchRepository
import com.gy.githubclient.feature.search.domain.usecase.SearchUseCase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeSearchRepository : SearchRepository {
    var searched: SearchQuery? = null
    var nextPath: String? = null

    override suspend fun search(
        query: SearchQuery,
    ): NetworkResult<SearchResult<com.gy.githubclient.feature.search.domain.model.SearchHit>> {
        searched = query
        return NetworkResult.Failure(ApiError.NotFound)
    }

    override suspend fun searchNext(
        path: String,
        query: SearchQuery,
    ): NetworkResult<SearchResult<com.gy.githubclient.feature.search.domain.model.SearchHit>> {
        nextPath = path
        return NetworkResult.Failure(ApiError.NotFound)
    }
}

/** 搜索用例：空白关键字在用例层拦截，不触达仓库。 */
class SearchUseCaseTest {
    @Test
    fun blankTermIsRejectedWithoutRepositoryCall() =
        runTest {
            val repo = FakeSearchRepository()
            val result = SearchUseCase(repo).invoke(SearchQuery(term = "   "))
            assertTrue(result is NetworkResult.Failure)
            assertEquals("empty query", (result as NetworkResult.Failure).error.let { (it as ApiError.Http).message })
            assertEquals(null, repo.searched)
        }

    @Test
    fun validTermDelegatesToRepository() =
        runTest {
            val repo = FakeSearchRepository()
            val query = SearchQuery(term = "kotlin", type = SearchType.REPOSITORY, page = 2)
            SearchUseCase(repo).invoke(query)
            assertEquals(query, repo.searched)

            SearchUseCase(repo).continueFrom("/search/repositories?q=k&page=2", query)
            assertEquals("/search/repositories?q=k&page=2", repo.nextPath)
        }

    @Test
    fun searchQueryDefaultsAndNextPage() {
        val query = SearchQuery(term = "a")
        assertEquals(SearchType.REPOSITORY, query.type)
        assertEquals(20, query.perPage)
        assertEquals(2, query.nextPage().page)
        assertTrue(query.isValid)
    }
}
