/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.data

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.domain.network.ApiChannel
import com.gy.githubclient.core.domain.network.AuthTokenProvider
import com.gy.githubclient.feature.discover.data.remote.GitHubReleaseApi
import com.gy.githubclient.feature.library.data.local.LibraryDao
import com.gy.githubclient.feature.library.data.local.TrackedAppEntity
import com.gy.githubclient.feature.library.domain.model.TrackedApp
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * C1 更新合集：同一仓库被追踪多次时，Release 只拉一次。
 *
 * 这不是微优化——多追一次 ABI 就多打一次 /releases/latest，白烧限流配额；
 * 更要命的是两次请求之间如果发了新版，同仓库的两个条目会给出互相矛盾的版本。
 */
class CheckUpdatesDedupTest {
    private val releaseJson =
        """
        {"tag_name":"v2.0.0","published_at":"2026-01-01","html_url":"https://r",
         "assets":[{"id":1,"name":"app-arm64-v8a.apk","size":1024,"browser_download_url":"https://d1",
                    "content_type":"application/vnd.android.package-archive"}]}
        """.trimIndent()

    @Test
    fun sameRepositoryIsFetchedOnce() =
        runTest {
            var requests = 0
            val engine =
                MockEngine {
                    requests++
                    respond(releaseJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("application/json")))
                }
            val repository = LibraryRepositoryImpl(NoopDao(), GitHubReleaseApi(clientOf(engine)))
            val arm64 = TrackedApp(owner = "o", name = "r", displayName = "R", installedVersion = "v1.0.0", abi = "arm64-v8a")
            val universal = arm64.copy(abi = "")

            val entries = repository.checkUpdates(listOf(arm64, universal))

            assertEquals(2, entries.size)
            assertEquals("同仓库两套 ABI 只应拉一次 Release", 1, requests)
            assertEquals(2, entries.first().groupSize)
            assertEquals(2, entries.last().groupSize)
            // 共享同一次拉取结果，但各自按自己的 ABI 选资产。
            assertEquals("app-arm64-v8a.apk", entries.first().download?.assetName)
        }

    @Test
    fun differentRepositoriesAreFetchedSeparately() =
        runTest {
            var requests = 0
            val engine =
                MockEngine {
                    requests++
                    respond(releaseJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("application/json")))
                }
            val repository = LibraryRepositoryImpl(NoopDao(), GitHubReleaseApi(clientOf(engine)))
            val first = TrackedApp(owner = "o", name = "r", displayName = "R", installedVersion = "v1.0.0")
            val second = first.copy(name = "other")

            val entries = repository.checkUpdates(listOf(first, second))

            assertEquals(2, requests)
            assertEquals(1, entries.first().groupSize)
        }

    private fun clientOf(engine: MockEngine): GitHubApiClient =
        GitHubApiClient(
            httpClient = HttpClient(engine) { expectSuccess = false },
            tokenProvider =
                object : AuthTokenProvider {
                    override suspend fun tokenFor(channel: ApiChannel): String = "t"

                    override suspend fun onUnauthorized(channel: ApiChannel) = Unit
                },
            maxRetries = 0,
        )

    private class NoopDao : LibraryDao {
        private val rows = MutableStateFlow<Map<String, TrackedAppEntity>>(emptyMap())

        override fun observeAll(): Flow<List<TrackedAppEntity>> = rows.map { it.values.toList() }

        override suspend fun upsert(app: TrackedAppEntity) {
            rows.value = rows.value + (app.fullName to app)
        }

        override suspend fun byFullName(fullName: String): TrackedAppEntity? = rows.value[fullName]

        override suspend fun remove(fullName: String) {
            rows.value = rows.value - fullName
        }
    }
}
