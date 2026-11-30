/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.starred.domain

import com.gy.githubclient.core.domain.model.repo.Repository
import com.gy.githubclient.core.domain.network.ApiError
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.feature.starred.domain.model.StarredFilter
import com.gy.githubclient.feature.starred.domain.model.StarredPage
import com.gy.githubclient.feature.starred.domain.model.StarredSort
import com.gy.githubclient.feature.starred.domain.repository.StarredRepository
import com.gy.githubclient.feature.starred.domain.usecase.ClearStarredCacheUseCase
import com.gy.githubclient.feature.starred.domain.usecase.ObserveStarredUseCase
import com.gy.githubclient.feature.starred.domain.usecase.RefreshStarredUseCase
import com.gy.githubclient.feature.starred.domain.usecase.RemoveStarUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeStarredRepository : StarredRepository {
    val cache = MutableStateFlow<List<Repository>>(emptyList())
    var refreshCalls = 0
    var lastAppend: Boolean? = null
    var removed = mutableListOf<Pair<String, String>>()
    var cleared = 0

    override fun observeStarred(): Flow<List<Repository>> = cache

    override suspend fun refreshStarred(
        filter: StarredFilter,
        append: Boolean,
    ): NetworkResult<StarredPage> {
        refreshCalls++
        lastAppend = append
        return NetworkResult.Success(StarredPage(loaded = 30, hasMore = true))
    }

    override suspend fun removeStar(
        owner: String,
        name: String,
    ): NetworkResult<Unit> {
        removed += owner to name
        return NetworkResult.Success(Unit)
    }

    override suspend fun clearCache() {
        cleared++
        cache.value = emptyList()
    }
}

/** 星标用例层：转发与参数透传。 */
class StarredUseCasesTest {
    @Test
    fun observeDelegatesToRepository() =
        runTest {
            val repo = FakeStarredRepository()
            assertTrue(ObserveStarredUseCase(repo).invoke().first().isEmpty())
            repo.cache.value =
                listOf(
                    Repository(
                        id = 1,
                        name = "r",
                        fullName = "o/r",
                        owner =
                            com.gy.githubclient.core.domain.model.repo
                                .RepoOwner(login = "o", avatarUrl = null, htmlUrl = "https://h"),
                        description = null,
                        htmlUrl = "https://h",
                        isPrivate = false,
                        isFork = false,
                        isArchived = false,
                        defaultBranch = "main",
                        language = null,
                        stargazersCount = 0,
                        forksCount = 0,
                        openIssuesCount = 0,
                        updatedAt = null,
                        topics = emptyList(),
                        visibility = com.gy.githubclient.core.domain.model.repo.RepoVisibility.PUBLIC,
                    ),
                )
            assertEquals(1, ObserveStarredUseCase(repo).invoke().first().size)
        }

    @Test
    fun refreshPassesFilterAndAppend() =
        runTest {
            val repo = FakeStarredRepository()
            val result = RefreshStarredUseCase(repo).invoke(StarredFilter(sort = StarredSort.CREATED, page = 2), append = true)
            assertEquals(1, repo.refreshCalls)
            assertTrue(repo.lastAppend!!)
            val page = (result as NetworkResult.Success).data
            assertEquals(30, page.loaded)
            assertTrue(page.hasMore)
        }

    @Test
    fun removeAndClearDelegate() =
        runTest {
            val repo = FakeStarredRepository()
            val result = RemoveStarUseCase(repo).invoke("o", "r")
            assertTrue(result is NetworkResult.Success)
            assertEquals("o" to "r", repo.removed.single())

            ClearStarredCacheUseCase(repo).invoke()
            assertEquals(1, repo.cleared)
            assertTrue(repo.cache.value.isEmpty())
        }

    @Test
    fun starredFilterDefaultsAndNextPage() {
        val filter = StarredFilter()
        assertEquals(StarredSort.UPDATED, filter.sort)
        assertEquals(1, filter.page)
        assertEquals(30, filter.perPage)
        assertEquals(2, filter.nextPage().page)
        assertFalse(filter.nextPage() == filter)
    }
}

/** 兜底断言：错误类型透传不丢失。 */
class StarredErrorPathTest {
    @Test
    fun failureResultIsNotWrapped() =
        runTest {
            val repo =
                object : StarredRepository {
                    override fun observeStarred(): Flow<List<Repository>> = kotlinx.coroutines.flow.flowOf(emptyList())

                    override suspend fun refreshStarred(filter: StarredFilter, append: Boolean) =
                        NetworkResult.Failure(ApiError.RateLimited(retryAfterSeconds = 30)) as NetworkResult<StarredPage>

                    override suspend fun removeStar(owner: String, name: String): NetworkResult<Unit> =
                        NetworkResult.Failure(ApiError.Unauthorized)

                    override suspend fun clearCache() = Unit
                }
            val result = RefreshStarredUseCase(repo).invoke(StarredFilter())
            assertTrue(result is NetworkResult.Failure)
            assertTrue((result as NetworkResult.Failure).error is ApiError.RateLimited)
        }
}
