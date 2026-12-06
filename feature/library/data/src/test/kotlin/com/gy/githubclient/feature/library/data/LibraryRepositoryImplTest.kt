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
import com.gy.githubclient.feature.library.data.local.toDomain
import com.gy.githubclient.feature.library.domain.model.TrackedApp
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 进程内假 DAO：模拟 Room 的 upsert / remove / observeAll。 */
private class FakeLibraryDao : LibraryDao {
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

private class FakeTokenProvider(
    private val primary: String?,
) : AuthTokenProvider {
    override suspend fun tokenFor(channel: ApiChannel): String? = if (channel == ApiChannel.PRIMARY) primary else null

    override suspend fun onUnauthorized(channel: ApiChannel) = Unit
}

/** 应用库仓库：本地缓存 CRUD + 更新检查错误映射。 */
class LibraryRepositoryImplTest {
    private val releaseJson =
        """
        {"tag_name":"v2.0.0","name":"R2","published_at":"2026-01-01","html_url":"https://r","body":"notes",
         "prerelease":false,"draft":false,"assets":[
           {"id":1,"name":"app-arm64_v8a.apk","size":1024,"browser_download_url":"https://d1",
            "content_type":"application/vnd.android.package-archive","download_count":5,
            "digest":"sha256:abc123"},
           {"id":2,"name":"sources.jar","size":10,"browser_download_url":"https://d2",
            "content_type":"application/java-archive","download_count":1}]}
        """.trimIndent()

    private fun repo(client: GitHubApiClient) = LibraryRepositoryImpl(FakeLibraryDao(), GitHubReleaseApi(client))

    private fun mockClient(json: String, status: HttpStatusCode = HttpStatusCode.OK): GitHubApiClient =
        GitHubApiClient(
            HttpClient(
                MockEngine {
                    respond(json, status, headersOf(HttpHeaders.ContentType to listOf("application/json")))
                },
            ) {
                expectSuccess = false
            },
            FakeTokenProvider("t"),
            maxRetries = 0,
        )

    private fun app() = TrackedApp(owner = "o", name = "r", displayName = "R", installedVersion = "v1.0.0", abi = "arm64-v8a")

    @Test
    fun observeAddRemoveRoundTrip() =
        runTest {
            val repository = repo(mockClient("{}"))
            assertTrue(repository.observeTracked().first().isEmpty())

            repository.addTracked(app())
            val tracked = repository.observeTracked().first()
            assertEquals(1, tracked.size)
            assertEquals("o/r", tracked.first().fullName)
            assertEquals("v1.0.0", tracked.first().installedVersion)
            assertEquals("arm64-v8a", tracked.first().abi)

            repository.removeTracked("o/r")
            assertTrue(repository.observeTracked().first().isEmpty())
        }

    @Test
    fun checkUpdatesMapsSuccessWithAbiPreference() =
        runTest {
            val entries = repo(mockClient(releaseJson)).checkUpdates(listOf(app()))
            val entry = entries.single()
            assertEquals("v2.0.0", entry.latestVersion)
            assertEquals("2026-01-01", entry.publishedAt)
            assertTrue(entry.hasUpdate)
            val download = entry.download
            assertNotNull(download)
            // ABI 归一化后命中 arm64_v8a 资产（下划线兼容）。
            assertEquals("app-arm64_v8a.apk", download!!.assetName)
            assertEquals("https://d1", download.url)
            assertEquals("abc123", download.sha256)
        }

    @Test
    fun checkUpdatesWithoutApkAsset() =
        runTest {
            val noApk =
                """
                {"tag_name":"v3.0.0","name":"","html_url":"https://r","assets":[
                 {"id":2,"name":"sources.jar","size":10,"browser_download_url":"https://d2","content_type":"x"}]}
                """.trimIndent()
            val entry = repo(mockClient(noApk)).checkUpdates(listOf(app())).single()
            assertEquals("v3.0.0", entry.latestVersion)
            assertTrue(entry.hasUpdate)
            assertNull(entry.download)
            assertNull(entry.error)
        }

    @Test
    fun checkUpdatesSameVersionIsNoUpdate() =
        runTest {
            val same = app().copy(installedVersion = "V2.0.0")
            val entry = repo(mockClient(releaseJson)).checkUpdates(listOf(same)).single()
            assertEquals("v2.0.0", entry.latestVersion)
            assertTrue(!entry.hasUpdate)
        }

    @Test
    fun errorMessagesPerApiError() =
        runTest {
            val repository = repo(mockClient("{}", HttpStatusCode.NotFound))
            assertEquals("无公开 Release", repository.checkUpdates(listOf(app())).single().error)

            val unauthorized = repo(mockClient("{}", HttpStatusCode.Unauthorized))
            assertEquals("登录已失效", unauthorized.checkUpdates(listOf(app())).single().error)

            val limited = repo(mockClient("{}", HttpStatusCode.TooManyRequests))
            assertEquals("API 限流，稍后重试", limited.checkUpdates(listOf(app())).single().error)

            val serverError = repo(mockClient("{}", HttpStatusCode.BadGateway))
            assertEquals("请求失败（502）", serverError.checkUpdates(listOf(app())).single().error)
        }

    @Test
    fun entityMapperRoundTrip() {
        val entity = app().toEntity() // TrackedApp.toEntity
        assertEquals("o/r", entity.fullName)
        assertEquals(entity.toDomain(), app())
    }
}

private fun TrackedApp.toEntity(): TrackedAppEntity =
    TrackedAppEntity(
        fullName = fullName,
        owner = owner,
        name = name,
        displayName = displayName,
        installedVersion = installedVersion,
        abi = abi,
        addedAt = addedAt,
    )
