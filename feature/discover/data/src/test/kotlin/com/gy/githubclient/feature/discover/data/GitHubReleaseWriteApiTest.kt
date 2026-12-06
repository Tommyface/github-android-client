/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.data

import com.gy.githubclient.core.data.network.GitHubApiClient
import com.gy.githubclient.core.domain.network.ApiChannel
import com.gy.githubclient.core.domain.network.AuthTokenProvider
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.discover.data.remote.GitHubReleaseApi
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.3：创建 Release（POST /releases）的请求形状与失败不重试语义。 */
class GitHubReleaseWriteApiTest {
    @Test
    fun createReleaseSendsPostWithRequiredFields() =
        runTest {
            var capturedMethod: String? = null
            var capturedUrl: String? = null
            var capturedBody: String? = null
            val engine =
                MockEngine { request ->
                    capturedMethod = request.method.value
                    capturedUrl = request.url.encodedPath
                    capturedBody = (request.body as? io.ktor.http.content.TextContent)?.text
                    respond(
                        """{"tag_name":"v1.2.3","name":"Stable","html_url":"https://github.com/o/r/releases/v1.2.3","prerelease":false}""",
                        HttpStatusCode.Created,
                        headersOf(),
                    )
                }
            val api = GitHubReleaseApi(buildClient(engine))

            val result = api.createRelease("o", "r", tag = "v1.2.3", title = "Stable", body = "notes", prerelease = false)

            assertTrue(result is MutationResult.Success)
            assertEquals("v1.2.3", (result as MutationResult.Success).value.tagName)
            assertEquals("https://github.com/o/r/releases/v1.2.3", result.value.htmlUrl)
            assertEquals("POST", capturedMethod)
            assertEquals("/repos/o/r/releases", capturedUrl)
            assertTrue("body 应含 tag_name：$capturedBody", capturedBody?.contains("\"tag_name\":\"v1.2.3\"") == true)
            assertTrue("body 应含标题：$capturedBody", capturedBody?.contains("\"name\":\"Stable\"") == true)
            assertTrue("body 应含说明：$capturedBody", capturedBody?.contains("\"body\":\"notes\"") == true)
            assertTrue("非预发布不应出现 prerelease：$capturedBody", capturedBody?.contains("prerelease") != true)
        }

    @Test
    fun createReleaseMarksPrereleaseAndOmitsOptionalFields() =
        runTest {
            var capturedBody: String? = null
            var attempts = 0
            val engine =
                MockEngine { request ->
                    attempts++
                    capturedBody = (request.body as? io.ktor.http.content.TextContent)?.text
                    respond("""{"tag_name":"v0.1.0-rc1","prerelease":true}""", HttpStatusCode.Created, headersOf())
                }
            val api = GitHubReleaseApi(buildClient(engine))

            val result = api.createRelease("o", "r", tag = "v0.1.0-rc1", title = null, body = null, prerelease = true)

            assertTrue(result is MutationResult.Success)
            assertTrue((result as MutationResult.Success).value.isPrerelease)
            assertTrue("body 应含 prerelease：$capturedBody", capturedBody?.contains("\"prerelease\":true") == true)
            assertTrue("空标题不应出现 name：$capturedBody", capturedBody?.contains("\"name\"") != true)
            assertTrue("空说明不应出现 body：$capturedBody", capturedBody?.contains("\"body\"") != true)
        }

    @Test
    fun createReleaseIsNotRetriedOnFailure() =
        runTest {
            var attempts = 0
            val engine =
                MockEngine {
                    attempts++
                    respond("""{"message":"Validation Failed"}""", HttpStatusCode.UnprocessableEntity, headersOf())
                }
            val api = GitHubReleaseApi(buildClient(engine))

            val result = api.createRelease("o", "r", tag = "v1", title = null, body = null, prerelease = false)

            assertTrue(result is MutationResult.Failure)
            assertEquals("创建 Release 不可幂等，失败不应重试", 1, attempts)
        }

    @Test
    fun uploadReleaseAssetPostsRawBytesWithFileNameInQuery() =
        runTest {
            var capturedMethod: String? = null
            var capturedPath: String? = null
            var capturedQuery: String? = null
            var capturedContentType: String? = null
            var capturedBytes: ByteArray? = null
            val engine =
                MockEngine { request ->
                    capturedMethod = request.method.value
                    capturedPath = request.url.encodedPath
                    capturedQuery = request.url.parameters["name"]
                    capturedContentType = request.body.contentType?.toString()
                    capturedBytes = (request.body as? io.ktor.http.content.OutgoingContent.ByteArrayContent)?.bytes()
                    respond(
                        """{"name":"app-release.apk","size":12,"browser_download_url":"https://github.com/o/r/releases/download/v1/app-release.apk"}""",
                        HttpStatusCode.Created,
                        headersOf(),
                    )
                }
            val api = GitHubReleaseApi(buildClient(engine))

            val content = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
            val result =
                api.uploadReleaseAsset(
                    owner = "o",
                    name = "r",
                    releaseId = 42L,
                    attachment =
                        com.gy.githubclient.feature.discover.domain.model.ReleaseAttachment(
                            fileName = "app release.apk",
                            contentType = "application/vnd.android.package-archive",
                            content = content,
                        ),
                )

            assertTrue(result is MutationResult.Success)
            assertEquals("app-release.apk", (result as MutationResult.Success).value.name)
            assertEquals("POST", capturedMethod)
            assertEquals("/repos/o/r/releases/42/assets", capturedPath)
            assertEquals("文件名走 query 且空格需编码", "app release.apk", capturedQuery)
            assertEquals("application/vnd.android.package-archive", capturedContentType)
            assertTrue("body 必须是原始字节，不做 multipart 包装", capturedBytes.contentEquals(content))
        }

    @Test
    fun uploadReleaseAssetIsNotRetriedOnFailure() =
        runTest {
            var attempts = 0
            val engine =
                MockEngine {
                    attempts++
                    respond("""{"message":"Validation Failed"}""", HttpStatusCode.UnprocessableEntity, headersOf())
                }
            val api = GitHubReleaseApi(buildClient(engine))

            val result =
                api.uploadReleaseAsset(
                    "o",
                    "r",
                    releaseId = 1L,
                    attachment =
                        com.gy.githubclient.feature.discover.domain.model.ReleaseAttachment(
                            fileName = "a.apk",
                            contentType = "application/octet-stream",
                            content = byteArrayOf(1),
                        ),
                )

            assertTrue(result is MutationResult.Failure)
            assertEquals("附件上传不可幂等，失败不应重试", 1, attempts)
        }

    private fun buildClient(engine: MockEngine): GitHubApiClient =
        GitHubApiClient(
            httpClient = HttpClient(engine) { expectSuccess = false },
            tokenProvider =
                object : AuthTokenProvider {
                    override suspend fun tokenFor(channel: ApiChannel): String = "ghp_test"

                    override suspend fun onUnauthorized(channel: ApiChannel) = Unit
                },
        )
}
